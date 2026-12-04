"""Official Aider/EvalPlus public data adapters; absent facts remain null.

Sources are public benchmark releases; source links retain attribution.
Aider: https://github.com/Aider-AI/aider/blob/main/LICENSE.txt
EvalPlus: https://github.com/evalplus/evalplus.github.io/blob/master/LICENSE
"""
import asyncio
import json
import math
import re
import unicodedata
from datetime import date, datetime, timedelta, timezone
from urllib.parse import urlsplit

import yaml
from bs4 import BeautifulSoup

from .model_identity import canonical_model_slug

AIDER_DATA_URL = "https://raw.githubusercontent.com/Aider-AI/aider/main/aider/website/_data/polyglot_leaderboard.yml"
EVALPLUS_DATA_URL = "https://raw.githubusercontent.com/evalplus/evalplus.github.io/master/results.json"
BFCL_CSV_URL = "https://gorilla.cs.berkeley.edu/data_overall.csv"
BFCL_PAGE_URL = "https://gorilla.cs.berkeley.edu/leaderboard.html"
TERMINAL_BENCH_URL = (
    "https://hub.harborframework.com/datasets/terminal-bench/terminal-bench/latest"
    "?tab=leaderboard&leaderboard=4-1-0"
)
TERMINAL_BENCH_SUBMISSIONS_API = (
    "https://api.github.com/repos/harbor-framework/terminal-bench/"
    "contents/leaderboard/submissions"
)
OPENROUTER_RANKINGS_URL = "https://openrouter.ai/rankings"
OPENROUTER_MODELS_URL = "https://openrouter.ai/api/v1/models"
BENCHLM_URL = "https://benchlm.ai/"
BENCHLEADER_URL = "https://www.benchleader.com/"
BENCHLM_CATEGORY_KEYS = {
    "agentic": "agentic",
    "coding": "coding",
    "reasoning": "reasoning",
    "multimodalGrounded": "multimodal",
    "knowledge": "knowledge",
    "multilingual": "multilingual",
    "instructionFollowing": "instruction",
    "math": "math",
}


def _bench_text(cell) -> str:
    return cell.get_text(" ", strip=True) if cell else ""


def _first_number(text: str) -> float | None:
    match = re.search(r"-?\d+(?:\.\d+)?", text.replace(",", ""))
    return float(match.group()) if match else None


def _percentage(value):
    if isinstance(value, bool) or not isinstance(value, (int, float)):
        return None
    value = float(value)
    return value if math.isfinite(value) and 0 <= value <= 100 else None


def _row(name, score, url):
    return {"name": name, "slug": re.sub(r"[^a-z0-9]+", "-", name.lower()).strip("-"),
            "vendor": None, "score": score, "rank": 0, "score_ci": None,
            "votes": None, "license": None, "context_window": None,
            "price_in": None, "price_out": None, "currency": "USD", "source_url": url}


def _public_http_url(value):
    if not isinstance(value, str) or any(char.isspace() for char in value):
        return None
    try:
        url = urlsplit(value.strip())
    except ValueError:
        return None
    if (url.scheme not in {"http", "https"} or not url.hostname
            or url.username is not None or url.password is not None):
        return None
    return url.geturl()


def parse_openrouter_catalog(payload) -> list[dict]:
    """Parse public model metadata from OpenRouter's structured catalog.

    The fetch time is deliberately not used as a release date. OpenRouter's
    creation timestamp is catalog creation, not a model launch, so all release
    dates remain null until separately evidenced.
    """
    if not isinstance(payload, dict) or not isinstance(payload.get("data"), list):
        raise ValueError("OpenRouter catalog: expected data list")
    parsed = []
    seen_upstream = set()
    seen_slugs = set()
    for item in payload["data"]:
        if not isinstance(item, dict):
            continue
        upstream = item.get("id")
        name = item.get("name")
        if not isinstance(upstream, str) or not upstream.strip():
            continue
        if not isinstance(name, str) or not name.strip():
            continue
        upstream = upstream.strip()
        name = name.strip()
        if upstream in seen_upstream:
            raise ValueError("OpenRouter catalog: duplicate upstream id")
        seen_upstream.add(upstream)
        slug = canonical_model_slug(name, upstream)
        if not slug:
            continue
        if slug in seen_slugs:
            # A canonical model can be exposed through multiple provider ids.
            # Keep one deterministic catalog row; persisted rows are audited
            # separately by their stored provenance.
            continue
        seen_slugs.add(slug)
        raw_context = item.get("context_length")
        context = (
            f"{raw_context:,}"
            if isinstance(raw_context, int)
            and not isinstance(raw_context, bool)
            and raw_context > 0
            else None
        )
        description = item.get("description")
        source_url = _public_http_url(f"https://openrouter.ai/{upstream}")
        parsed.append({
            "slug": slug,
            "display_name": name,
            "upstream_id": upstream,
            "vendor": upstream.split("/", 1)[0] if "/" in upstream else None,
            "params_b": None,
            "license": None,
            "context_window": context,
            "source_url": source_url,
            "release_date": None,
            "description": description.strip()
            if isinstance(description, str) and description.strip()
            else None,
        })
    if not parsed:
        raise ValueError("OpenRouter catalog: no valid models")
    return parsed


async def fetch_openrouter_catalog(client, fetch_json):
    payload = await fetch_json(client, OPENROUTER_MODELS_URL)
    return parse_openrouter_catalog(payload)


def _rank(rows):
    # Sequential positions preserve every tied row in the legacy store, which
    # deduplicates equal ranks. Equal percentages do not imply meaningful order.
    rows.sort(key=lambda row: (-row["score"], row["name"].casefold()))
    for rank, row in enumerate(rows, 1):
        row["rank"] = rank
    if not rows:
        raise ValueError("source contains no valid scored entries")
    return rows


def _competition_rank(rows):
    """Sort descending and assign equal scores the same official rank."""
    rows.sort(key=lambda row: (-row["score"], row["name"].casefold()))
    previous_score = None
    previous_rank = 0
    for position, row in enumerate(rows, 1):
        row["rank"] = previous_rank if row["score"] == previous_score else position
        previous_score = row["score"]
        previous_rank = row["rank"]
    if not rows:
        raise ValueError("source contains no valid scored entries")
    return rows


def _score_0_100(value):
    if isinstance(value, bool) or not isinstance(value, (int, float)):
        return None
    value = float(value)
    return value if math.isfinite(value) and 0 <= value <= 100 else None


def _bench_license(value):
    if not isinstance(value, str):
        return None
    normalized = value.strip().lower()
    if normalized in {"open", "open weight", "open weights"}:
        return "open"
    if normalized in {"closed", "proprietary"}:
        return "proprietary"
    return value.strip() or None


def _benchlm_source_date(value) -> str | None:
    if not isinstance(value, str) or not value.strip():
        return None
    text = value.strip()
    try:
        return date.fromisoformat(text[:10]).isoformat()
    except ValueError:
        pass
    try:
        return datetime.strptime(text, "%B %d, %Y").date().isoformat()
    except ValueError:
        return None


def parse_benchlm_models(payload) -> dict[str, dict]:
    """Return explicit metadata keyed by BenchLM's canonical model key.

    Release dates are accepted only as ISO calendar dates. The catalog is
    supplementary evidence: a missing date is never replaced by a fetch time.
    """
    if not isinstance(payload, dict):
        raise ValueError("BenchLM models: expected JSON object")
    if payload.get("license") != "CC BY-NC 4.0":
        raise ValueError("BenchLM models: unexpected or missing license")
    items = payload.get("items")
    if not isinstance(items, list) or not items:
        raise ValueError("BenchLM models: items are empty")
    models: dict[str, dict] = {}
    for item in items:
        if not isinstance(item, dict):
            continue
        name = item.get("model")
        source_key = item.get("canonicalModelKey") or item.get("slug")
        if not isinstance(name, str) or not name.strip():
            continue
        if not isinstance(source_key, str) or not source_key.strip():
            continue
        slug = canonical_model_slug(name, source_key)
        if not slug:
            continue
        release_date = item.get("releaseDate")
        if not isinstance(release_date, str) or not re.fullmatch(
            r"\d{4}-\d{2}-\d{2}", release_date
        ):
            release_date = None
        source_url = _public_http_url(item.get("url")) or BENCHLM_URL
        context_window = item.get("contextWindow")
        models[slug] = {
            "slug": source_key.strip(),
            "name": name.strip(),
            "vendor": item.get("creator")
            if isinstance(item.get("creator"), str)
            else None,
            "license": _bench_license(item.get("sourceType")),
            "context_window": context_window.strip()
            if isinstance(context_window, str) and context_window.strip()
            else None,
            "release_date": release_date,
            "release_date_source_url": source_url if release_date else None,
            "source_url": source_url,
        }
    if not models:
        raise ValueError("BenchLM models: no valid model metadata")
    return models


def _parse_benchlm_row(item: dict) -> dict | None:
    if item.get("rankingEligible") is not True:
        return None
    name = item.get("model")
    slug = item.get("canonicalModelKey") or item.get("slug")
    if not isinstance(name, str) or not name.strip():
        return None
    if not isinstance(slug, str) or not slug.strip():
        return None
    score_value = item.get("displayScore")
    if score_value is None:
        score_value = item.get("score")
    score = _score_0_100(score_value)
    rank_value = item.get("rank")
    if score is None or isinstance(rank_value, bool) or not isinstance(rank_value, int):
        return None
    if rank_value <= 0:
        return None
    release_date = item.get("releaseDate") or item.get("release_date")
    if not isinstance(release_date, str) or not re.fullmatch(r"\d{4}-\d{2}-\d{2}", release_date):
        release_date = None
    return {
        "slug": slug.strip(),
        "name": name.strip(),
        "vendor": item.get("creator") if isinstance(item.get("creator"), str) else None,
        "rank": rank_value,
        "score": score,
        "score_ci": None,
        "votes": None,
        "license": _bench_license(item.get("sourceType")),
        "context_window": item.get("contextWindow")
        if isinstance(item.get("contextWindow"), str)
        and item["contextWindow"].strip()
        else None,
        "price_in": None,
        "price_out": None,
        "currency": "USD",
        "release_date": release_date,
        "release_date_source_url": _public_http_url(item.get("url"))
        or BENCHLM_URL
        if release_date
        else None,
        "source_url": _public_http_url(item.get("url")) or BENCHLM_URL,
    }


def parse_benchlm(
    payload,
    models_payload=None,
) -> tuple[dict[str, list[dict]], str | None, str | None]:
    """Parse BenchLM's documented JSON leaderboard and category exports.

    The public payload is CC BY-NC 4.0 and names BenchLM as the attribution
    source. Only ranking-eligible rows with an explicit rank and score are
    retained. Category rows remain independent; no missing value becomes zero.
    """
    if not isinstance(payload, dict):
        raise ValueError("BenchLM: expected JSON object")
    if payload.get("license") != "CC BY-NC 4.0":
        raise ValueError("BenchLM: unexpected or missing license")
    if payload.get("rankingMode") != "bench-align-v5":
        raise ValueError("BenchLM: unexpected ranking mode")
    items = payload.get("items")
    categories = payload.get("categories")
    if not isinstance(items, list) or not items:
        raise ValueError("BenchLM: overall rows are empty")
    if not isinstance(categories, dict):
        raise ValueError("BenchLM: category rows are missing")
    boards = {
        "overall": [
            row for item in items
            if isinstance(item, dict)
            if (row := _parse_benchlm_row(item)) is not None
        ],
    }
    for source_key, app_key in BENCHLM_CATEGORY_KEYS.items():
        rows = categories.get(source_key)
        if not isinstance(rows, list):
            raise ValueError(f"BenchLM: category {source_key} is missing")
        boards[app_key] = [
            row for item in rows
            if isinstance(item, dict)
            if (row := _parse_benchlm_row(item)) is not None
        ]
        if not boards[app_key]:
            raise ValueError(f"BenchLM: category {source_key} has no eligible scores")
    if not boards["overall"]:
        raise ValueError("BenchLM: no eligible overall rows")
    if models_payload is not None:
        try:
            metadata = parse_benchlm_models(models_payload)
        except ValueError:
            # Metadata is supplemental; an optional catalog change must not
            # invalidate the separately validated official score payload.
            metadata = {}
        for rows in boards.values():
            for row in rows:
                model = metadata.get(
                    canonical_model_slug(str(row.get("name") or ""), str(row.get("slug") or ""))
                )
                if model is None:
                    continue
                if not row.get("release_date") and model.get("release_date"):
                    row["release_date"] = model["release_date"]
                    row["release_date_source_url"] = model["release_date_source_url"]
                if not row.get("vendor") and model.get("vendor"):
                    row["vendor"] = model["vendor"]
                if not row.get("license") and model.get("license"):
                    row["license"] = model["license"]
                if not row.get("context_window") and model.get("context_window"):
                    row["context_window"] = model["context_window"]
    return (
        boards,
        str(payload.get("rankingMode")),
        _benchlm_source_date(payload.get("sourceLastUpdated")),
    )


_BENCHLEADER_HEADER_ALIASES = {
    "rank": ("#", "Rank"),
    "model": ("Model",),
    "score": ("Index",),
    "context": ("Context",),
    "released": ("Released",),
    "last_measured": ("Last measured",),
}
_BENCHLEADER_CI_RE = re.compile(r"±\s*(\d+(?:\.\d+)?)")


def _benchleader_header_label(cell) -> str:
    # The visible sortable headers append arrows inside spans, while the
    # underlying column identity remains the label before the arrow.
    return re.sub(
        r"\s*[↕↑↓]\s*$",
        "",
        cell.get_text(" ", strip=True),
    ).strip()


def _benchleader_date(value: str) -> str | None:
    try:
        parsed = date.fromisoformat(value.strip())
    except ValueError:
        return None
    return parsed.isoformat()


def parse_benchleader(html: str) -> tuple[list[dict], str | None]:
    """Parse BenchLeader's public SSR leaderboard.

    The published index, context, release date and last-measured date are kept
    as separate facts. Its displayed price is a blended 3:1 price and therefore
    is not misrepresented as separate input/output token prices.
    """
    soup = BeautifulSoup(html, "html.parser")
    table = soup.find("table")
    if table is None:
        raise ValueError("BenchLeader: no table found")
    header_row = table.find("thead")
    header_row = header_row.find("tr") if header_row else None
    if header_row is None:
        raise ValueError("BenchLeader: missing table header")
    header = {
        _benchleader_header_label(cell): index
        for index, cell in enumerate(header_row.find_all(["th", "td"]))
    }
    columns = {
        key: next((header[name] for name in aliases if name in header), None)
        for key, aliases in _BENCHLEADER_HEADER_ALIASES.items()
    }
    missing = [
        key
        for key in ("rank", "model", "score", "released")
        if columns[key] is None
    ]
    if missing:
        raise ValueError(f"BenchLeader: missing required columns: {', '.join(missing)}")
    body = table.find("tbody")
    if body is None:
        raise ValueError("BenchLeader: missing table body")
    rows = []
    measured_dates = []
    for tr in body.find_all("tr"):
        cells = tr.find_all("td")
        if len(cells) <= max(columns[key] for key in columns if columns[key] is not None):
            raise ValueError("BenchLeader: malformed row")
        rank = _first_number(_bench_text(cells[columns["rank"]]))
        score = _first_number(_bench_text(cells[columns["score"]]))
        if rank is None or rank <= 0 or not rank.is_integer():
            raise ValueError("BenchLeader: invalid rank")
        if score is None:
            raise ValueError("BenchLeader: invalid index")
        model_cell = cells[columns["model"]]
        model_link = model_cell.find("a", href=re.compile(r"^/models/[^#?]+"))
        name_node = model_cell.find("span", class_=re.compile(r"font-medium"))
        if model_link is None or name_node is None:
            raise ValueError("BenchLeader: model link or name missing")
        name = name_node.get_text(" ", strip=True)
        effort_node = model_cell.find("a", class_=re.compile(r"(?:^|\s)effort(?:\s|$)"))
        effort = effort_node.get_text(" ", strip=True) if effort_node else ""
        if effort:
            name = f"{name} ({effort})"
        vendor_node = model_cell.find(
            "span",
            class_=re.compile(r"(?:^|\s)hidden(?:\s|$)"),
        )
        vendor = (
            vendor_node.get_text(" ", strip=True)
            if vendor_node is not None and vendor_node.get_text(" ", strip=True)
            else None
        )
        source_url = _public_http_url(BENCHLEADER_URL.rstrip("/") + model_link["href"])
        release_date = _benchleader_date(_bench_text(cells[columns["released"]]))
        if release_date is None:
            raise ValueError(f"BenchLeader: invalid release date for {name}")
        upstream_updated_at = None
        if columns["last_measured"] is not None:
            measured = _benchleader_date(
                _bench_text(cells[columns["last_measured"]])
            )
            if measured:
                measured_dates.append(measured)
                upstream_updated_at = measured
        ci_match = _BENCHLEADER_CI_RE.search(_bench_text(cells[columns["score"]]))
        rows.append({
            "name": name,
            "slug": model_link["href"].split("#", 1)[0].rsplit("/", 1)[-1],
            "vendor": vendor,
            "score": score,
            "rank": int(rank),
            "score_ci": float(ci_match.group(1)) if ci_match else None,
            "votes": None,
            "license": None,
            "context_window": _bench_text(cells[columns["context"]]) or None
            if columns["context"] is not None
            else None,
            "price_in": None,
            "price_out": None,
            "currency": "USD",
            "release_date": release_date,
            "release_date_source_url": source_url,
            "source_url": source_url,
        })
    if not rows:
        raise ValueError("BenchLeader: no rows parsed")
    return rows, max(measured_dates) if measured_dates else None


def parse_aider_polyglot(text):
    data = yaml.safe_load(text)
    if not isinstance(data, list):
        raise ValueError("Aider: expected YAML result list")
    rows = []
    seen = set()
    for item in data:
        if not isinstance(item, dict):
            continue
        name = item.get("model")
        score = _percentage(item.get("pass_rate_2"))
        edit_format = item.get("edit_format")
        # Keep named configurations, not a best-of-model aggregation; otherwise
        # editing methods would be silently collapsed by canonical model identity.
        if not isinstance(name, str) or not name.strip() or score is None:
            continue
        if not isinstance(edit_format, str) or not edit_format.strip():
            continue
        name = f"{name.strip()} [Aider {edit_format.strip()}]"
        if name in seen:
            raise ValueError("Aider: duplicate model/edit configuration")
        seen.add(name)
        rows.append(_row(name, score, "https://aider.chat/docs/leaderboards/"))
    return _rank(rows)


def parse_evalplus(data, category="humaneval+"):
    if category not in {"humaneval+", "mbpp+"}:
        raise ValueError("EvalPlus: unsupported category")
    if not isinstance(data, dict):
        raise ValueError("EvalPlus: expected model-result mapping")
    rows = []
    for name, item in data.items():
        if not isinstance(name, str) or not name.strip() or not isinstance(item, dict):
            continue
        scores = item.get("pass@1")
        if not isinstance(scores, dict):
            continue
        score = _percentage(scores.get(category))
        if score is None:
            continue
        link = item.get("link")
        url = link if isinstance(link, str) and link.startswith("https://") else "https://evalplus.github.io/leaderboard.html"
        rows.append(_row(name.strip(), score, url))
    return _rank(rows)


def _percent_text(value):
    if isinstance(value, bool) or not isinstance(value, str):
        return None
    match = re.fullmatch(r"\s*(\d+(?:\.\d+)?)\s*%\s*", value)
    if not match:
        return None
    value = float(match.group(1))
    return value if math.isfinite(value) and 0 <= value <= 100 else None


def parse_bfcl(rows):
    """Parse the official Berkeley Function Calling Leaderboard CSV.

    The final parenthetical suffix (FC, Prompt, FC thinking, ...) is part of a
    configuration and must stay part of the model identity.
    """
    if not isinstance(rows, list):
        raise ValueError("BFCL: expected CSV rows")
    parsed = []
    seen = set()
    for row in rows:
        if not isinstance(row, dict):
            continue
        name = row.get("Model")
        raw_score = row.get("Overall Acc")
        rank_text = row.get("Rank")
        org = row.get("Organization")
        license_ = row.get("License")
        url = row.get("Model Link")
        if not isinstance(name, str) or not name.strip():
            continue
        score = _percent_text(raw_score)
        if score is None:
            continue
        if not isinstance(rank_text, str) or not re.fullmatch(r"\d+", rank_text.strip()):
            raise ValueError("BFCL: invalid rank row")
        url = _public_http_url(url)
        if url is None:
            raise ValueError("BFCL: missing or invalid model link")
        name = name.strip()
        if name in seen:
            raise ValueError("BFCL: duplicate model/call configuration")
        seen.add(name)
        parsed.append({
            "name": f"{name} [BFCL]",
            "slug": re.sub(r"[^a-z0-9]+", "-", name.lower()).strip("-"),
            "vendor": org.strip() if isinstance(org, str) and org.strip() else None,
            "score": score, "rank": int(rank_text), "score_ci": None,
            "votes": None,
            "license": license_.strip() if isinstance(license_, str) and license_.strip() else None,
            "context_window": None, "price_in": None, "price_out": None,
            "currency": "USD", "source_url": url,
        })
    parsed.sort(key=lambda row: row["rank"])
    if not parsed:
        raise ValueError("BFCL: source contains no valid scored entries")
    return parsed


def _terminal_bench_display(metadata):
    return metadata["label"].strip() if isinstance(metadata.get("label"), str) else ""


def _terminal_bench_url(metadata):
    return _public_http_url(metadata.get("url"))


def parse_terminal_bench_submissions(submissions):
    """Parse official Terminal-Bench 4.1 submission records.

    The official repository keeps one JSON document per submitted configuration.
    Regrades use a later filename for the same model/agent/effort tuple, so only
    the latest submission for each tuple is retained before ranking.
    """
    if not isinstance(submissions, list) or not submissions:
        raise ValueError("Terminal-Bench: submission list is empty")
    latest = {}
    for submission in submissions:
        if not isinstance(submission, dict):
            raise ValueError("Terminal-Bench: malformed submission entry")
        filename = submission.get("name")
        payload = submission.get("payload")
        if (
            not isinstance(filename, str)
            or not re.fullmatch(r"\d{4}-\d{2}-\d{2}-4-1-0-[^/]+\.json", filename)
            or not isinstance(payload, dict)
        ):
            raise ValueError("Terminal-Bench: malformed submission metadata")
        if payload.get("leaderboard") != "4-1-0":
            raise ValueError("Terminal-Bench: unexpected leaderboard version")
        metadata = payload.get("metadata")
        metrics = payload.get("metrics")
        if not isinstance(metadata, dict) or not isinstance(metrics, dict):
            raise ValueError("Terminal-Bench: missing metadata or metrics")
        agent_display = metadata.get("agent_display")
        model_display = metadata.get("model_display")
        agent = _terminal_bench_display(agent_display) if isinstance(agent_display, dict) else ""
        model = _terminal_bench_display(model_display) if isinstance(model_display, dict) else ""
        model_url = _terminal_bench_url(model_display) if isinstance(model_display, dict) else None
        if model_url is None:
            raise ValueError("Terminal-Bench: invalid model URL")
        effort = metadata.get("reasoning_effort")
        if not agent or not model or not isinstance(effort, str) or not effort.strip():
            raise ValueError("Terminal-Bench: incomplete Agent/model configuration")
        score = _percentage(metrics.get("accuracy"))
        ci = _percentage(metrics.get("accuracy_ci95_half_width"))
        if score is None or ci is None:
            raise ValueError("Terminal-Bench: invalid accuracy or confidence interval")
        config = (model.casefold(), agent.casefold(), effort.strip().casefold())
        candidate = {
            "filename": filename,
            "model": model,
            "agent": agent,
            "effort": effort.strip(),
            "score": score,
            "score_ci": ci,
            "model_display": model_display,
            "model_org": metadata.get("model_org"),
            "date": metadata.get("date"),
        }
        previous = latest.get(config)
        if previous is None or filename > previous["filename"]:
            latest[config] = candidate

    parsed = []
    seen_slugs = set()
    for item in latest.values():
        model_url = _terminal_bench_url(item["model_display"]) or TERMINAL_BENCH_URL
        vendor = (
            _terminal_bench_display(item["model_org"])
            if isinstance(item["model_org"], dict)
            else ""
        )
        slug = re.sub(
            r"[^a-z0-9]+",
            "-",
            f"{item['model']}-{item['agent']}-{item['effort']}".lower(),
        ).strip("-")
        if not slug or slug in seen_slugs:
            raise ValueError("Terminal-Bench: unresolved duplicate model slug")
        seen_slugs.add(slug)
        parsed.append({
            "name": f"{item['model']} · {item['agent']} · 推理 {item['effort']}",
            "slug": slug,
            "vendor": vendor or None,
            "score": item["score"],
            "rank": 0,
            "score_ci": item["score_ci"],
            "votes": None,
            "license": None,
            "context_window": None,
            "price_in": None,
            "price_out": None,
            "currency": "USD",
            "source_url": model_url,
        })
    return _competition_rank(parsed)


async def fetch_terminal_bench_submissions(client, fetch_json):
    """Fetch the official 4.1 JSON submissions advertised by GitHub Contents API."""
    entries = []
    for page in range(1, 21):
        page_entries = await fetch_json(
            client,
            f"{TERMINAL_BENCH_SUBMISSIONS_API}?ref=main&per_page=100&page={page}",
        )
        if not isinstance(page_entries, list) or not page_entries:
            break
        entries.extend(page_entries)
        if len(page_entries) < 100:
            break
    selected = [
        entry for entry in entries
        if isinstance(entry, dict)
        and isinstance(entry.get("name"), str)
        and re.fullmatch(r"\d{4}-\d{2}-\d{2}-4-1-0-[^/]+\.json", entry["name"])
    ]
    if not selected:
        raise ValueError("Terminal-Bench: no 4.1 submissions found")

    semaphore = asyncio.Semaphore(6)

    async def load(entry):
        async with semaphore:
            url = _public_http_url(entry.get("download_url"))
            if url is None or not url.startswith(
                "https://raw.githubusercontent.com/harbor-framework/terminal-bench/"
            ):
                raise ValueError("Terminal-Bench: invalid submission download URL")
            return {"name": entry["name"], "payload": await fetch_json(client, url)}

    submissions = await asyncio.gather(*(load(entry) for entry in selected))
    return parse_terminal_bench_submissions(submissions)


_OPENROUTER_CAPTION = "Model rankings by tokens processed"
_OPENROUTER_HEADER = ["Rank", "Model", "Author", "tokens processed", "Change"]
_OPENROUTER_TOKEN_RE = re.compile(
    r"^\s*(\d+(?:\.\d+)?)\s*([TBM])\s+tokens?\s*$",
    re.IGNORECASE,
)


def _openrouter_name_key(value: str) -> str:
    normalized = unicodedata.normalize("NFKC", value).replace("*", " ")
    return " ".join(normalized.split()).casefold()


def _openrouter_tokens_t(value: str) -> float | None:
    match = _OPENROUTER_TOKEN_RE.fullmatch(value)
    if match is None:
        return None
    amount = float(match.group(1))
    multiplier = {"T": 1.0, "B": 0.001, "M": 0.000001}[match.group(2).upper()]
    tokens_t = amount * multiplier
    if not math.isfinite(tokens_t) or tokens_t <= 0:
        return None
    return tokens_t


def _openrouter_json_ld(soup):
    documents = []
    for tag in soup.find_all("script", type="application/ld+json"):
        try:
            documents.append(json.loads(tag.string or ""))
        except (json.JSONDecodeError, TypeError) as exc:
            raise ValueError("OpenRouter: malformed JSON-LD") from exc
    return documents


def _openrouter_page_date(documents):
    collections = [
        item for item in documents
        if isinstance(item, dict)
        and item.get("@type") == "CollectionPage"
        and item.get("url") == OPENROUTER_RANKINGS_URL
    ]
    if len(collections) != 1:
        raise ValueError("OpenRouter: expected one rankings CollectionPage")
    modified = collections[0].get("dateModified")
    if not isinstance(modified, str) or not re.fullmatch(
        r"\d{4}-\d{2}-\d{2}(?:T00:00:00(?:\.000Z|\+00:00))?", modified
    ):
        raise ValueError("OpenRouter: invalid page modification date")
    local_day = modified[:10]
    try:
        if date.fromisoformat(local_day).isoformat() != local_day:
            raise ValueError
    except ValueError as exc:
        raise ValueError("OpenRouter: invalid page modification date") from exc
    return local_day


def _openrouter_items(documents):
    item_lists = [
        item for item in documents
        if isinstance(item, dict) and item.get("@type") == "ItemList"
    ]
    if len(item_lists) != 1:
        raise ValueError("OpenRouter: expected one rankings ItemList")
    item_list = item_lists[0]
    if item_list.get("name") != "Top LLMs by weekly token usage on OpenRouter":
        raise ValueError("OpenRouter: unexpected ranking definition")
    if item_list.get("numberOfItems") != 10:
        raise ValueError("OpenRouter: expected ten ranked items")
    if item_list.get("itemListOrder") != "https://schema.org/ItemListOrderDescending":
        raise ValueError("OpenRouter: expected descending ranking order")
    elements = item_list.get("itemListElement")
    if not isinstance(elements, list) or len(elements) != 10:
        raise ValueError("OpenRouter: malformed ranking items")
    parsed = []
    for expected_position, item in enumerate(elements, 1):
        if not isinstance(item, dict) or item.get("@type") != "ListItem":
            raise ValueError("OpenRouter: malformed ranking item")
        if item.get("position") != expected_position:
            raise ValueError("OpenRouter: non-contiguous ranking positions")
        name = item.get("name")
        url = _public_http_url(item.get("item"))
        if not isinstance(name, str) or not name.strip() or url is None:
            raise ValueError("OpenRouter: incomplete ranking item")
        if urlsplit(url).hostname != "openrouter.ai":
            raise ValueError("OpenRouter: unexpected ranking item host")
        parsed.append({"position": expected_position, "name": name.strip(), "url": url})
    if len({item["name"] for item in parsed}) != 10 or len({item["url"] for item in parsed}) != 10:
        raise ValueError("OpenRouter: duplicate ranking item")
    return parsed


def _openrouter_table(soup):
    candidates = [
        table for table in soup.find_all("table")
        if table.find("caption") is not None
        and table.find("caption").get_text(" ", strip=True) == _OPENROUTER_CAPTION
    ]
    if len(candidates) != 1:
        raise ValueError("OpenRouter: expected one weekly token table")
    table = candidates[0]
    header_rows = table.select("thead tr")
    if len(header_rows) != 1:
        raise ValueError("OpenRouter: malformed table header")
    header = [cell.get_text(" ", strip=True) for cell in header_rows[0].find_all(["th", "td"])]
    if header != _OPENROUTER_HEADER:
        raise ValueError("OpenRouter: unexpected weekly token columns")
    body_rows = table.select("tbody tr")
    if len(body_rows) != 10:
        raise ValueError("OpenRouter: expected ten weekly token rows")
    parsed = []
    for expected_position, row in enumerate(body_rows, 1):
        cells = row.find_all(["th", "td"])
        if len(cells) != 5:
            raise ValueError("OpenRouter: malformed weekly token row")
        values = [cell.get_text(" ", strip=True) for cell in cells]
        if values[0] != str(expected_position):
            raise ValueError("OpenRouter: unexpected table position")
        tokens_t = _openrouter_tokens_t(values[3])
        if tokens_t is None:
            raise ValueError("OpenRouter: invalid weekly token amount")
        parsed.append({
            "position": expected_position,
            "name": values[1],
            "author": values[2],
            "tokens_t": tokens_t,
            "change": values[4],
        })
    previous = None
    for item in parsed:
        if previous is not None and item["tokens_t"] > previous:
            raise ValueError("OpenRouter: weekly token amounts are not descending")
        previous = item["tokens_t"]
    return parsed


def parse_openrouter_rankings(
    html: str,
    *,
    today: date | None = None,
    max_age_days: int = 7,
) -> tuple[list[dict], str]:
    """Parse OpenRouter's current weekly token-usage ranking.

    The visible table and JSON-LD ItemList must agree. The page modification
    date must be no more than one week old and is exposed separately as
    upstream metadata. It is not an evaluation date and is never inferred from
    fetch time.
    """
    soup = BeautifulSoup(html, "html.parser")
    documents = _openrouter_json_ld(soup)
    upstream_date = _openrouter_page_date(documents)
    items = _openrouter_items(documents)
    table_rows = _openrouter_table(soup)
    rows_by_name = {_openrouter_name_key(row["name"]): row for row in table_rows}
    item_keys = {_openrouter_name_key(item["name"]) for item in items}
    if len(rows_by_name) != 10 or set(rows_by_name) != item_keys:
        raise ValueError("OpenRouter: JSON-LD and table rows differ")
    for item, row in zip(items, [rows_by_name[_openrouter_name_key(item["name"])] for item in items]):
        if item["position"] != row["position"]:
            raise ValueError("OpenRouter: JSON-LD and table rows differ")

    observed = today or datetime.now(timezone.utc).date()
    page_day = date.fromisoformat(upstream_date)
    if page_day > observed:
        raise ValueError("OpenRouter: page date is in the future")
    age_days = (observed - page_day).days
    if age_days > max_age_days:
        raise ValueError("OpenRouter: weekly usage ranking is stale")

    rows = []
    for item, table_row in zip(items, table_rows):
        rows.append({
            "name": item["name"],
            "slug": item["url"].rstrip("/").rsplit("/", 1)[-1],
            "vendor": table_row["author"],
            "score": table_row["tokens_t"],
            "rank": item["position"],
            "score_ci": None,
            "votes": None,
            "license": None,
            "context_window": None,
            "price_in": None,
            "price_out": None,
            "currency": "USD",
            "source_url": item["url"],
            "weekly_change": table_row["change"],
        })
    return rows, upstream_date
