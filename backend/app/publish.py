"""Refresh all sources and export the portable snapshot for the app.

Used by the scheduled GitHub Actions workflow; exits without writing when
every source fails so the previously published snapshot is kept.
"""

import asyncio
import argparse
import json
import sys
from pathlib import Path
from datetime import date, datetime, timezone

from .service import refresh_all
from .snapshot import build_snapshot, identity_audit, write_artifacts
from .boards import BOARD_BY_SLUG, source_id_for_board
from .db import get_conn, init_db
from .store import (
    restore_catalog_only_models,
    save_board_data, save_usage_trend, save_news_articles,
    HISTORY_LIMIT, HISTORY_ENTRY_LIMIT, safe_fetch_error,
)
from .url_safety import public_http_url


def restore_baseline(output: Path) -> None:
    """Seed only absent boards from the previous v3 output on fresh CI runners.

    A previous current score is a cache, not an invented historical observation.
    Existing local database boards are never overwritten by an older snapshot.
    Callers may provide a non-canonical baseline path when restoring a legacy
    or test snapshot; ``publish`` resolves its own canonical output explicitly.
    """
    init_db()
    if not output.is_file():
        return
    previous = json.loads(output.read_text(encoding="utf-8"))
    if previous.get("schemaVersion") != 3:
        raise ValueError("unsupported baseline snapshot schema")
    for board in previous.get("boards", []):
        slug = board.get("slug")
        if slug not in BOARD_BY_SLUG:
            continue
        with get_conn() as conn:
            if conn.execute("SELECT 1 FROM scores WHERE board_slug=? LIMIT 1", (slug,)).fetchone():
                continue
        entries = previous.get("entriesByBoard", {}).get(slug, [])
        success = board.get("health", {}).get("lastSuccessAt") or board.get("last_success_at")
        evaluated = board.get("evaluation") or {}
        upstream_updated_at = evaluated.get("upstreamUpdatedAt")
        if not entries or not success:
            continue
        rows = [
            {"slug": entry["slug"], "name": entry["display_name"],
             **{key: entry.get(key) for key in ("vendor", "license", "context_window", "release_date",
                                                "score", "score_ci", "votes", "price_in", "price_out")},
             "source_url": previous.get("models", {}).get(entry["slug"], {}).get("source_url"),
             "rank": entry["rank"], "currency": entry.get("currency", "CNY"),
             "weekly_change": entry.get("weekly_change")}
            for entry in entries
        ]
        version = board.get("evaluation", {}).get("version")
        # Legacy release is explicitly a configured evaluation version, not time.
        if "evaluation" not in board:
            version = board.get("release")
        save_board_data(
            {**BOARD_BY_SLUG[slug], "release": version},
            rows,
            success,
            upstream_updated_at=upstream_updated_at,
            row_metadata={
                "weekly_changes": {
                    entry["slug"]: entry["weekly_change"]
                    for entry in entries
                    if entry.get("weekly_change") is not None
                }
            },
            source_id=source_id_for_board(BOARD_BY_SLUG[slug]),
        )
        with get_conn() as conn:
            conn.execute("DELETE FROM board_history WHERE board_slug=?", (slug,))
            observations = previous.get("historyByBoard", {}).get(slug, [])[-HISTORY_LIMIT:]
            for observation in observations:
                conn.execute(
                    """INSERT OR REPLACE INTO board_history
                       (board_slug,fetched_at,model_count,evaluation_version,
                        upstream_updated_at,entries_json)
                       VALUES (?,?,?,?,?,?)""",
                    (slug, observation["fetchedAt"], observation["modelCount"],
                     observation.get("evaluationVersion"),
                     observation.get("upstreamUpdatedAt", upstream_updated_at),
                     json.dumps(observation["entries"][:HISTORY_ENTRY_LIMIT], allow_nan=False)),
                )
            health = board.get("health", {})
            status = health.get("latestAttemptStatus", board.get("last_status"))
            conn.execute(
                """UPDATE boards SET last_attempt_at=?,last_status=?,last_error=? WHERE slug=?""",
                (health.get("latestAttemptAt", board.get("last_attempt_at")), status,
                 safe_fetch_error("") if status == "error" else None, slug),
            )

    with get_conn() as conn:
        usage = previous.get("usageRanking") or {}
        if (usage.get("entries") and usage.get("generated_at")
                and not conn.execute("SELECT 1 FROM usage_ranking LIMIT 1").fetchone()):
            save_usage_trend(usage, usage["generated_at"])
        news = previous.get("news") or {}
        if (news.get("articles") and news.get("generated_at")
                and not conn.execute("SELECT 1 FROM news_articles LIMIT 1").fetchone()):
            save_news_articles(
                [{**article, "position": index} for index, article in enumerate(news["articles"], 1)],
                news["generated_at"],
            )
        for model_slug, model in previous.get("models", {}).items():
            release_date = model.get("release_date")
            source_url = model.get("release_date_source_url")
            if not isinstance(release_date, str) or not isinstance(source_url, str):
                continue
            try:
                # Require the canonical day, not timestamps, approximate dates,
                # or Python's accepted compact ISO form.
                if date.fromisoformat(release_date).isoformat() != release_date:
                    continue
                if public_http_url(source_url) is None:
                    continue
            except ValueError:
                continue
            # Evidence belongs to this exact date. Fill an absent baseline date,
            # but never replace a different local date or existing evidence.
            conn.execute(
                "UPDATE models SET release_date=?, release_date_source_url=? "
                "WHERE slug=? AND (release_date IS NULL OR release_date='' OR release_date=?) "
                "AND (release_date_source_url IS NULL OR release_date_source_url='')",
                (release_date, source_url, model_slug, release_date),
            )


SNAPSHOT_MAX_AGE_HOURS = 48


def snapshot_health(output: Path, snapshot: dict | None = None) -> dict:
    snapshot = snapshot if snapshot is not None else build_snapshot()
    boards = snapshot["boards"]
    data_status = snapshot.get("dataStatus") or {}
    sources = [{**source, "ageHours": None} for source in data_status.get("sources", [])]

    now = datetime.now(timezone.utc)
    for source in sources:
        try:
            timestamp = datetime.fromisoformat(
                (source.get("oldestSuccessAt") or "").replace("Z", "+00:00")
            )
            if timestamp.tzinfo is None:
                raise ValueError
            source["ageHours"] = round((now - timestamp).total_seconds() / 3600, 1)
        except (ValueError, TypeError):
            source["ageHours"] = None

    failed = sorted(
        board["slug"]
        for board in boards
        if (board.get("health") or {}).get("latestAttemptStatus") == "error"
    )
    boards_without_data = sorted(
        board["slug"] for board in boards if board.get("model_count", 0) <= 0
    )
    sources_without_data = sorted(
        source["sourceId"] for source in sources
        if any(board["source_id"] == source["sourceId"] for board in boards)
        and source.get("lastSuccessAt") is None
    )
    stale_sources = sorted(
        source["sourceId"] for source in sources
        if source.get("ageHours") is None or source["ageHours"] > SNAPSHOT_MAX_AGE_HOURS
    )
    return {
        "status": data_status.get("status", "degraded" if failed else "ok"),
        "failedBoards": failed,
        "boardsWithoutData": boards_without_data,
        "sourcesWithoutData": sources_without_data,
        "staleSources": stale_sources,
        "maxAgeHours": SNAPSHOT_MAX_AGE_HOURS,
        "sources": sources,
    }


def canonical_snapshot_path(output: Path) -> Path:
    return Path(output).with_name("leaderboards.json")


def _read_previous_snapshot(path: Path) -> dict | None:
    try:
        value = json.loads(path.read_text(encoding="utf-8"))
    except (OSError, UnicodeDecodeError, json.JSONDecodeError):
        return None
    return value if isinstance(value, dict) and value.get("schemaVersion") == 3 else None


def publish(output: Path, *, include_release_dates: bool = True) -> dict:
    path = canonical_snapshot_path(output)
    previous_snapshot = _read_previous_snapshot(path)
    restore_baseline(path)
    results = asyncio.run(refresh_all(include_release_dates=include_release_dates))
    ok = [
        slug
        for slug, result in results.items()
        if slug in BOARD_BY_SLUG
        and isinstance(result, dict)
        and (
            result.get("status") == "ok"
            or (
                result.get("status") == "cached"
                and not result.get("live_attempt_made")
            )
        )
    ]
    if not ok:
        print("all sources failed; keeping previous snapshot")
        return {"published": False, "reason": "all_sources_failed", "results": results}
    catalog = results.get("catalog") or {}
    catalog_restored = 0
    if catalog.get("status") != "ok":
        print("model catalog failed; publishing score boards with the previous catalog")
        if previous_snapshot:
            catalog_restored = restore_catalog_only_models(
                previous_snapshot.get("models") or {},
                catalog_source="openrouter",
            )
    snapshot = build_snapshot()
    health = snapshot_health(path, snapshot)
    integrity_errors = {
        "boardsWithoutData": health["boardsWithoutData"],
        "sourcesWithoutData": health["sourcesWithoutData"],
    }
    if any(integrity_errors.values()):
        print(
            "snapshot contains boards without usable data; keeping previous snapshot: "
            + json.dumps(integrity_errors, ensure_ascii=False, sort_keys=True)
        )
        return {
            "published": False,
            "reason": "incomplete_snapshot",
            "health": health,
            "integrityErrors": integrity_errors,
            "results": results,
        }
    # Audit complete rows once; the slug-keyed snapshot map loses duplicates.
    audit = identity_audit()
    if not audit.get("ok", False):
        print(
            "model identity audit failed; keeping previous snapshot: "
            + json.dumps(audit, ensure_ascii=False, sort_keys=True)
        )
        return {
            "published": False,
            "reason": "identity_conflict",
            "identityAudit": audit,
            "health": health,
            "results": results,
        }
    artifacts = write_artifacts(path, snapshot=snapshot, audit=audit)
    failed = [
        slug
        for slug, result in results.items()
        if slug in BOARD_BY_SLUG
        and isinstance(result, dict)
        and result.get("status") == "error"
    ]
    print(f"snapshot written: {path}")
    print(f"ok boards: {len(ok)}; failed: {failed or 'none'}")
    print(f"revision: {artifacts['revision']}")
    print(f"sha256: {artifacts['digest']}")
    return {
        "published": True,
        "digest": artifacts["digest"],
        "revision": artifacts["revision"],
        "okBoards": len(ok),
        "failedBoards": failed,
        "catalogStatus": catalog.get("status", "unknown"),
        "catalogRestored": catalog_restored,
        "health": health,
        "results": results,
    }


def main() -> None:
    parser = argparse.ArgumentParser(description="Refresh sources and publish the snapshot")
    parser.add_argument("output", nargs="?", type=Path, default=Path("leaderboards.json"))
    parser.add_argument(
        "--include-release-dates",
        action="store_true",
        default=True,
        help="run missing release-date maintenance (default; kept for compatibility)",
    )
    parser.add_argument(
        "--skip-release-dates",
        action="store_true",
        help="skip missing release-date maintenance for a faster manual run",
    )
    args = parser.parse_args()
    result = publish(
        args.output,
        include_release_dates=not args.skip_release_dates,
    )
    if not result["published"]:
        sys.exit(1)


if __name__ == "__main__":
    main()
