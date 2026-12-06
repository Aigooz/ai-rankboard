"""Export a portable leaderboard snapshot for the Android app.

The snapshot is intentionally static: it can be bundled as the initial state and
later hosted on any static file service for background updates.
"""

import argparse
import hashlib
import json
import os
import tempfile
from collections import defaultdict
from datetime import datetime, timedelta, timezone
from pathlib import Path

from .boards import BOARD_BY_SLUG, LIVEBENCH, source_id_for_board
from .db import get_conn, init_db
from .model_identity import audit_model_identity, inherit_release_dates
from .store import HISTORY_LIMIT, HISTORY_ENTRY_LIMIT, clean_model_name
from .trust import health_info, metric_info
from .benchmark_references import HLE_REFERENCE
from .url_safety import public_http_url

SCHEMA_VERSION = 3
MANIFEST_SCHEMA_VERSION = 1
# 受众以国内为主，时间戳直接使用东八区，便于 App 端直接展示日期。
CST = timezone(timedelta(hours=8))
SOURCE = {
    "id": "modelsage",
    "name": "ModelSage",
    "url": "https://modelsage.cn",
}
SOURCES = [
    {"id": "hle", "name": "CAIS / Scale AI", "url": "https://lastexam.ai/"},
    SOURCE,
    {
        "id": "artificial-analysis",
        "name": "Artificial Analysis",
        "url": "https://artificialanalysis.ai/",
        "retrievalVia": "ModelSage",
    },
    {
        "id": "arena",
        "name": "Arena",
        "url": "https://arena.ai/",
        "retrievalVia": "ModelSage",
    },
    {"id": "livebench", "name": "LiveBench", "url": "https://livebench.ai/"},
    {
        "id": "benchlm",
        "name": "BenchLM",
        "url": "https://benchlm.ai/",
        "license": "CC BY-NC 4.0",
        "licenseUrl": "https://creativecommons.org/licenses/by-nc/4.0/",
        "termsUrl": "https://benchlm.ai/terms",
        "attribution": "Data from BenchLM.ai",
        "commercialUse": "Not permitted without a license from BenchLM",
    },
    {
        "id": "benchleader",
        "name": "BenchLeader",
        "url": "https://www.benchleader.com/",
        "attribution": "Data from BenchLeader",
    },
    {"id": "swebench", "name": "SWE-bench", "url": "https://www.swebench.com"},
    {"id": "aider", "name": "Aider", "url": "https://aider.chat/docs/leaderboards/",
     "license": "Apache-2.0", "licenseUrl": "https://github.com/Aider-AI/aider/blob/main/LICENSE.txt"},
    {"id": "evalplus", "name": "EvalPlus", "url": "https://evalplus.github.io/leaderboard.html",
     "license": "Apache-2.0", "licenseUrl": "https://github.com/evalplus/evalplus.github.io/blob/master/LICENSE"},
    {"id": "bfcl", "name": "UC Berkeley BFCL", "url": "https://gorilla.cs.berkeley.edu/leaderboard.html",
     "license": "Apache-2.0", "licenseUrl": "https://github.com/ShishirPatil/gorilla/blob/main/LICENSE"},
    {"id": "terminal_bench", "name": "Terminal-Bench",
     "url": "https://hub.harborframework.com/datasets/terminal-bench/terminal-bench/latest"
            "?tab=leaderboard&leaderboard=4-1-0",
     "license": "Apache-2.0", "licenseUrl": "https://github.com/laude-institute/terminal-bench/blob/main/LICENSE"},
    {"id": "openrouter", "name": "OpenRouter", "url": "https://openrouter.ai/rankings"},
]


def _model_snapshot_item(row) -> dict:
    keys = set(row.keys())
    first_seen_at = row["first_seen_at"]
    catalog_source = row["catalog_source"] if "catalog_source" in keys else None
    catalog_status = row["catalog_status"] if "catalog_status" in keys else None
    has_scores = bool(row["has_scores"] if "has_scores" in keys else False)
    return {
        "slug": row["slug"],
        "display_name": clean_model_name(row["display_name"]),
        "vendor": row["vendor"],
        "params_b": row["params_b"],
        "license": row["license"],
        "context_window": row["context_window"],
        "source_url": public_http_url(row["source_url"]),
        "source_id": row["source_id"] if "source_id" in keys else None,
        "upstream_id": row["upstream_id"] if "upstream_id" in keys else None,
        "release_date": row["release_date"],
        "release_date_source_url": public_http_url(
            row["release_date_source_url"]
        ),
        "first_seen_at": first_seen_at,
        "firstSeenAt": first_seen_at,
        "catalog_source": catalog_source,
        "catalogSource": catalog_source,
        "catalog_status": catalog_status,
        "catalogStatus": catalog_status,
        "has_scores": has_scores,
        "hasScores": has_scores,
        "updated_at": row["updated_at"],
        "updatedAt": row["updated_at"],
    }


def identity_audit(
    snapshot: dict | None = None,
    *,
    records: list[dict] | None = None,
) -> dict:
    """Audit complete model rows; a snapshot is a projection, not the source.

    The published ``models`` map is keyed by slug, so auditing it alone would
    collapse duplicate rows and hide the exact conflicts this gate must block.
    """
    complete = audit_records() if records is None else records
    return audit_model_identity(complete)


def audit_records() -> list[dict]:
    """Load every model row, preserving duplicates the slug map would collapse."""
    with get_conn() as conn:
        conn.execute("BEGIN")
        return [dict(row) for row in conn.execute("SELECT * FROM models").fetchall()]


def build_snapshot() -> dict:
    # Direct CLI exports and tests can use a database created by an older
    # schema. Run the idempotent migrations before querying new columns.
    init_db()
    current_slugs = list(BOARD_BY_SLUG)
    placeholders = ",".join("?" for _ in current_slugs)
    with get_conn() as conn:
        # Keep all multi-table reads on one SQLite snapshot. Without an
        # explicit read transaction, a concurrent writer can make boards,
        # models, scores, and history come from different versions.
        conn.execute("BEGIN")
        rows = conn.execute(
            f"""
            SELECT slug, name, dimension, score_type, url, last_success_at,
                   last_attempt_at, last_status, last_error, evaluation_version,
                   upstream_updated_at, score_metadata,
                   (SELECT COUNT(*) FROM scores s WHERE s.board_slug = b.slug) AS model_count
            FROM boards b
            WHERE b.slug IN ({placeholders})
            ORDER BY b.slug
            """,
            current_slugs,
        ).fetchall()
        boards = [
            {
                **dict(row),
                "source_id": source_id_for_board(BOARD_BY_SLUG[row["slug"]]),
                **{
                    key: BOARD_BY_SLUG[row["slug"]][key]
                    for key in ("kind", "category", "release", "historical", "retrieval_via")
                    if row["slug"] in BOARD_BY_SLUG and key in BOARD_BY_SLUG[row["slug"]]
                },
            }
            for row in rows
        ]
        history = {board["slug"]: [] for board in boards}
        now = datetime.now(timezone.utc)
        for board in boards:
            observations = conn.execute(
                """SELECT * FROM board_history WHERE board_slug=?
                   ORDER BY fetched_at DESC LIMIT ?""", (board["slug"], HISTORY_LIMIT)
            ).fetchall()
            history[board["slug"]] = [
                {"fetchedAt": row["fetched_at"], "modelCount": row["model_count"],
                 "evaluationVersion": row["evaluation_version"],
                 "upstreamUpdatedAt": row["upstream_updated_at"],
                 "truncated": row["model_count"] > HISTORY_ENTRY_LIMIT,
                 "entries": [
                     {
                         **entry,
                         "display_name": clean_model_name(entry.get("display_name")),
                     }
                     for entry in json.loads(row["entries_json"])[:HISTORY_ENTRY_LIMIT]
                 ]}
                for row in reversed(observations)
            ]
            board["health"] = health_info(board, history[board["slug"]], now)
            board["metric"] = metric_info(board)
            source = next(
                (item for item in SOURCES if item["id"] == board["source_id"]),
                {"id": board["source_id"], "name": board["source_id"]},
            )
            board["source"] = {
                **source,
                "url": board["url"],
                "retrievalVia": board.get("retrieval_via"),
            }
            version = board.pop("evaluation_version")
            upstream_updated_at = board.pop("upstream_updated_at")
            if "release" in board or board.get("kind") == "livebench_v2":
                board["release"] = version
            board["evaluation"] = {"version": version,
                                   "versionSource": ("upstream" if board.get("kind") == "livebench_v2" else "registry") if version else None,
                                   "upstreamUpdatedAt": upstream_updated_at}
            # Old flat fields remain available; never expose raw legacy errors.
            board["last_error"] = board["health"]["error"]

        model_rows = conn.execute(
            f"""
            SELECT m.*, EXISTS(
                SELECT 1 FROM scores s
                JOIN boards b ON b.slug=s.board_slug
                WHERE s.model_slug=m.slug AND b.slug IN ({placeholders})
            ) AS has_scores
            FROM models m
            WHERE COALESCE(m.catalog_status, '') <> 'removed'
               OR EXISTS (
                    SELECT 1 FROM scores s
                    JOIN boards b ON b.slug=s.board_slug
                    WHERE s.model_slug=m.slug AND b.slug IN ({placeholders})
               )
            ORDER BY m.slug
            """,
            current_slugs + current_slugs,
        ).fetchall()
        models = {
            row["slug"]: _model_snapshot_item(row)
            for row in model_rows
        }
        for slug, evidence in inherit_release_dates(models).items():
            models[slug]["release_date"] = evidence["release_date"]
            models[slug]["release_date_source_url"] = evidence["source_url"]

        entries = defaultdict(list)
        metadata_by_board = {
            board["slug"]: json.loads(board.pop("score_metadata") or "{}")
            for board in boards
        }
        query = f"""
            SELECT s.*, m.display_name, m.slug, m.vendor, m.params_b,
                   m.license, m.context_window, m.release_date,
                   m.first_seen_at
            FROM scores s
            JOIN models m ON m.slug = s.model_slug
            WHERE s.board_slug IN ({placeholders})
            ORDER BY s.board_slug, s.rank
        """
        for row in conn.execute(query, current_slugs):
            item = dict(row)
            if item["board_slug"] not in history:
                continue
            entry = {
                    "slug": item["slug"],
                    "display_name": clean_model_name(item["display_name"]),
                    "vendor": item["vendor"],
                    "params_b": item["params_b"],
                    "license": item["license"],
                    "context_window": item["context_window"],
                    "release_date": (
                        item["release_date"]
                        or models.get(item["slug"], {}).get("release_date")
                    ),
                    "first_seen_at": item["first_seen_at"],
                    "firstSeenAt": item["first_seen_at"],
                    "rank": item["rank"],
                    "score": item["score"],
                    "score_ci": item["score_ci"],
                    "votes": item["votes"],
                    "price_in": item["price_in"],
                    "price_out": item["price_out"],
                    "currency": item["currency"],
                    "fetched_at": item["fetched_at"],
                }
            weekly_change = metadata_by_board.get(
                item["board_slug"], {}
            ).get("weekly_changes", {}).get(item["slug"])
            if weekly_change is not None:
                entry["weekly_change"] = weekly_change
            entries[item["board_slug"]].append(entry)
        for board in boards:
            entries.setdefault(board["slug"], [])
        for slug in current_slugs:
            entries.setdefault(slug, [])

        usage_rows = conn.execute("SELECT * FROM usage_ranking ORDER BY position").fetchall()
        usage = None
        if usage_rows:
            first = usage_rows[0]
            usage = {
                "week_label": first["week_label"],
                "total_tokens": first["total_tokens"],
                "platform_wow": first["platform_wow"],
                "generated_at": first["fetched_at"],
                "entries": [
                    {
                        "position": row["position"],
                        "name": row["name"],
                        "model_url": row["model_url"],
                        "tokens": row["tokens"],
                        "share": row["share"],
                        "wow": row["wow"],
                    }
                    for row in usage_rows
                ],
            }

        news_rows = conn.execute("SELECT * FROM news_articles ORDER BY position").fetchall()
        news = None
        if news_rows:
            news = {
                "generated_at": news_rows[0]["fetched_at"],
                "articles": [
                    {
                        "title": row["title"],
                        "url": row["url"],
                        "published_at": row["published_at"],
                        "content": row["content"],
                    }
                    for row in news_rows
                ],
            }

    snapshot = {
        "schemaVersion": SCHEMA_VERSION,
        "generatedAt": datetime.now(CST).isoformat(timespec="seconds"),
        "source": SOURCE,
        "sources": SOURCES,
        "boards": boards,
        "entriesByBoard": dict(entries),
        "historyByBoard": history,
        "models": models,
        "benchmarkReferences": {"hle": HLE_REFERENCE},
        "benchmarkMeta": {
            "livebench": {
                "release": next((
                    board["release"]
                    for board in boards
                    if board.get("kind") == "livebench_v2"
                ), None),
                "categories": [
                    {
                        "slug": board["slug"],
                        "name": board["name"],
                        "category": board.get("category"),
                    }
                    for board in boards
                    if board.get("kind") == "livebench_v2"
                ],
            },
        },
        "dataStatus": build_data_status(boards),
    }
    if usage:
        snapshot["usageRanking"] = usage
    if news:
        snapshot["news"] = news
    snapshot["boards"] = [
        board for board in boards if board["slug"] in BOARD_BY_SLUG
    ]
    return snapshot


def build_data_status(boards: list[dict]) -> dict:
    sources: dict[str, dict] = {}
    for board in boards:
        source_id = board.get("source_id") or "modelsage"
        source = sources.setdefault(source_id, {
            "sourceId": source_id,
            "boards": 0,
            "failedBoards": 0,
            "staleBoards": 0,
            "boardsWithoutData": 0,
            "lastSuccessAt": None,
            "oldestSuccessAt": None,
        })
        source["boards"] += 1
        health = board.get("health") or {}
        if health.get("latestAttemptStatus") == "error":
            source["failedBoards"] += 1
        if health.get("stale") is True:
            source["staleBoards"] += 1
        if not health.get("lastSuccessAt") or board.get("model_count", 0) <= 0:
            source["boardsWithoutData"] += 1
        success = health.get("lastSuccessAt")
        if success and (
            source["lastSuccessAt"] is None or success > source["lastSuccessAt"]
        ):
            source["lastSuccessAt"] = success
        if success and (
            source["oldestSuccessAt"] is None or success < source["oldestSuccessAt"]
        ):
            source["oldestSuccessAt"] = success
    return {
        "status": "degraded" if any(
            source["failedBoards"] or source["staleBoards"] or source["boardsWithoutData"]
            for source in sources.values()
        ) else "ok",
        "staleAfterHours": 48,
        "sources": [sources[key] for key in sorted(sources)],
    }


def business_fingerprint(snapshot: dict) -> str:
    """Hash publishable business data, excluding capture and display-only times."""
    source = {
        key: value for key, value in snapshot.items()
        if key not in {
            "generatedAt",
            "revision",
            "publishedAt",
            "businessFingerprint",
            "identityAudit",
            "dataStatus",
        }
    }
    boards = []
    for board in source.get("boards", []):
        item = dict(board)
        item.pop("health", None)
        item.pop("last_attempt_at", None)
        item.pop("last_success_at", None)
        item.pop("last_status", None)
        item.pop("last_error", None)
        boards.append(item)
    source["boards"] = boards
    models = {}
    for slug, model in source.get("models", {}).items():
        item = dict(model)
        item.pop("updated_at", None)
        item.pop("updatedAt", None)
        models[slug] = item
    source["models"] = models
    entries = {}
    for slug, rows in source.get("entriesByBoard", {}).items():
        entries[slug] = [
            {
                key: value for key, value in row.items()
                if key not in {"fetched_at", "fetchedAt"}
            }
            for row in rows
        ]
    source["entriesByBoard"] = entries
    history = {}
    for slug, observations in source.get("historyByBoard", {}).items():
        history[slug] = [
            {
                key: value for key, value in observation.items()
                if key not in {"fetchedAt", "upstreamUpdatedAt", "entries"}
            }
            for observation in observations
        ]
    source["historyByBoard"] = history
    canonical = json.dumps(
        source,
        ensure_ascii=False,
        sort_keys=True,
        separators=(",", ":"),
        allow_nan=False,
    ).encode("utf-8")
    return hashlib.sha256(canonical).hexdigest()


def build_status(snapshot: dict) -> dict:
    audit = snapshot.get("identityAudit") or identity_audit(snapshot)
    data_status = snapshot.get("dataStatus") or {}
    return {
        "schemaVersion": MANIFEST_SCHEMA_VERSION,
        "generatedAt": snapshot.get("generatedAt"),
        "publishedAt": snapshot.get("publishedAt") or snapshot.get("generatedAt"),
        "dataStatus": data_status.get("status", "degraded"),
        "revision": snapshot.get("revision"),
        "businessFingerprint": snapshot.get("businessFingerprint"),
        "dataStatusDetail": data_status,
        "identityAudit": audit,
    }


def _snapshot_bytes(snapshot: dict) -> bytes:
    return json.dumps(
        snapshot,
        ensure_ascii=False,
        separators=(",", ":"),
        allow_nan=False,
    ).encode("utf-8")


def _read_existing_snapshot(path: Path) -> dict | None:
    try:
        value = json.loads(path.read_text(encoding="utf-8"))
    except (OSError, UnicodeDecodeError, json.JSONDecodeError):
        return None
    return value if isinstance(value, dict) and value.get("schemaVersion") == 3 else None


def _published_context(snapshot: dict | None) -> dict:
    if not snapshot:
        return {}
    boards = {}
    for board in snapshot.get("boards", []):
        slug = board.get("slug")
        if not slug:
            continue
        boards[slug] = {
            key: board.get(key)
            for key in (
                "health",
                "last_attempt_at",
                "last_success_at",
                "last_status",
                "last_error",
            )
        }
    return {
        "boards": boards,
        "dataStatus": snapshot.get("dataStatus"),
    }


def _same_core_snapshot(previous: dict | None, current: dict) -> bool:
    if not previous:
        return False
    return business_fingerprint(previous) == business_fingerprint(current)


def _atomic_write(path: Path, data: bytes) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    descriptor, temporary = tempfile.mkstemp(
        dir=path.parent,
        prefix=f".{path.name}.",
        suffix=".tmp",
    )
    try:
        with os.fdopen(descriptor, "wb") as handle:
            handle.write(data)
            handle.flush()
            os.fsync(handle.fileno())
        os.replace(temporary, path)
    finally:
        try:
            os.unlink(temporary)
        except FileNotFoundError:
            pass


def _checksum_bytes(path: Path, digest: str) -> bytes:
    return (digest + "  " + path.name + "\n").encode("ascii")


def write_artifacts(
    path: Path,
    *,
    force: bool = False,
    snapshot: dict | None = None,
    audit: dict | None = None,
) -> dict:
    """Write the data snapshot, integrity files, manifest, and status.

    If business data and published health context are unchanged, the existing
    main JSON bytes and generatedAt are reused so clients can skip a needless
    download. Health or data-status changes always produce a new data artifact.
    """
    path = Path(path)
    path.parent.mkdir(parents=True, exist_ok=True)
    data_path = path.with_name("leaderboards.json")
    previous = _read_existing_snapshot(path) or _read_existing_snapshot(data_path)
    snapshot = snapshot if snapshot is not None else build_snapshot()
    fingerprint = business_fingerprint(snapshot)
    audit = audit or identity_audit(snapshot)
    previous_audit = previous.get("identityAudit") if previous else None
    audit_changed = bool(previous) and previous_audit != audit
    same_core = not force and _same_core_snapshot(previous, snapshot)
    if same_core and audit_changed:
        same_core = False
    if same_core:
        if previous.get("businessFingerprint") is not None:
            fingerprint = previous["businessFingerprint"]
        snapshot["generatedAt"] = previous.get("generatedAt", snapshot["generatedAt"])
        snapshot["revision"] = previous.get("revision", 1)
        snapshot["businessFingerprint"] = fingerprint
        snapshot["identityAudit"] = previous_audit or audit
        if _published_context(previous) != _published_context(snapshot):
            # Business bytes stay stable, but health/dataStatus are part of the
            # portable snapshot and must not remain frozen at the last core
            # revision.
            snapshot["publishedAt"] = datetime.now(CST).isoformat(timespec="seconds")
            data = _snapshot_bytes(snapshot)
        else:
            snapshot["publishedAt"] = previous.get("publishedAt", snapshot["generatedAt"])
            data = _snapshot_bytes(previous)
    else:
        snapshot["businessFingerprint"] = fingerprint
        snapshot["identityAudit"] = audit
        previous_revision = previous.get("revision") if previous else None
        revision = (
            previous_revision + 1 if isinstance(previous_revision, int) else 1
        )
        snapshot["revision"] = revision
        snapshot["publishedAt"] = datetime.now(CST).isoformat(timespec="seconds")
        data = _snapshot_bytes(snapshot)
    revision = snapshot["revision"]
    published_at = snapshot["publishedAt"]
    digest = hashlib.sha256(data).hexdigest()
    generated_at = snapshot["generatedAt"]
    _atomic_write(data_path, data)
    _atomic_write(
        data_path.with_suffix(data_path.suffix + ".sha256"),
        _checksum_bytes(data_path, digest),
    )
    snapshot["identityAudit"] = audit
    status_value = build_status(snapshot)
    status_bytes = _snapshot_bytes(status_value)
    status_digest = hashlib.sha256(status_bytes).hexdigest()
    status_path = path.with_name("leaderboards.status.json")
    _atomic_write(status_path, status_bytes)
    _atomic_write(
        status_path.with_suffix(status_path.suffix + ".sha256"),
        _checksum_bytes(status_path, status_digest),
    )
    manifest = {
        "schemaVersion": MANIFEST_SCHEMA_VERSION,
        "revision": revision,
        "businessFingerprint": fingerprint,
        "dataSha256": digest,
        "generatedAt": generated_at,
        "publishedAt": published_at,
        "dataUrl": "leaderboards.json",
        "statusUrl": "leaderboards.status.json",
        "statusSha256": status_digest,
        "identityAudit": snapshot.get("identityAudit") or status_value["identityAudit"],
    }
    manifest_path = path.with_name("leaderboards.manifest.json")
    manifest_bytes = _snapshot_bytes(manifest)
    manifest_digest = hashlib.sha256(manifest_bytes).hexdigest()
    _atomic_write(manifest_path, manifest_bytes)
    _atomic_write(
        manifest_path.with_suffix(manifest_path.suffix + ".sha256"),
        _checksum_bytes(manifest_path, manifest_digest),
    )
    return {
        "digest": digest,
        "revision": revision,
        "businessFingerprint": fingerprint,
        "statusSha256": status_digest,
        "manifestSha256": manifest_digest,
        "manifest": manifest,
    }


def write_snapshot(path: Path) -> str:
    return write_artifacts(path)["digest"]


def main() -> None:
    parser = argparse.ArgumentParser(description="Export a static Android snapshot")
    parser.add_argument("output", type=Path, help="output JSON path")
    args = parser.parse_args()
    digest = write_snapshot(args.output)
    print(f"snapshot written: {args.output}")
    print(f"sha256: {digest}")


if __name__ == "__main__":
    main()
