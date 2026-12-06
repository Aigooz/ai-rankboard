"""Fetch and parse modelsage.cn leaderboard pages.

Two table layouts exist:
- AA boards: Rank | Model | Provider | Score | Input | Output | value
- Arena boards: Rank | range | Model | vendor | License | Elo +/- CI | votes | $/M in | $/M out | context
Columns are mapped by their localized header text, so CSS-hidden cells do not matter.
"""

import asyncio
from dataclasses import dataclass, field
from datetime import date, datetime, timezone
import re
import time
from typing import Any
from urllib.parse import urljoin, urlsplit

import csv
import httpx
import io
import json

from bs4 import BeautifulSoup

from .config import (
    AA_ARTICLES_URL,
    BASE_URL,
    LIVEBENCH_RELEASE,
    LIVEBENCH_URL,
    MAX_RETRIES,
    REQUEST_TIMEOUT,
    SWE_BENCH_DATA_URL,
    SWE_BENCH_URL,
    USER_AGENT,
)
from .url_safety import UnsafeUrlError, public_http_url, validate_fetch_url

_NUM_RE = re.compile(r"-?\d+(?:\.\d+)?")
_PARAMS_RE = re.compile(r"(\d+(?:\.\d+)?)\s*[bB]\b")
_K_RE = re.compile(r"^(\d+(?:\.\d+)?)\s*[kK]$")

MAX_REDIRECTS = 5
MAX_HTML_BYTES = 8 * 1024 * 1024
MAX_JSON_BYTES = 16 * 1024 * 1024
MAX_CSV_BYTES = 32 * 1024 * 1024
FETCH_DEADLINE_SECONDS = 75.0


@dataclass(frozen=True)
class BoardFetchResult:
    rows: list[dict]
    upstream_updated_at: str | None = None
    metadata: dict[str, Any] = field(default_factory=dict)
    evaluation_version: str | None = None

    def __len__(self) -> int:
        return len(self.rows)

    def __iter__(self):
        return iter(self.rows)

    def __getitem__(self, index):
        return self.rows[index]


def create_http_client() -> httpx.AsyncClient:
    """Create the only outbound client used by scrapers.

    Redirects are followed manually so every hop is revalidated. Environment
    proxies are ignored to keep destination checks meaningful.
    """
    return httpx.AsyncClient(
        follow_redirects=False,
        timeout=REQUEST_TIMEOUT,
        trust_env=False,
    )


def _retryable_status(status_code: int) -> bool:
    return status_code in {408, 425, 429} or 500 <= status_code <= 599


async def _read_limited_response(response: httpx.Response, max_bytes: int) -> bytes:
    declared = response.headers.get("content-length")
    if declared:
        try:
            if int(declared) > max_bytes:
                raise ValueError(f"response exceeds {max_bytes} byte limit")
        except ValueError:
            if declared.strip().isdigit():
                raise
    chunks: list[bytes] = []
    total = 0
    async for chunk in response.aiter_bytes():
        total += len(chunk)
        if total > max_bytes:
            raise ValueError(f"response exceeds {max_bytes} byte limit")
        chunks.append(chunk)
    return b"".join(chunks)


async def _fetch_bytes_once(
    client: httpx.AsyncClient,
    url: str,
    *,
    max_bytes: int,
) -> bytes:
    current = url
    for redirect_count in range(MAX_REDIRECTS + 1):
        current = await validate_fetch_url(current)
        async with client.stream(
            "GET",
            current,
            headers={"User-Agent": USER_AGENT},
            timeout=REQUEST_TIMEOUT,
            follow_redirects=False,
        ) as response:
            if response.is_redirect:
                if redirect_count >= MAX_REDIRECTS:
                    raise UnsafeUrlError("too many fetch redirects")
                location = response.headers.get("location")
                if not location:
                    raise UnsafeUrlError("redirect is missing a location")
                target = urljoin(str(response.url), location)
                if (
                    urlsplit(current).scheme.casefold() == "https"
                    and urlsplit(target).scheme.casefold() == "http"
                ):
                    raise UnsafeUrlError("HTTPS to HTTP redirect downgrade is forbidden")
                current = target
                continue
            response.raise_for_status()
            if response.status_code >= 300:
                raise httpx.HTTPStatusError(
                    f"unexpected redirect status {response.status_code}",
                    request=response.request,
                    response=response,
                )
            return await _read_limited_response(response, max_bytes)
    raise UnsafeUrlError("too many fetch redirects")


async def _fetch_text(
    client: httpx.AsyncClient,
    url: str,
    *,
    max_bytes: int,
) -> str:
    last_exc = None
    deadline = time.monotonic() + FETCH_DEADLINE_SECONDS
    async with asyncio.timeout(FETCH_DEADLINE_SECONDS):
        for attempt in range(MAX_RETRIES + 1):
            try:
                body = await _fetch_bytes_once(client, url, max_bytes=max_bytes)
                encoding = "utf-8"
                if body.startswith(b"\xef\xbb\xbf"):
                    encoding = "utf-8-sig"
                return body.decode(encoding)
            except UnsafeUrlError:
                raise
            except httpx.HTTPStatusError as exc:
                if not _retryable_status(exc.response.status_code):
                    raise
                last_exc = exc
            except (httpx.TimeoutException, httpx.TransportError) as exc:
                last_exc = exc
            if attempt < MAX_RETRIES:
                remaining = deadline - time.monotonic()
                if remaining <= 0:
                    break
                await asyncio.sleep(min(2 * (attempt + 1), remaining))
    raise RuntimeError(f"fetch failed after {MAX_RETRIES + 1} attempts: {url}") from last_exc


async def fetch_html(
    client: httpx.AsyncClient,
    url: str,
    *,
    max_bytes: int = MAX_HTML_BYTES,
) -> str:
    return await _fetch_text(client, url, max_bytes=max_bytes)


async def fetch_json(client: httpx.AsyncClient, url: str):
    text = await _fetch_text(client, url, max_bytes=MAX_JSON_BYTES)
    return json.loads(text)


async def fetch_csv(client: httpx.AsyncClient, url: str) -> list[dict]:
    text = await fetch_html(client, url, max_bytes=MAX_CSV_BYTES)
    return list(csv.DictReader(io.StringIO(text)))


def _cell_text(cell) -> str:
    return cell.get_text(" ", strip=True) if cell else ""


def _first_float(text: str):
    m = _NUM_RE.search(text.replace(",", ""))
    return float(m.group()) if m else None


def _parse_votes(text: str):
    m = _K_RE.match(text.strip())
    if m:
        return int(float(m.group(1)) * 1000)
    digits = re.sub(r"[^\d]", "", text)
    return int(digits) if digits else None


def slugify(name: str) -> str:
    s = name.strip().lower()
    s = s.replace("+", " plus ")
    s = re.sub(r"[^a-z0-9\u4e00-\u9fff]+", "-", s)
    return s.strip("-")


def _header_map(row) -> dict:
    return {th.get_text(strip=True): i for i, th in enumerate(row.find_all("th"))}


_AA_HEADER_ALIASES = {
    "rank": ("Rank", "排名"),
    "model": ("Model", "模型"),
    "vendor": ("Provider", "厂商"),
    "score": ("Score", "得分"),
    "input": ("Input", "输入"),
    "output": ("Output", "输出"),
}


def _aliased_header_index(header: dict, aliases: tuple[str, ...]) -> int | None:
    return next((header[name] for name in aliases if name in header), None)


def parse_aa_board(html: str) -> list:
    soup = BeautifulSoup(html, "html.parser")
    table = soup.find("table")
    if not table:
        raise ValueError("AA board: no table found")
    head = table.find("thead")
    if not head or not head.find("tr"):
        raise ValueError("AA board: missing table header")
    header = _header_map(head.find("tr"))
    columns = {
        key: _aliased_header_index(header, aliases)
        for key, aliases in _AA_HEADER_ALIASES.items()
    }
    missing = [
        key
        for key in ("rank", "model", "vendor", "score")
        if columns[key] is None
    ]
    if missing:
        raise ValueError(f"AA board: missing required columns: {', '.join(missing)}")

    body = table.find("tbody")
    if not body:
        raise ValueError("AA board: missing table body")
    rows = []
    for tr in body.find_all("tr"):
        cells = tr.find_all("td")
        if len(cells) < 4:
            raise ValueError("AA board: malformed row")
        model_a = cells[columns["model"]].find("a", href=re.compile(r"^/model/"))
        if not model_a:
            raise ValueError("AA board: model link missing or malformed")
        # prefer the bold model-name span; ignore tier badges like "★ 前沿" inside the link
        name_span = model_a.find("span", class_=re.compile(r"font-semibold"))
        name = (name_span if name_span else model_a).get_text(strip=True)
        if not name:
            raise ValueError("AA board: model name is empty")
        slug = model_a["href"].rsplit("/", 1)[-1]
        vendor = _cell_text(cells[columns["vendor"]]) or None
        score = _first_float(_cell_text(cells[columns["score"]]))
        if score is None:
            raise ValueError(f"AA board: score parse failed for {name!r}")
        price_in = (
            _first_float(_cell_text(cells[columns["input"]]))
            if columns["input"] is not None
            else None
        )
        price_out = (
            _first_float(_cell_text(cells[columns["output"]]))
            if columns["output"] is not None
            else None
        )
        rank_val = _first_float(_cell_text(cells[columns["rank"]]))
        if rank_val is None:
            # rank 解析不出来时直接报错，让整榜走失败路径保留旧数据，
            # 而不是落到 rank 0 被"同名次去重"吞掉。
            raise ValueError(f"AA board: rank parse failed for {name!r}")
        rows.append({
            "slug": slug,
            "name": name,
            "vendor": vendor,
            "rank": int(rank_val or 0),
            "score": score,
            "score_ci": None,
            "votes": None,
            "license": None,
            "context_window": None,
            "price_in": price_in,
            "price_out": price_out,
            "currency": "CNY",
            "source_url": f"{BASE_URL}/model/{slug}",
        })
    if not rows:
        raise ValueError("AA board: no rows parsed")
    return rows


def parse_arena_board(html: str) -> list:
    soup = BeautifulSoup(html, "html.parser")
    table = soup.find("table")
    if not table:
        raise ValueError("Arena board: no table found")
    header = _header_map(table.find("thead").find("tr"))
    elo_key = "Elo 分" if "Elo 分" in header else ("Elo" if "Elo" in header else None)
    rows = []
    for tr in table.find("tbody").find_all("tr"):
        cells = tr.find_all("td")
        if len(cells) < 4:
            continue
        model_cell = cells[header["Model"]]
        model_a = model_cell.find("a") or model_cell
        name = model_a.get_text(strip=True)
        if not name:
            continue
        elo_text = _cell_text(cells[header[elo_key]]) if elo_key else ""
        score = _first_float(elo_text)
        ci_m = re.search(r"±\s*(\d+(?:\.\d+)?)", elo_text)
        votes = _parse_votes(_cell_text(cells[header["投票数"]])) if "投票数" in header else None
        price_in = _first_float(_cell_text(cells[header["输入 $/M"]])) if "输入 $/M" in header else None
        price_out = _first_float(_cell_text(cells[header["输出 $/M"]])) if "输出 $/M" in header else None
        context = _cell_text(cells[header["上下文"]]) if "上下文" in header else None
        license_ = _cell_text(cells[header["License"]]) if "License" in header else None
        rank_val = _first_float(_cell_text(cells[header["Rank"]]))
        if rank_val is None:
            raise ValueError(f"Arena board: rank parse failed for {name!r}")
        href = model_a.get("href") if hasattr(model_a, "get") else None
        rows.append({
            "slug": slugify(name),
            "name": name,
            "vendor": _cell_text(cells[header["厂商"]]) or None,
            "rank": int(rank_val or 0),
            "score": score,
            "score_ci": float(ci_m.group(1)) if ci_m else None,
            "votes": votes,
            "license": license_ or None,
            "context_window": context or None,
            "price_in": price_in,
            "price_out": price_out,
            "currency": "USD",
            "source_url": public_http_url(href),
        })
    return rows


def parse_board(board: dict, html: str) -> list:
    if board["score_type"] == "aa_index":
        return parse_aa_board(html)
    return parse_arena_board(html)


def parse_release_date(html: str) -> str | None:
    """Only explicit model releaseDate; never datePublished/modified/created."""
    def dates(payload):
        if isinstance(payload, list):
            for item in payload:
                yield from dates(item)
        elif isinstance(payload, dict):
            value = payload.get("releaseDate")
            if isinstance(value, str) and re.fullmatch(r"\d{4}-\d{2}-\d{2}", value):
                try:
                    date.fromisoformat(value)
                except ValueError:
                    pass
                else:
                    yield value
            if "@graph" in payload:
                yield from dates(payload["@graph"])

    soup = BeautifulSoup(html, "html.parser")
    found = set()
    for tag in soup.find_all("script", type="application/ld+json"):
        try:
            found.update(dates(json.loads(tag.string or "")))
        except (json.JSONDecodeError, TypeError):
            continue
    return next(iter(found)) if len(found) == 1 else None


async def fetch_missing_model_dates(models: list[dict]) -> dict[str, dict[str, str]]:
    """Resolve canonical identities through actual ModelSage links, not guessed URLs.

    Later sources can replace a model's source_url with its vendor website. Read
    public ModelSage board links again so this does not disable date enrichment.
    """
    from .boards import BOARDS
    from .model_identity import canonical_model_slug

    wanted = {model["slug"] for model in models}
    candidates: dict[str, set[str]] = {slug: set() for slug in wanted}
    for model in models:
        url = model.get("source_url") or ""
        if url.startswith("https://modelsage.cn/model/"):
            candidates[model["slug"]].add(url)
    async with create_http_client() as client:
        for board in BOARDS:
            if not board.get("path"):
                continue
            try:
                html = await fetch_html(client, BASE_URL + board["path"])
                rows = parse_board(board, html)
                for row in rows:
                    slug = canonical_model_slug(row["name"], row["slug"])
                    url = row.get("source_url") or ""
                    if slug in wanted and url.startswith("https://modelsage.cn/model/"):
                        candidates[slug].add(url)
            except Exception as exc:  # noqa: BLE001
                print(f"release date identity discovery failed: {board['slug']}: {type(exc).__name__}")
    dates = await fetch_model_release_dates(sorted({url for urls in candidates.values() for url in urls}))
    result = {}
    for slug, urls in candidates.items():
        resolved = [(dates[url], url) for url in sorted(urls) if url in dates]
        # Conflicting evidence is left missing, not resolved by picking a date.
        if resolved and len({item[0] for item in resolved}) == 1:
            value, source = resolved[0]
            result[slug] = {"release_date": value, "source_url": source}
    return result


async def fetch_model_release_dates(urls: list[str]) -> dict[str, str]:
    """Fetch release dates from ModelSage model detail pages."""
    result: dict[str, str] = {}
    semaphore = asyncio.Semaphore(8)

    async with create_http_client() as client:
        async def fetch_one(url: str) -> None:
            async with semaphore:
                try:
                    html = await fetch_html(client, url)
                    release_date = parse_release_date(html)
                    if release_date:
                        result[url] = release_date
                except Exception as exc:  # noqa: BLE001
                    # A missing date must not break the whole leaderboard refresh.
                    print(f"release date fetch failed: {url}: {exc}")

        await asyncio.gather(*(fetch_one(url) for url in urls))
    return result


_VENDOR_RULES = [
    ("claude", "Anthropic"),
    ("deepseek", "DeepSeek"),
    ("gemini", "Google DeepMind"),
    ("glm", "Zhipu AI"),
    ("gpt", "OpenAI"),
    ("grok", "xAI"),
    ("kimi", "Moonshot AI"),
    ("minimax", "MiniMax"),
    ("nemotron", "NVIDIA"),
    ("qwen", "Alibaba Qwen"),
]


def _livebench_vendor(model_id: str) -> str | None:
    lower = model_id.lower()
    for prefix, vendor in _VENDOR_RULES:
        if lower.startswith(prefix):
            return vendor
    return None


def _livebench_name(model_id: str) -> str:
    """Turn LiveBench's model ids into compact human-facing labels."""
    value = model_id.strip()
    lower = value.lower()

    match = re.match(r"claude-(opus|sonnet|haiku|fable)-(\d+)(?:-(\d+))?-(.*)", lower)
    if match:
        family, major, minor, rest = match.groups()
        version = f"{major}.{minor}" if minor else major
        return "Claude %s %s (%s)" % (version, family.capitalize(), _pretty_suffix(rest))

    match = re.match(r"deepseek-v(\d+(?:\.\d+)?)(?:-(.*))?", lower)
    if match:
        version, rest = match.groups()
        return "DeepSeek V%s%s" % (version, " (%s)" % _pretty_suffix(rest) if rest else "")

    match = re.match(r"gemini-(\d+(?:\.\d+)?)(?:-(.*))?", lower)
    if match:
        version, rest = match.groups()
        return "Gemini %s%s" % (version, " (%s)" % _pretty_suffix(rest) if rest else "")

    match = re.match(r"gpt-(\d+(?:\.\d+)?)(?:-(.*))?", lower)
    if match:
        version, rest = match.groups()
        return "GPT %s%s" % (version, " (%s)" % _pretty_suffix(rest) if rest else "")

    match = re.match(r"qwen(\d+(?:\.\d+)?)(?:-(.*))?", lower)
    if match:
        version, rest = match.groups()
        return "Qwen%s%s" % (version, " (%s)" % _pretty_suffix(rest) if rest else "")

    return " ".join(token.upper() if token in {"glm", "gpt"} else token.capitalize() for token in lower.split("-"))


def _pretty_suffix(value: str) -> str:
    if not value:
        return ""
    tokens = []
    for token in value.split("-"):
        if token in {"thinking", "auto", "preview", "effort"} or token.isdigit():
            continue
        elif len(token) <= 3 and token in {"b", "k", "max", "pro"}:
            tokens.append(token.upper())
        else:
            tokens.append(token.capitalize())
    return ", ".join(tokens)


def parse_livebench_board(
    table_rows: list[dict],
    categories: dict[str, list[str]],
    cost_rows: list[dict] | None,
    category: str,
) -> list:
    wanted = list(categories.keys()) if category == "*" else [category]
    missing = [name for name in wanted if name not in categories]
    if missing:
        raise ValueError(f"LiveBench categories missing: {', '.join(missing)}")

    costs = {
        row.get("model", ""): (
            _first_float(row.get("input_price_per_million", "") or ""),
            _first_float(row.get("output_price_per_million", "") or ""),
        )
        for row in (cost_rows or [])
    }
    ranked = []
    for row in table_rows:
        model_id = row.get("model", "").strip()
        if not model_id:
            continue
        all_values = []
        for category_name in wanted:
            values = []
            for task in categories[category_name]:
                score = _first_float(row.get(task, "") or "")
                if score is not None:
                    values.append(score)
            if values:
                all_values.append(sum(values) / len(values))
        if not all_values:
            continue
        price_in, price_out = costs.get(model_id, (None, None))
        ranked.append({
            "slug": model_id,
            "name": _livebench_name(model_id),
            "vendor": _livebench_vendor(model_id),
            "rank": 0,
            "score": round(sum(all_values) / len(all_values), 3),
            "score_ci": None,
            "votes": None,
            "license": None,
            "context_window": None,
            "price_in": price_in,
            "price_out": price_out,
            "currency": "USD",
            "source_url": f"{LIVEBENCH_URL}/leaderboard",
        })
    ranked.sort(key=lambda row: row["score"] or 0, reverse=True)
    for index, row in enumerate(ranked, 1):
        row["rank"] = index
    return ranked


def parse_swe_bench_board(data: dict, board_name: str) -> list:
    if not isinstance(data, dict) or not isinstance(data.get("leaderboards"), list):
        raise ValueError("SWE-bench: invalid leaderboard JSON")
    board = next((item for item in data["leaderboards"] if item.get("name") == board_name), None)
    if board is None:
        raise ValueError(f"SWE-bench board not found: {board_name}")
    rows = [item for item in board.get("results", []) if item.get("resolved") is not None]
    rows.sort(key=lambda item: (float(item.get("resolved") or 0), -float(item.get("cost") or 0)), reverse=True)
    parsed = []
    for rank, item in enumerate(rows, 1):
        name = (item.get("model_display") or item.get("name") or "").strip()
        if not name:
            continue
        os_model = item.get("os_model")
        parsed.append({
            "slug": re.sub(r"[^a-z0-9]+", "-", name.lower()).strip("-"),
            "name": name,
            "vendor": item.get("model_org") or None,
            "rank": rank,
            "score": _first_float(str(item.get("resolved") or "")),
            "score_ci": None,
            "votes": None,
            "license": "open" if os_model is True else ("proprietary" if os_model is False else None),
            "context_window": None,
            "price_in": None,
            "price_out": None,
            "currency": "USD",
            "source_url": SWE_BENCH_URL,
        })
    return parsed


async def fetch_livebench_board(board: dict, fetch_cache: dict | None = None) -> list:
    release = board.get("release", LIVEBENCH_RELEASE)
    cache_key = f"livebench_v1:{release}"
    cached = fetch_cache.get(cache_key) if fetch_cache is not None else None
    if cached is None:
        file_release = release.replace("-", "_")
        async with create_http_client() as client:
            base = f"{LIVEBENCH_URL}/v1"
            table = await fetch_csv(client, f"{base}/table_{file_release}.csv")
            categories = await fetch_json(client, f"{base}/categories_{file_release}.json")
            try:
                costs = await fetch_csv(client, f"{base}/cost_{file_release}.csv")
            except httpx.HTTPStatusError as exc:
                # 新版 LiveBench 已移除 cost_*.csv，榜单分数仍可用，价格允许为空。
                if exc.response.status_code != 404:
                    raise
                costs = []
        cached = (table, categories, costs)
        if fetch_cache is not None:
            fetch_cache[cache_key] = cached
    table, categories, costs = cached
    return parse_livebench_board(table, categories, costs, board.get("category", "*"))


async def fetch_swe_bench_board(board: dict, fetch_cache: dict | None = None) -> list:
    cache_key = f"swe_bench:{SWE_BENCH_DATA_URL}"
    data = fetch_cache.get(cache_key) if fetch_cache is not None else None
    if data is None:
        async with create_http_client() as client:
            data = await fetch_json(client, SWE_BENCH_DATA_URL)
        if fetch_cache is not None:
            fetch_cache[cache_key] = data
    return parse_swe_bench_board(data, board.get("swe_board", "Verified"))


async def fetch_board(
    board: dict,
    livebench_cache: dict | None = None,
    fetch_cache: dict | None = None,
) -> BoardFetchResult:
    run_cache = fetch_cache if fetch_cache is not None else livebench_cache
    if board.get("kind") == "livebench_v2":
        from .livebench_v2 import bundle_url, latest_release, upstream_updated_at, parse_board as parse_v2_board
        cache = run_cache if run_cache is not None else {}
        if "release" not in cache:
            async with create_http_client() as client:
                html = await fetch_html(client, LIVEBENCH_URL + "/")
                bundle = await fetch_html(client, bundle_url(html))
                release = latest_release(html, bundle)
                base = f"{LIVEBENCH_URL}/data/{release}"
                table = await fetch_csv(client, base + "/table.csv")
                categories = await fetch_json(client, base + "/categories.json")
                # Pricing is optional and never derived from task costs.
                try:
                    costs = await fetch_csv(client, base + "/cost.csv")
                except Exception:
                    costs = []
            cache.update(release=release, table=table, categories=categories, costs=costs,
                         updated_at=upstream_updated_at(bundle))
        release = cache["release"]
        day = f"{release[:4]}-{release[4:6]}-{release[6:]}"
        return BoardFetchResult(
            rows=parse_v2_board(cache["table"], cache["categories"], cache["costs"], board["category"]),
            evaluation_version="LiveBench 2.0 / " + day,
            upstream_updated_at=cache.get("updated_at"),
        )
    if board.get("kind") in {"aider_polyglot", "evalplus"}:
        from .public_sources import AIDER_DATA_URL, EVALPLUS_DATA_URL, parse_aider_polyglot, parse_evalplus
        async with create_http_client() as client:
            if board["kind"] == "aider_polyglot":
                rows = parse_aider_polyglot(await fetch_html(client, AIDER_DATA_URL))
            else:
                cache_key = f"evalplus:{EVALPLUS_DATA_URL}"
                data = run_cache.get(cache_key) if run_cache is not None else None
                if data is None:
                    data = await fetch_json(client, EVALPLUS_DATA_URL)
                    if run_cache is not None:
                        run_cache[cache_key] = data
                rows = parse_evalplus(
                    data,
                    board.get("category", "humaneval+"),
                )
        return BoardFetchResult(rows=rows)
    if board.get("kind") == "bfcl":
        from .public_sources import BFCL_CSV_URL, parse_bfcl
        async with create_http_client() as client:
            rows = parse_bfcl(await fetch_csv(client, BFCL_CSV_URL))
        return BoardFetchResult(rows=rows)
    if board.get("kind") == "terminal_bench":
        from .public_sources import fetch_terminal_bench_submissions
        async with create_http_client() as client:
            rows = await fetch_terminal_bench_submissions(client, fetch_json)
        return BoardFetchResult(rows=rows)
    if board.get("kind") == "openrouter_usage":
        from .public_sources import (
            OPENROUTER_RANKINGS_URL,
            parse_openrouter_rankings,
        )
        async with create_http_client() as client:
            html = await fetch_html(client, OPENROUTER_RANKINGS_URL)
        rows, upstream_updated_at = parse_openrouter_rankings(
            html, today=datetime.now(timezone.utc).date()
        )
        return BoardFetchResult(
            rows=rows,
            upstream_updated_at=upstream_updated_at,
            metadata={
                "weekly_changes": {
                    row["slug"]: row["weekly_change"] for row in rows
                }
            },
        )
    if board.get("kind") == "benchlm_index":
        from .config import BENCHLM_DATA_URL, BENCHLM_MODELS_URL
        from .public_sources import parse_benchlm
        cache_key = f"benchlm:{BENCHLM_DATA_URL}"
        data = run_cache.get(cache_key) if run_cache is not None else None
        if data is None:
            async with create_http_client() as client:
                payload = await fetch_json(client, BENCHLM_DATA_URL)
                try:
                    models_payload = await fetch_json(client, BENCHLM_MODELS_URL)
                except Exception:  # noqa: BLE001
                    # Dates are supplementary; the official score payload remains usable.
                    models_payload = None
            data = parse_benchlm(payload, models_payload)
            if run_cache is not None:
                run_cache[cache_key] = data
        boards, evaluation_version, upstream_updated_at = data
        category = board.get("category", "overall")
        if category not in boards:
            raise ValueError(f"BenchLM: unknown board category {category}")
        return BoardFetchResult(
            rows=boards[category],
            evaluation_version=evaluation_version,
            upstream_updated_at=upstream_updated_at,
            metadata={
                "attribution": "Data from BenchLM.ai",
                "license": "CC BY-NC 4.0",
                "licenseUrl": "https://creativecommons.org/licenses/by-nc/4.0/",
                "sourceUrl": "https://benchlm.ai/",
            },
        )
    if board.get("kind") == "benchleader_index":
        from .config import BENCHLEADER_URL
        from .public_sources import parse_benchleader
        cache_key = f"benchleader:{BENCHLEADER_URL}"
        data = run_cache.get(cache_key) if run_cache is not None else None
        if data is None:
            async with create_http_client() as client:
                html = await fetch_html(client, BENCHLEADER_URL)
            data = parse_benchleader(html)
            if run_cache is not None:
                run_cache[cache_key] = data
        rows, upstream_updated_at = data
        return BoardFetchResult(
            rows=rows,
            upstream_updated_at=upstream_updated_at,
            evaluation_version="BenchLeader Index",
            metadata={
                "attribution": "Data from BenchLeader",
                "sourceUrl": BENCHLEADER_URL,
                "priceNote": "Blended 3 input : 1 output price is not mapped to input/output prices.",
            },
        )
    if board.get("kind") == "livebench":
        return BoardFetchResult(rows=await fetch_livebench_board(board, run_cache))
    if board.get("kind") == "swe_bench":
        return BoardFetchResult(rows=await fetch_swe_bench_board(board, run_cache))
    url = f"{BASE_URL}{board['path']}"
    async with create_http_client() as client:
        html = await fetch_html(client, url)
    return BoardFetchResult(rows=parse_board(board, html))


async def fetch_openrouter_catalog_models() -> list[dict]:
    """Fetch OpenRouter's public model metadata without affecting scores."""
    from .public_sources import fetch_openrouter_catalog

    async with create_http_client() as client:
        return await fetch_openrouter_catalog(client, fetch_json)


# 用量榜是 div 结构而非表格，行首为名次 span；数值单元格靠 title 文本锚定。
_USAGE_ROW_RE = re.compile(
    r"^\s*[^>]*?>(?P<position>\d+)</span>"
    r".*?(?:<a[^>]*href=\"(?P<url>/model/[^\"]+)\"[^>]*>(?P<aname>[^<]+)</a>"
    r"|<div[^>]*><span[^>]*>(?P<sname>[^<]+)</span></div>)"
    r".*?bar-fill"
    r".*?title=\"含输入[^\"]*\">(?P<tokens>[^<]+)</span>"
    r".*?title=\"占本周[^\"]*\">(?P<share>[\d.]+)%</span>"
    r".*?title=\"(?:调用量相对上周|上周未进前)[^\"]*\">(?P<wow>[^<]+)</span>",
    re.S,
)


def parse_usage_trend(html: str) -> dict:
    text = html.replace("<!-- -->", "")
    week = re.search(r"网关真实用量榜\s*·\s*(.*?)</div>", text)
    total = re.search(r"共消耗\s*([\d.]+\s*万亿)\s*token", text)
    platform_wow = re.search(r"平台总量环比\s*([+\-−][\d.]+)\s*%", text)

    entries = []
    chunks = re.split(r'<span class="w-5 shrink-0 text-right', text)[1:]
    for chunk in chunks:
        match = _USAGE_ROW_RE.search(chunk)
        if not match:
            continue
        name = (match.group("aname") or match.group("sname") or "").strip()
        if not name:
            continue
        entries.append({
            "position": int(match.group("position")),
            "name": name,
            "model_url": match.group("url"),
            "tokens": match.group("tokens").strip(),
            "share": float(match.group("share")),
            "wow": match.group("wow").strip(),
        })
    if not entries:
        raise ValueError("usage trends: no rows parsed")
    return {
        "week_label": week.group(1).strip() if week else "",
        "total_tokens": total.group(1) if total else "",
        "platform_wow": (platform_wow.group(1) + "%") if platform_wow else "",
        "entries": entries,
    }


async def fetch_usage_trend() -> dict:
    async with create_http_client() as client:
        html = await fetch_html(client, f"{BASE_URL}/trends")
    return parse_usage_trend(html)


# 文章卡片：链接 + 标题 + 日期，日期形如 "September 30, 2026"。
_ARTICLE_RE = re.compile(
    r'<a class="relative flex flex-col gap-4 group" href="(?P<url>/articles/[^"]+)">'
    r".*?<h3[^>]*>(?P<title>[^<]+)</h3>"
    r"(?:<p class=\"text-xs text-muted-foreground\">(?P<date>[^<]+)</p>)?",
    re.S,
)

_MONTHS = {
    "January": 1, "February": 2, "March": 3, "April": 4, "May": 5, "June": 6,
    "July": 7, "August": 8, "September": 9, "October": 10, "November": 11, "December": 12,
}


def _parse_article_date(raw: str | None) -> str | None:
    if not raw:
        return None
    match = re.search(r"([A-Z][a-z]+)\s+(\d{1,2}),\s*(\d{4})", raw)
    if not match:
        return None
    month = _MONTHS.get(match.group(1))
    if not month:
        return None
    try:
        parsed = date(int(match.group(3)), month, int(match.group(2)))
    except ValueError:
        return None
    return parsed.isoformat()


def parse_aa_articles(html: str) -> list[dict]:
    import html as html_lib

    entries = []
    seen: set[str] = set()
    for match in _ARTICLE_RE.finditer(html):
        url = match.group("url").split("?")[0]
        if url in seen:
            continue
        title = html_lib.unescape(match.group("title")).strip()
        if not title:
            continue
        seen.add(url)
        entries.append({
            "position": len(entries) + 1,
            "title": title,
            "url": url,
            "published_at": _parse_article_date(match.group("date")),
        })
    if not entries:
        raise ValueError("AA articles: no rows parsed")
    return entries


ARTICLE_CONTENT_LIMIT = 8000
ARTICLE_CONTENT_FETCH_LIMIT = 6


def parse_aa_article_content(html: str) -> str | None:
    """Return plain paragraphs only, never scripts, navigation or related cards.

    AA's verified article body is .prose containing its h1. Refuse unknown
    layouts rather than treating the whole page (menus/footer) as an article.
    """
    soup = BeautifulSoup(html, "html.parser")
    heading = soup.find("h1")
    if heading is None:
        return None
    body = next((parent for parent in heading.parents
                 if parent.name in {"article", "div", "section"}
                 and "prose" in (parent.get("class") or [])), None)
    if body is None:
        body = heading.find_parent("article")
    if body is None:
        main = heading.find_parent("main")
        # Verified custom benchmark articles place prose sections in this
        # content column, with the table of contents in an excluded aside.
        body = main.select_one(".container.pt-12 .grid.grid-cols-12 > .col-span-full") if main else None
        if body is None or not body.find("section", id=True):
            return None
    for unwanted in body.select("script,style,nav,footer,aside,form,button,iframe,noscript,[hidden],[aria-hidden='true']"):
        unwanted.decompose()
    paragraphs = []
    for element in body.find_all(["p", "h2", "h3", "h4", "h5", "h6", "li", "blockquote", "pre"]):
        # A list/block quote may contain p tags: use the enclosing semantic
        # block once, avoiding duplicate nested text while preserving order.
        if any(parent.name in {"li", "blockquote", "pre"} for parent in element.parents if parent is not body):
            continue
        text = re.sub(r"\s+", " ", element.get_text(" ", strip=True)).strip()
        if text:
            paragraphs.append(text)
    content = "\n\n".join(paragraphs).strip()
    if not content:
        return None
    if len(content) > ARTICLE_CONTENT_LIMIT:
        content = content[:ARTICLE_CONTENT_LIMIT - 1].rstrip() + "…"
    return content


async def fetch_aa_articles() -> list[dict]:
    async with create_http_client() as client:
        html = await fetch_html(client, AA_ARTICLES_URL)
        articles = parse_aa_articles(html)
        semaphore = asyncio.Semaphore(3)

        async def enrich(article):
            article["content"] = None
            if article["position"] > ARTICLE_CONTENT_FETCH_LIMIT:
                return
            async with semaphore:
                try:
                    article_html = await fetch_html(client, "https://artificialanalysis.ai" + article["url"])
                    article["content"] = parse_aa_article_content(article_html)
                except Exception:  # Independent article failures must not lose the news list.
                    article["content"] = None

        await asyncio.gather(*(enrich(article) for article in articles))
    return articles
