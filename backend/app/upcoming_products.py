"""Time-sensitive mobile product signals from public RSS feeds.

This module deliberately separates launch intelligence from the curated
specification catalog. A headline is not a specification, and an expected
window is not a release date.
"""

from __future__ import annotations

import asyncio
import hashlib
import re
import xml.etree.ElementTree as ET
from datetime import datetime, timedelta, timezone
from email.utils import parsedate_to_datetime
from html import unescape
from typing import Any
from urllib.parse import parse_qsl, urlencode, urlsplit, urlunsplit

import httpx
from bs4 import BeautifulSoup

from .config import REQUEST_TIMEOUT, USER_AGENT
from .db import get_conn, parse_iso_datetime

UPCOMING_VERSION = 1
MAX_ITEMS_PER_SOURCE = 12
MAX_SIGNALS = 24
STALE_GRACE_HOURS = 72

# Evidence windows are intentionally short. An old rumor must not look like a
# current launch signal merely because it remains in an RSS archive.
EVIDENCE_TTL_HOURS = {
    "rumor": 14 * 24,
    "reported": 21 * 24,
    "teased": 45 * 24,
    "announced": 45 * 24,
}

UPCOMING_SOURCES = [
    {
        "id": "apple-newsroom",
        "name": "Apple Newsroom",
        "url": "https://www.apple.com/newsroom/rss-feed.rss",
        "homepage": "https://www.apple.com/newsroom/",
        "kind": "manufacturer_newsroom",
        "tier": "S0",
    },
    {
        "id": "samsung-newsroom",
        "name": "Samsung Newsroom",
        "url": "https://news.samsung.com/global/feed",
        "homepage": "https://news.samsung.com/global/",
        "kind": "manufacturer_newsroom",
        "tier": "S0",
    },
    {
        "id": "mediatek-newsroom",
        "name": "MediaTek Press Room",
        "url": "https://www.mediatek.com/press-room/rss.xml",
        "homepage": "https://www.mediatek.com/press-room",
        "kind": "chipset_manufacturer_newsroom",
        "tier": "S0",
    },
    {
        "id": "google-pixel-blog",
        "name": "Google Pixel Blog",
        "url": "https://blog.google/products/pixel/rss/",
        "homepage": "https://blog.google/products/pixel/",
        "kind": "manufacturer_newsroom",
        "tier": "S0",
    },
    {
        "id": "9to5mac",
        "name": "9to5Mac",
        "url": "https://9to5mac.com/feed/",
        "homepage": "https://9to5mac.com/",
        "kind": "news_media",
        "tier": "S2",
    },
    {
        "id": "9to5google",
        "name": "9to5Google",
        "url": "https://9to5google.com/feed/",
        "homepage": "https://9to5google.com/",
        "kind": "news_media",
        "tier": "S2",
    },
    {
        "id": "android-authority",
        "name": "Android Authority",
        "url": "https://www.androidauthority.com/feed/",
        "homepage": "https://www.androidauthority.com/",
        "kind": "news_media",
        "tier": "S2",
    },
    {
        "id": "gsmarena",
        "name": "GSMArena",
        "url": "https://www.gsmarena.com/rss-news-reviews.php3",
        "homepage": "https://www.gsmarena.com/",
        "kind": "news_media",
        "tier": "S2",
    },
    {
        "id": "sammobile",
        "name": "SamMobile",
        "url": "https://www.sammobile.com/feed/",
        "homepage": "https://www.sammobile.com/",
        "kind": "news_media",
        "tier": "S2",
    },
    {
        "id": "gizmochina",
        "name": "GizmoChina",
        "url": "https://www.gizmochina.com/feed/",
        "homepage": "https://www.gizmochina.com/",
        "kind": "news_media",
        "tier": "S2",
    },
    {
        "id": "techpowerup",
        "name": "TechPowerUp",
        "url": "https://www.techpowerup.com/rss/news",
        "homepage": "https://www.techpowerup.com/",
        "kind": "chipset_media",
        "tier": "S2",
    },
]

_SOURCE_BY_ID = {source["id"]: source for source in UPCOMING_SOURCES}
_OFFICIAL_SOURCES = {
    source["id"] for source in UPCOMING_SOURCES
    if source["kind"] in {"manufacturer_newsroom", "chipset_manufacturer_newsroom"}
}
_SOURCE_TIER_RANK = {"S0": 3, "S1": 2, "S2": 1}
_EVIDENCE_RANK = {"announced": 4, "teased": 3, "reported": 2, "rumor": 1}

_LAUNCH_TERMS = re.compile(
    r"\b(?:launch(?:es|ed|ing)?|announc(?:e|es|ed|ing)|unveil(?:s|ed|ing)?|"
    r"introduc(?:e|es|ed|ing)|unpacked|debut(?:s|ed)?|release(?:s|d)?|"
    r"coming soon|upcoming|next[- ]gen|first look|ahead of)\b",
    re.I,
)
_TEASER_TERMS = re.compile(
    r"\b(?:teas(?:e|es|ed|er|ers|ing)|preview(?:s|ed)?|"
    r"will (?:be )?(?:reveal|introduce|launch)|set (?:to|for) (?:launch|debut))\b",
    re.I,
)
_RUMOR_TERMS = re.compile(
    r"\b(?:rumou?r(?:s|ed)?|leak(?:s|ed|ing)?|reportedly|allegedly|"
    r"tipster|sources? say|supposedly|could|might|may|expected to|"
    r"first purported|spotted)\b",
    re.I,
)
_EXCLUDE_TERMS = re.compile(
    r"\b(?:review|hands[- ]on|deal(?:s)?|discount|coupon|black friday|"
    r"prime day|how to|tips?|tutorial|wallpaper|ringtone|case|skin|"
    r"benchmark test|battery test|camera test|drop test|comparison|"
    r"software update|firmware|one ui|android \d+ update|"
    r"gets (?:another )?update|update rollout|discontinued|"
    r"discontinuation|cancel(?:led|lation)?|kills?)\b",
    re.I,
)

_PRODUCT_PATTERNS: list[tuple[re.Pattern[str], str, str]] = [
    (re.compile(r"\biPhone\s+\d{1,2}[eE]?(?:\s+(?:Pro\s+Max|Pro|Max|Plus|Air|Fold|mini))?\b", re.I), "Apple", "phone"),
    (re.compile(r"\biPad\s+(?:Pro|Air|mini)(?:\s+\d{1,2})?\b", re.I), "Apple", "device"),
    (re.compile(r"\bApple\s+([AM]\d{1,2})(?:\s+(?:Pro|Bionic|Fusion))?\b", re.I), "Apple", "chip"),
    (re.compile(r"\bGalaxy\s+(?:[SZ]\s*\d{1,2}(?:\s+(?:Ultra|Plus|FE))?|A\s*\d{1,2}(?:\s+(?:5G))?)\b", re.I), "Samsung", "phone"),
    (re.compile(r"\bGalaxy\s+(?:Z\s+)?(?:Fold|Flip|TriFold)(?:\s+\d{1,2})?\b", re.I), "Samsung", "phone"),
    (re.compile(r"\bPixel\s+\d{1,2}(?:\s+(?:Pro\s+Fold|Pro|Fold|a))?\b", re.I), "Google", "phone"),
    (re.compile(r"\b(?:HUAWEI\s+)?(?:Mate|Pura)\s+\d{1,2}(?:\s+(?:Ultra|Pro|RS|X)?)?\b", re.I), "华为", "phone"),
    (re.compile(r"\bHUAWEI\s+(?:nova|Mate X|Pocket)\s*\d{0,2}\b", re.I), "华为", "phone"),
    (re.compile(r"\bXiaomi\s+\d{1,2}(?:\s+(?:Ultra|Pro Max|Pro|T|S))?\b", re.I), "小米", "phone"),
    (re.compile(r"\bRedmi\s+(?:Note\s+\d{1,2}(?:\s+Pro)?|K\s*\d{1,2}(?:\s+Ultra|Pro)?|Turbo\s+\d{1,2})\b", re.I), "Redmi", "phone"),
    (re.compile(r"\bPOCO\s+[A-Z]?\d{1,3}(?:\s+(?:Pro|Ultra))?\b", re.I), "POCO", "phone"),
    (re.compile(r"\b(?:OPPO\s+)?Find\s+X\d{1,2}(?:\s+(?:Ultra|Pro|mini|s))?\b", re.I), "OPPO", "phone"),
    (re.compile(r"\b(?:OPPO\s+)?Reno\s+\d{1,2}(?:\s+(?:Pro|F|A))?\b", re.I), "OPPO", "phone"),
    (re.compile(r"\bvivo\s+X\d{1,3}(?:\s+(?:Ultra|Pro|Pro mini|s|Fold))?\b", re.I), "vivo", "phone"),
    (re.compile(r"\biQOO\s+\d{1,2}(?:\s+(?:Pro|Neo|Z))?\b", re.I), "iQOO", "phone"),
    (re.compile(r"\b(?:HONOR\s+)?Magic\s*\d{1,2}(?:\s+(?:Ultimate|Pro|RSR|Lite|V\d?))?\b", re.I), "荣耀", "phone"),
    (re.compile(r"\bOnePlus\s+\d{1,2}[A-Z]?(?:\s+(?:Pro|T|Ace|R))?\b", re.I), "OnePlus", "phone"),
    (re.compile(r"\bNothing\s+Phone\s*\(?\d{1,2}[aA]?\)?\b", re.I), "Nothing", "phone"),
    (re.compile(r"\brealme\s+(?:GT\s+\d{1,2}(?:\s+Pro)?|P\d{1,2}(?:\s+Pro)?|\d{1,3}(?:\s+(?:Pro|Ultra))?)\b", re.I), "realme", "phone"),
    (re.compile(r"\bSnapdragon\s+[A-Za-z0-9][A-Za-z0-9 +.-]{2,35}\b", re.I), "Qualcomm", "chip"),
    (re.compile(r"\bDimensity\s+\d{3,4}(?:\s+[A-Za-z+]+)?\b", re.I), "MediaTek", "chip"),
    (re.compile(r"\bExynos\s+\d{3,4}\b", re.I), "Samsung", "chip"),
    (re.compile(r"\bTensor\s+G\d(?:a)?\b", re.I), "Google", "chip"),
    (re.compile(r"\bKirin\s+\d{3,4}(?:\w+)?\b", re.I), "华为", "chip"),
]

_BRAND_TERMS = {
    "Apple": re.compile(r"\b(?:Apple|iPhone|iPad|A\d{1,2}\s+(?:Pro|Bionic))\b", re.I),
    "Samsung": re.compile(r"\b(?:Samsung|Galaxy|Exynos)\b", re.I),
    "Google": re.compile(r"\b(?:Google|Pixel|Tensor)\b", re.I),
    "华为": re.compile(r"\b(?:HUAWEI|Huawei|Mate|Pura|Kirin|HarmonyOS)\b", re.I),
    "小米": re.compile(r"\b(?:Xiaomi|Mi\s+\d|Redmi|POCO)\b", re.I),
    "OPPO": re.compile(r"\b(?:OPPO|Find\s+X|Reno)\b", re.I),
    "vivo": re.compile(r"\b(?:vivo|iQOO)\b", re.I),
    "荣耀": re.compile(r"\b(?:HONOR|Honor|Magic\s*\d)\b", re.I),
    "OnePlus": re.compile(r"\bOnePlus\b", re.I),
    "Nothing": re.compile(r"\bNothing\s+Phone\b", re.I),
    "realme": re.compile(r"\brealme\b", re.I),
    "Qualcomm": re.compile(r"\b(?:Qualcomm|Snapdragon)\b", re.I),
    "MediaTek": re.compile(r"\b(?:MediaTek|Dimensity)\b", re.I),
}

_WINDOW_PATTERNS = [
    re.compile(r"\b(?:early|mid|late)[- ]20\d{2}\b", re.I),
    re.compile(r"\b(?:Q[1-4]|H[12])\s*20\d{2}\b", re.I),
    re.compile(
        r"\b(?:January|February|March|April|May|June|July|August|September|"
        r"October|November|December)\s+20\d{2}\b",
        re.I,
    ),
    re.compile(r"\b20\d{2}-\d{2}\b"),
]


def _local_name(tag: str) -> str:
    return tag.rsplit("}", 1)[-1].lower()


def _plain_text(value: str | None) -> str:
    if not value:
        return ""
    text = (
        BeautifulSoup(value, "html.parser").get_text(" ")
        if "<" in value or "&" in value
        else value
    )
    text = unescape(text)
    return re.sub(r"\s+", " ", text).strip()


def _first_child_text(element: ET.Element, names: set[str]) -> str:
    for child in element:
        if _local_name(child.tag) in names:
            text = _plain_text("".join(child.itertext()))
            if text:
                return text
    return ""


def _entry_link(element: ET.Element) -> str:
    for child in element:
        if _local_name(child.tag) != "link":
            continue
        href = (child.attrib.get("href") or "").strip()
        rel = (child.attrib.get("rel") or "alternate").strip().lower()
        if href and rel in {"", "alternate"}:
            return href
    text = _first_child_text(element, {"link"})
    return text


def _parse_published(value: str) -> datetime | None:
    raw = (value or "").strip()
    if not raw:
        return None
    try:
        parsed = parsedate_to_datetime(raw)
    except (TypeError, ValueError, OverflowError):
        try:
            parsed = datetime.fromisoformat(raw.replace("Z", "+00:00"))
        except (TypeError, ValueError):
            return None
    if parsed.tzinfo is None:
        parsed = parsed.replace(tzinfo=timezone.utc)
    return parsed.astimezone(timezone.utc)


def _canonical_url(value: str) -> str:
    try:
        parts = urlsplit(value.strip())
    except ValueError:
        return ""
    if parts.scheme != "https" or not parts.hostname or parts.username or parts.password:
        return ""
    query = [
        (key, item)
        for key, item in parse_qsl(parts.query, keep_blank_values=True)
        if not key.lower().startswith("utm_")
        and key.lower() not in {"fbclid", "gclid", "mc_cid", "mc_eid"}
    ]
    path = re.sub(r"/{2,}", "/", parts.path or "/")
    return urlunsplit(("https", parts.netloc.lower(), path, urlencode(query), ""))


def _signal_id(source_id: str, url: str) -> str:
    digest = hashlib.sha256(f"{source_id}|{url}".encode("utf-8")).hexdigest()
    return digest[:24]


def _extract_product(text: str) -> tuple[str | None, str | None, str | None]:
    for pattern, brand, category in _PRODUCT_PATTERNS:
        match = pattern.search(text)
        if match:
            hint = re.sub(r"\s+", " ", match.group(0)).strip(" .,:;|-")
            hint = hint[:96]
            return brand, hint, category
    for brand, pattern in _BRAND_TERMS.items():
        if pattern.search(text):
            category = "chip" if brand in {"Qualcomm", "MediaTek"} else "phone"
            return brand, None, category
    return None, None, None


def _extract_window(text: str) -> str | None:
    for pattern in _WINDOW_PATTERNS:
        match = pattern.search(text)
        if match:
            return match.group(0)
    return None


def _dedupe_signals(signals: list[dict]) -> list[dict]:
    """Keep one best attestation per product while retaining distinct products."""
    best_by_product: dict[tuple[str, str], dict] = {}
    without_product: list[dict] = []
    for signal in signals:
        product = re.sub(
            r"\W+",
            " ",
            str(signal.get("productHint") or "").lower(),
        ).strip()
        if not product:
            without_product.append(signal)
            continue
        brand = re.sub(
            r"\W+",
            " ",
            str(signal.get("brand") or "").lower(),
        ).strip()
        key = (brand, product)
        current = best_by_product.get(key)
        if current is None:
            best_by_product[key] = signal
            continue
        candidate_rank = (
            _EVIDENCE_RANK.get(signal.get("evidenceLevel"), 0),
            _SOURCE_TIER_RANK.get(signal.get("sourceTier"), 0),
            bool(signal.get("expectedWindow")),
            signal.get("publishedAt") or "",
        )
        current_rank = (
            _EVIDENCE_RANK.get(current.get("evidenceLevel"), 0),
            _SOURCE_TIER_RANK.get(current.get("sourceTier"), 0),
            bool(current.get("expectedWindow")),
            current.get("publishedAt") or "",
        )
        if candidate_rank > current_rank:
            best_by_product[key] = signal
    deduped = [*best_by_product.values(), *without_product]
    deduped.sort(key=lambda item: item.get("publishedAt") or "", reverse=True)
    return deduped


def _classify_evidence(source: dict, text: str) -> str:
    official = source["id"] in _OFFICIAL_SOURCES
    if _RUMOR_TERMS.search(text):
        return "rumor"
    if official and _TEASER_TERMS.search(text):
        return "teased"
    if official and _LAUNCH_TERMS.search(text):
        return "announced"
    return "reported"


def _public_error(exc: Exception) -> str:
    """Return a useful health label without leaking transport internals."""
    if isinstance(exc, httpx.TimeoutException):
        return "来源响应超时"
    if isinstance(exc, httpx.HTTPStatusError):
        return f"来源返回 HTTP {exc.response.status_code}"
    if isinstance(exc, httpx.RequestError):
        return "来源网络请求失败"
    return "来源内容暂时不可用"


def _is_relevant(title: str, summary: str, source: dict) -> bool:
    # A brand mention alone is not a product signal. Apple often publishes
    # services, research, and financial news that would otherwise look like a
    # launch because those headlines also contain words such as "introduces".
    _, product_hint, category = _extract_product(title)
    if category is None or not product_hint:
        return False
    if not (
        _LAUNCH_TERMS.search(title)
        or _RUMOR_TERMS.search(title)
        or _TEASER_TERMS.search(title)
    ):
        return False
    if _EXCLUDE_TERMS.search(title):
        return False
    return True


def parse_upcoming_feed(
    payload: str,
    source: dict,
    *,
    fetched_at: datetime,
) -> list[dict]:
    """Parse RSS or Atom and retain only attributable mobile launch signals."""
    try:
        root = ET.fromstring(payload.lstrip("\ufeff"))
    except ET.ParseError:
        return []
    entries = [
        element for element in root.iter()
        if _local_name(element.tag) in {"item", "entry"}
    ]
    signals: list[dict] = []
    for entry in entries[:MAX_ITEMS_PER_SOURCE]:
        title = _first_child_text(entry, {"title"})
        summary = _first_child_text(
            entry,
            {"description", "summary", "content", "encoded"},
        )
        url = _canonical_url(_entry_link(entry))
        published = _parse_published(
            _first_child_text(
                entry,
                {"pubdate", "published", "updated", "date", "created"},
            )
        )
        if not title or not url or not published:
            continue
        if published > fetched_at + timedelta(hours=6):
            continue
        if published < fetched_at - timedelta(days=46):
            continue
        if not _is_relevant(title, summary, source):
            continue
        text = f"{title} {summary}"
        evidence = _classify_evidence(source, text)
        ttl_hours = EVIDENCE_TTL_HOURS[evidence]
        if published < fetched_at - timedelta(hours=ttl_hours):
            continue
        brand, product_hint, category = _extract_product(text)
        signals.append({
            "id": _signal_id(source["id"], url),
            "sourceId": source["id"],
            "sourceName": source["name"],
            "sourceUrl": source["homepage"],
            "sourceKind": source["kind"],
            "sourceTier": source["tier"],
            "title": title[:220],
            "url": url,
            "publishedAt": published.isoformat(timespec="seconds"),
            "fetchedAt": fetched_at.isoformat(timespec="seconds"),
            "evidenceLevel": evidence,
            "brand": brand,
            "productHint": product_hint,
            "category": category or "device",
            "expectedWindow": _extract_window(text),
            "expiresAt": (
                published + timedelta(hours=ttl_hours)
            ).isoformat(timespec="seconds"),
        })
    return signals


async def _fetch_source(
    client: httpx.AsyncClient,
    source: dict,
    checked_at: datetime,
) -> tuple[dict, list[dict]]:
    health = {
        "id": source["id"],
        "name": source["name"],
        "url": source["homepage"],
        "feedUrl": source["url"],
        "kind": source["kind"],
        "tier": source["tier"],
        "status": "error",
        "checkedAt": checked_at.isoformat(timespec="seconds"),
        "lastSuccessAt": None,
        "itemCount": 0,
        "error": None,
    }
    try:
        response = await client.get(
            source["url"],
            headers={
                "User-Agent": USER_AGENT,
                "Accept": "application/rss+xml, application/atom+xml, application/xml, text/xml;q=0.9, */*;q=0.5",
            },
            timeout=REQUEST_TIMEOUT,
        )
        response.raise_for_status()
        signals = parse_upcoming_feed(
            response.text,
            source,
            fetched_at=checked_at,
        )
        health.update({
            "status": "ok",
            "lastSuccessAt": checked_at.isoformat(timespec="seconds"),
            "itemCount": len(signals),
        })
        return health, signals
    except Exception as exc:  # noqa: BLE001
        health["error"] = _public_error(exc)
        return health, []


async def fetch_upcoming_products(
    *,
    now: datetime | None = None,
) -> dict:
    """Fetch all public feeds concurrently and keep partial successes."""
    checked_at = (now or datetime.now(timezone.utc)).astimezone(timezone.utc)
    semaphore = asyncio.Semaphore(4)

    async with httpx.AsyncClient(follow_redirects=True) as client:
        async def guarded(source: dict):
            async with semaphore:
                return await _fetch_source(client, source, checked_at)

        results = await asyncio.gather(
            *(guarded(source) for source in UPCOMING_SOURCES),
            return_exceptions=True,
        )

    health: list[dict] = []
    signals: list[dict] = []
    for source, result in zip(UPCOMING_SOURCES, results):
        if isinstance(result, Exception):
            health.append({
                "id": source["id"],
                "name": source["name"],
                "url": source["homepage"],
                "feedUrl": source["url"],
                "kind": source["kind"],
                "tier": source["tier"],
                "status": "error",
                "checkedAt": checked_at.isoformat(timespec="seconds"),
                "lastSuccessAt": None,
                "itemCount": 0,
                "error": _public_error(result),
            })
            continue
        source_health, source_signals = result
        health.append(source_health)
        signals.extend(source_signals)

    # Prefer an official copy when two feeds publish the same headline.
    unique: dict[str, dict] = {}
    for signal in signals:
        key = re.sub(r"\W+", " ", signal["title"].lower()).strip()
        current = unique.get(key)
        if current is None:
            unique[key] = signal
            continue
        current_rank = (
            current.get("sourceTier") != "S0",
            current.get("publishedAt", ""),
        )
        candidate_rank = (
            signal.get("sourceTier") != "S0",
            signal.get("publishedAt", ""),
        )
        if candidate_rank < current_rank:
            unique[key] = signal

    signals = _dedupe_signals(list(unique.values()))[:MAX_SIGNALS]
    successful = sum(1 for item in health if item["status"] == "ok")
    status = (
        "ok" if successful == len(health)
        else "degraded" if successful
        else "error"
    )
    return {
        "generatedAt": checked_at.isoformat(timespec="seconds"),
        "status": status,
        "signals": signals,
        "sources": health,
    }


def save_upcoming_collection(collection: dict) -> int:
    """Persist the latest source health and launch signals for cache fallback."""
    checked_at = collection["generatedAt"]
    checked_at_value = parse_iso_datetime(checked_at) or datetime.now(timezone.utc)
    cutoff = (
        checked_at_value - timedelta(days=120)
    ).isoformat(timespec="seconds")
    saved = 0
    with get_conn() as conn:
        for health in collection.get("sources", []):
            previous = conn.execute(
                "SELECT last_success_at FROM hardware_upcoming_source_health "
                "WHERE source_id=?",
                (health["id"],),
            ).fetchone()
            last_success = health.get("lastSuccessAt")
            if not last_success and previous:
                last_success = previous["last_success_at"]
            conn.execute(
                """INSERT INTO hardware_upcoming_source_health(
                       source_id, source_name, source_url, feed_url,
                       source_kind, source_tier, status, checked_at,
                       last_success_at, item_count, error
                   ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                   ON CONFLICT(source_id) DO UPDATE SET
                       source_name=excluded.source_name,
                       source_url=excluded.source_url,
                       feed_url=excluded.feed_url,
                       source_kind=excluded.source_kind,
                       source_tier=excluded.source_tier,
                       status=excluded.status,
                       last_success_at=excluded.last_success_at,
                       item_count=excluded.item_count,
                       checked_at=excluded.checked_at,
                       error=excluded.error""",
                (
                    health["id"],
                    health["name"],
                    health["url"],
                    health["feedUrl"],
                    health["kind"],
                    health["tier"],
                    health["status"],
                    health["checkedAt"],
                    last_success,
                    int(health.get("itemCount") or 0),
                    health.get("error"),
                ),
            )
        for signal in collection.get("signals", []):
            conn.execute(
                """INSERT INTO hardware_upcoming_signals(
                       id, source_id, source_name, source_url, source_kind,
                       source_tier, title, url, published_at, fetched_at,
                       evidence_level, brand, product_hint, category,
                       expected_window, expires_at, first_seen_at, last_seen_at
                   ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                   ON CONFLICT(id) DO UPDATE SET
                       source_id=excluded.source_id,
                       source_name=excluded.source_name,
                       source_url=excluded.source_url,
                       source_kind=excluded.source_kind,
                       source_tier=excluded.source_tier,
                       title=excluded.title,
                       url=excluded.url,
                       published_at=excluded.published_at,
                       fetched_at=excluded.fetched_at,
                       evidence_level=excluded.evidence_level,
                       brand=excluded.brand,
                       product_hint=excluded.product_hint,
                       category=excluded.category,
                       expected_window=excluded.expected_window,
                       expires_at=excluded.expires_at,
                       last_seen_at=excluded.last_seen_at""",
                (
                    signal["id"],
                    signal["sourceId"],
                    signal["sourceName"],
                    signal["sourceUrl"],
                    signal["sourceKind"],
                    signal["sourceTier"],
                    signal["title"],
                    signal["url"],
                    signal["publishedAt"],
                    signal["fetchedAt"],
                    signal["evidenceLevel"],
                    signal.get("brand"),
                    signal.get("productHint"),
                    signal.get("category") or "device",
                    signal.get("expectedWindow"),
                    signal["expiresAt"],
                    signal["fetchedAt"],
                    signal["fetchedAt"],
                ),
            )
            saved += 1
        conn.execute(
            "DELETE FROM hardware_upcoming_signals WHERE published_at < ?",
            (cutoff,),
        )
        conn.execute(
            "DELETE FROM hardware_upcoming_source_health WHERE checked_at < ?",
            (cutoff,),
        )
    return saved


def _empty_snapshot(now: datetime) -> dict:
    return {
        "version": UPCOMING_VERSION,
        "generatedAt": now.isoformat(timespec="seconds"),
        "observedAt": None,
        "status": "unavailable",
        "signals": [],
        "sources": [],
        "policy": {
            "rumorHours": EVIDENCE_TTL_HOURS["rumor"],
            "reportedHours": EVIDENCE_TTL_HOURS["reported"],
            "teasedHours": EVIDENCE_TTL_HOURS["teased"],
            "announcedHours": EVIDENCE_TTL_HOURS["announced"],
            "staleGraceHours": STALE_GRACE_HOURS,
            "specsFromSignals": False,
            "releaseDatesInferred": False,
            "attributionRequired": True,
        },
    }


def build_upcoming_snapshot(*, now: datetime | None = None) -> dict:
    """Read persisted signals and expose an explicit live/cached health state."""
    current = (now or datetime.now(timezone.utc)).astimezone(timezone.utc)
    empty = _empty_snapshot(current)
    try:
        with get_conn() as conn:
            health_rows = conn.execute(
                "SELECT * FROM hardware_upcoming_source_health"
            ).fetchall()
            signal_rows = conn.execute(
                "SELECT * FROM hardware_upcoming_signals "
                "ORDER BY published_at DESC LIMIT 120"
            ).fetchall()
    except Exception:  # A pre-migration database must not break score snapshots.
        return empty
    if not health_rows and not signal_rows:
        return empty

    health = [dict(row) for row in health_rows]
    failed_sources = {
        row["source_id"] for row in health if row["status"] != "ok"
    }
    signals: list[dict] = []
    for row in signal_rows:
        published = parse_iso_datetime(row["published_at"])
        if published is None:
            continue
        age_hours = max(0.0, (current - published).total_seconds() / 3600)
        evidence = (
            row["evidence_level"]
            if row["evidence_level"] in EVIDENCE_TTL_HOURS
            else "reported"
        )
        ttl_hours = EVIDENCE_TTL_HOURS.get(
            evidence,
            EVIDENCE_TTL_HOURS["reported"],
        )
        cached_fallback = (
            row["source_id"] in failed_sources
            and age_hours <= ttl_hours + STALE_GRACE_HOURS
        )
        if age_hours > ttl_hours and not cached_fallback:
            continue
        freshness = (
            "stale" if cached_fallback and age_hours > ttl_hours
            else "new" if age_hours <= 12
            else "recent" if age_hours <= 72
            else "aging"
        )
        source = _SOURCE_BY_ID.get(row["source_id"], {})
        _, _, category = _extract_product(
            f"{row['title']} {row['product_hint'] or ''}"
        )
        signals.append({
            "id": row["id"],
            "sourceId": row["source_id"],
            "sourceName": row["source_name"],
            "sourceUrl": row["source_url"] or source.get("homepage"),
            "sourceKind": row["source_kind"] or source.get("kind"),
            "sourceTier": row["source_tier"] or source.get("tier"),
            "title": row["title"],
            "url": row["url"],
            "publishedAt": row["published_at"],
            "fetchedAt": row["fetched_at"],
            "evidenceLevel": evidence,
            "brand": row["brand"],
            "productHint": row["product_hint"],
            "category": category or "device",
            "expectedWindow": row["expected_window"],
            "expiresAt": row["expires_at"],
            "freshness": freshness,
        })
    signals = _dedupe_signals(signals)[:MAX_SIGNALS]

    successful = sum(1 for row in health if row["status"] == "ok")
    if not health:
        status = "stale" if signals else "unavailable"
    elif successful == 0:
        status = "stale" if signals else "unavailable"
    elif successful < len(health):
        status = "degraded"
    elif signals:
        status = "live"
    else:
        status = "empty"

    sources = [{
        "id": row["source_id"],
        "name": row["source_name"],
        "url": row["source_url"],
        "feedUrl": row["feed_url"],
        "kind": row["source_kind"],
        "tier": row["source_tier"],
        "status": row["status"],
        "checkedAt": row["checked_at"],
        "lastSuccessAt": row["last_success_at"],
        "itemCount": row["item_count"],
        "error": row["error"],
    } for row in sorted(health, key=lambda value: value["source_id"])]
    snapshot = _empty_snapshot(current)
    snapshot.update({
        "observedAt": max(
            (row["fetched_at"] for row in signal_rows),
            default=None,
        ),
        "status": status,
        "signals": signals,
        "sources": sources,
    })
    return snapshot


def upcoming_snapshot_envelope(*, now: datetime | None = None) -> dict:
    return {"upcoming": build_upcoming_snapshot(now=now)}
