import asyncio
import logging
import time

from .boards import BOARDS, BOARD_BY_SLUG, source_id_for_board
from .db import get_conn, init_db, now_iso
from .scraper import BoardFetchResult, fetch_aa_articles, fetch_board, fetch_missing_model_dates, fetch_usage_trend
from .store import (
    mark_board_error,
    save_board_data,
    save_model_dates_by_slug,
    save_news_articles,
    save_usage_trend,
    sync_hardware_catalog,
    upsert_catalog_models,
    upsert_board_meta,
)
from .scraper import fetch_openrouter_catalog_models
from .upcoming_products import fetch_upcoming_products, save_upcoming_collection

log = logging.getLogger("service")

_DB_WRITE_LOCK = asyncio.Lock()
_REFRESH_LOCK = asyncio.Lock()
_REFRESH_RUNNING = False
RELEASE_DATE_LIMIT = 12

class RefreshBusyError(RuntimeError):
    """Raised when a refresh is already running in this process."""


def group_boards_by_source(boards: list[dict]) -> dict[str, list[dict]]:
    grouped: dict[str, list[dict]] = {}
    for board in boards:
        source_id = source_id_for_board(board)
        grouped.setdefault(source_id, []).append(board)
    return grouped


async def refresh_board(board: dict, livebench_cache: dict | None = None) -> int:
    fetched_at = now_iso()
    started = time.perf_counter()
    try:
        fetch_started = time.perf_counter()
        result = (
            await fetch_board(board, livebench_cache=livebench_cache)
            if livebench_cache is not None
            else await fetch_board(board)
        )
        if not hasattr(result, "rows"):
            result = BoardFetchResult(rows=result)
        fetch_seconds = time.perf_counter() - fetch_started
        write_started = time.perf_counter()
        async with _DB_WRITE_LOCK:
            count = save_board_data(
                {**board, "release": result.evaluation_version}
                if result.evaluation_version
                else board,
                result.rows,
                fetched_at,
                upstream_updated_at=result.upstream_updated_at,
                row_metadata=result.metadata,
                source_id=source_id_for_board(board),
            )
        write_seconds = time.perf_counter() - write_started
        log.info(
            "board refresh complete board=%s source=%s duration_seconds=%.3f "
            "fetch_seconds=%.3f write_seconds=%.3f models=%d",
            board["slug"],
            source_id_for_board(board),
            time.perf_counter() - started,
            fetch_seconds,
            write_seconds,
            count,
        )
        return count
    except Exception as exc:  # noqa: BLE001
        async with _DB_WRITE_LOCK:
            mark_board_error(board, str(exc), fetched_at)
        log.warning(
            "board refresh failed board=%s source=%s duration_seconds=%.3f error=%s",
            board["slug"],
            source_id_for_board(board),
            time.perf_counter() - started,
            exc,
        )
        raise


async def _refresh_source(
    source_id: str,
    boards: list[dict],
    fetch_cache: dict,
) -> tuple[dict[str, dict], dict]:
    started = time.perf_counter()
    source_results: dict[str, dict] = {}
    ok_count = 0
    error_count = 0
    for board in boards:
        try:
            board_started = time.perf_counter()
            count = await refresh_board(board, livebench_cache=fetch_cache)
            source_results[board["slug"]] = {
                "status": "ok",
                "models": count,
                "duration_seconds": round(time.perf_counter() - board_started, 3),
            }
            ok_count += 1
        except Exception as exc:  # noqa: BLE001
            source_results[board["slug"]] = {
                "status": "error",
                "error": str(exc),
                "duration_seconds": round(time.perf_counter() - board_started, 3),
            }
            error_count += 1

    usage_result = {"status": "skipped", "models": 0}
    if source_id == "modelsage":
        usage_started = time.perf_counter()
        try:
            usage_ok = await refresh_usage()
        except Exception as exc:  # noqa: BLE001
            log.exception("usage source refresh crashed source=%s error=%s", source_id, exc)
            usage_ok = False
        usage_result = {
            "status": "ok" if usage_ok else "error",
            "duration_seconds": round(time.perf_counter() - usage_started, 3),
        }

    log.info(
        "source refresh complete source=%s boards=%d ok=%d errors=%d duration_seconds=%.3f",
        source_id,
        len(boards),
        ok_count,
        error_count,
        time.perf_counter() - started,
    )
    return source_results, usage_result


async def _refresh_news_measured() -> dict:
    started = time.perf_counter()
    try:
        ok = await refresh_news()
    except Exception as exc:  # noqa: BLE001
        log.exception("news source refresh crashed error=%s", exc)
        ok = False
    result = {
        "status": "ok" if ok else "error",
        "duration_seconds": round(time.perf_counter() - started, 3),
    }
    log.info(
        "source refresh complete source=news duration_seconds=%.3f status=%s",
        result["duration_seconds"],
        result["status"],
    )
    return result


async def _refresh_release_dates_measured(*, limit: int | None = None) -> dict:
    started = time.perf_counter()
    try:
        count = await refresh_missing_release_dates(limit=limit)
        result = {"status": "ok", "models": count}
    except Exception as exc:  # noqa: BLE001
        log.warning("release date refresh failed error=%s", exc)
        result = {"status": "error", "models": 0, "error": str(exc)}
    result["duration_seconds"] = round(time.perf_counter() - started, 3)
    log.info(
        "maintenance refresh complete task=release_dates duration_seconds=%.3f status=%s",
        result["duration_seconds"],
        result["status"],
    )
    return result


async def _refresh_catalog_measured() -> dict:
    started = time.perf_counter()
    try:
        models = await fetch_openrouter_catalog_models()
        async with _DB_WRITE_LOCK:
            changed = upsert_catalog_models(
                models,
                now_iso(),
                catalog_source="openrouter",
                catalog_status="active",
            )
        result = {"status": "ok", "models": len(models), "changed": changed}
    except Exception as exc:  # noqa: BLE001
        log.warning("catalog refresh failed source=openrouter error=%s", exc)
        result = {"status": "error", "models": 0, "changed": 0}
    result["duration_seconds"] = round(time.perf_counter() - started, 3)
    log.info(
        "source refresh complete source=openrouter_catalog duration_seconds=%.3f "
        "models=%d changed=%d status=%s",
        result["duration_seconds"],
        result["models"],
        result["changed"],
        result["status"],
    )
    return result


async def _refresh_hardware_measured() -> dict:
    started = time.perf_counter()
    try:
        async with _DB_WRITE_LOCK:
            count = sync_hardware_catalog()
        result = {"status": "ok", "products": count}
    except Exception as exc:  # noqa: BLE001
        log.warning("hardware catalog refresh failed error=%s", exc)
        result = {"status": "error", "products": 0}
    result["duration_seconds"] = round(time.perf_counter() - started, 3)
    log.info(
        "source refresh complete source=hardware_catalog duration_seconds=%.3f "
        "products=%d status=%s",
        result["duration_seconds"],
        result["products"],
        result["status"],
    )
    return result


async def _refresh_upcoming_measured() -> dict:
    started = time.perf_counter()
    try:
        collection = await fetch_upcoming_products()
        async with _DB_WRITE_LOCK:
            saved = save_upcoming_collection(collection)
        result = {
            "status": (
                collection["status"]
                if collection["status"] == "ok"
                else "error" if collection["status"] == "error" else "degraded"
            ),
            "signals": len(collection.get("signals") or []),
            "saved": saved,
            "sources": sum(
                1
                for source in collection.get("sources", [])
                if source.get("status") == "ok"
            ),
        }
    except Exception as exc:  # noqa: BLE001
        log.warning("upcoming products refresh failed error=%s", exc)
        result = {
            "status": "error",
            "signals": 0,
            "saved": 0,
            "sources": 0,
        }
    result["duration_seconds"] = round(time.perf_counter() - started, 3)
    log.info(
        "source refresh complete source=upcoming_products duration_seconds=%.3f "
        "signals=%d saved=%d sources=%d status=%s",
        result["duration_seconds"],
        result["signals"],
        result["saved"],
        result["sources"],
        result["status"],
    )
    return result


async def refresh_all(
    slugs=None,
    *,
    include_release_dates: bool = False,
) -> dict:
    global _REFRESH_RUNNING
    async with _REFRESH_LOCK:
        if _REFRESH_RUNNING:
            raise RefreshBusyError("refresh already in progress")
        _REFRESH_RUNNING = True
    started = time.perf_counter()
    try:
        init_db()
        targets = [BOARD_BY_SLUG[s] for s in slugs] if slugs else BOARDS
        async with _DB_WRITE_LOCK:
            with get_conn() as conn:
                for board in targets:
                    upsert_board_meta(conn, board)

        grouped = group_boards_by_source(targets)
        fetch_cache = {}
        source_tasks = [
            asyncio.create_task(
                _refresh_source(source_id, source_boards, fetch_cache),
                name=f"refresh-source-{source_id}",
            )
            for source_id, source_boards in grouped.items()
        ]
        news_task = asyncio.create_task(
            _refresh_news_measured(),
            name="refresh-source-news",
        )
        catalog_task = asyncio.create_task(
            _refresh_catalog_measured(),
            name="refresh-source-openrouter-catalog",
        )
        hardware_task = asyncio.create_task(
            _refresh_hardware_measured(),
            name="refresh-source-hardware-catalog",
        )
        upcoming_task = asyncio.create_task(
            _refresh_upcoming_measured(),
            name="refresh-source-upcoming-products",
        )
        completed = await asyncio.gather(
            *source_tasks, news_task, catalog_task, hardware_task, upcoming_task
        )
        board_results: dict[str, dict] = {}
        usage_result = {"status": "skipped", "models": 0}
        for source_results, source_usage in completed[:len(source_tasks)]:
            board_results.update(source_results)
            if source_usage["status"] != "skipped":
                usage_result = source_usage
        news_result = completed[len(source_tasks)]
        catalog_result = completed[len(source_tasks) + 1]
        hardware_result = completed[len(source_tasks) + 2]
        upcoming_result = completed[len(source_tasks) + 3]

        results = {
            board["slug"]: board_results.get(
                board["slug"],
                {"status": "error", "error": "source refresh produced no result"},
            )
            for board in targets
        }
        results["usage"] = usage_result
        results["news"] = news_result
        results["catalog"] = catalog_result
        results["hardware"] = hardware_result
        results["upcoming"] = upcoming_result
        results["release_dates"] = (
            await _refresh_release_dates_measured(limit=RELEASE_DATE_LIMIT)
            if include_release_dates
            else {"status": "skipped", "models": 0, "duration_seconds": 0}
        )

        error_count = sum(
            1 for value in results.values()
            if (
                isinstance(value, dict)
                and value.get("status") == "error"
                and value is not catalog_result
                and value is not hardware_result
            )
        )
        results["duration_seconds"] = round(time.perf_counter() - started, 3)
        log.info(
            "refresh_all complete boards=%d errors=%d release_dates=%s duration_seconds=%.3f",
            len(targets),
            error_count,
            results["release_dates"]["status"],
            results["duration_seconds"],
        )
        return results
    finally:
        async with _REFRESH_LOCK:
            _REFRESH_RUNNING = False


async def refresh_news() -> bool:
    try:
        articles = await fetch_aa_articles()
        async with _DB_WRITE_LOCK:
            save_news_articles(articles, now_iso())
        return True
    except Exception as exc:  # noqa: BLE001
        log.warning("news refresh failed: %s", exc)
        return False


async def refresh_usage() -> bool:
    try:
        data = await fetch_usage_trend()
        async with _DB_WRITE_LOCK:
            save_usage_trend(data, now_iso())
        return True
    except Exception as exc:  # noqa: BLE001
        log.warning("usage trends refresh failed: %s", exc)
        return False


async def refresh_missing_release_dates(*, limit: int | None = None) -> int:
    with get_conn() as conn:
        query = """
            SELECT slug, source_url FROM models
            WHERE release_date IS NULL OR release_date = ''
            ORDER BY updated_at DESC, slug ASC
        """
        parameters: tuple = ()
        if limit is not None:
            query += " LIMIT ?"
            parameters = (max(0, int(limit)),)
        rows = conn.execute(query, parameters).fetchall()
    dates = await fetch_missing_model_dates([dict(row) for row in rows])
    async with _DB_WRITE_LOCK:
        return save_model_dates_by_slug(dates)
