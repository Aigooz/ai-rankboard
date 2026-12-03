import asyncio
import tempfile
import unittest
from pathlib import Path
from unittest.mock import AsyncMock, patch

from fastapi import HTTPException

from app import db, main, service
from app.scraper import BoardFetchResult


def board(slug: str, source_id: str) -> dict:
    return {
        "slug": slug,
        "name": slug,
        "dimension": "test",
        "score_type": source_id,
        "source_id": source_id,
        "url": f"https://example.com/{slug}",
    }


def rows(model: str) -> list[dict]:
    return [{
        "slug": model,
        "name": model,
        "vendor": None,
        "license": None,
        "context_window": None,
        "source_url": None,
        "rank": 1,
        "score": 1,
        "score_ci": None,
        "votes": None,
        "price_in": None,
        "price_out": None,
        "currency": "CNY",
    }]


class RefreshOrchestrationTests(unittest.IsolatedAsyncioTestCase):
    async def asyncSetUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.original_db_path = db.DB_PATH
        self.original_data_dir = db.DATA_DIR
        db.DATA_DIR = Path(self.tmp.name)
        db.DB_PATH = db.DATA_DIR / "refresh.db"
        service._REFRESH_RUNNING = False
        self.upcoming_patch = patch.object(
            service,
            "_refresh_upcoming_measured",
            new=AsyncMock(return_value={
                "status": "ok",
                "signals": 0,
                "saved": 0,
                "sources": 4,
                "duration_seconds": 0,
            }),
        )
        self.upcoming_patch.start()
        await service._REFRESH_LOCK.acquire()
        service._REFRESH_LOCK.release()

    async def asyncTearDown(self):
        service._REFRESH_RUNNING = False
        self.upcoming_patch.stop()
        await service._REFRESH_LOCK.acquire()
        service._REFRESH_LOCK.release()
        db.DB_PATH, db.DATA_DIR = self.original_db_path, self.original_data_dir
        self.tmp.cleanup()

    async def test_same_source_is_sequential_and_different_sources_overlap(self):
        boards = [
            board("same-1", "same"),
            board("same-2", "same"),
            board("other", "other"),
        ]
        active = set()
        active_sources = set()
        overlap = asyncio.Event()
        same_started = []
        cache_ids = []
        original_sleep = asyncio.sleep

        async def no_sleep(delay):
            if delay != 0:
                raise AssertionError("fixed delay must not be used")
            await original_sleep(delay)

        async def fetch(candidate, livebench_cache=None):
            source = candidate["source_id"]
            if source == "same":
                self.assertNotIn(source, active_sources)
                same_started.append(candidate["slug"])
                await asyncio.sleep(0)
            active_sources.add(source)
            active.add(candidate["slug"])
            cache_ids.append(id(livebench_cache))
            if len(active) == 2:
                overlap.set()
            await asyncio.wait_for(overlap.wait(), timeout=1)
            active.remove(candidate["slug"])
            active_sources.remove(source)
            return BoardFetchResult(rows=rows(candidate["slug"]))

        with (
            patch.object(service, "BOARDS", boards),
            patch.object(service, "BOARD_BY_SLUG", {item["slug"]: item for item in boards}),
            patch.object(service, "fetch_board", side_effect=fetch),
            patch.object(service, "refresh_usage", new=AsyncMock(return_value=True)),
            patch.object(service, "refresh_news", new=AsyncMock(return_value=True)),
            patch.object(
                service,
                "fetch_openrouter_catalog_models",
                new=AsyncMock(return_value=[]),
            ),
            patch("app.service.asyncio.sleep", side_effect=no_sleep),
            patch.object(service, "_refresh_release_dates_measured", AsyncMock()) as release_dates,
        ):
            result = await service.refresh_all()

        self.assertEqual(same_started, ["same-1", "same-2"])
        self.assertEqual(len(set(cache_ids)), 1)
        self.assertEqual(result["same-1"]["status"], "ok")
        self.assertEqual(result["same-2"]["status"], "ok")
        self.assertEqual(result["other"]["status"], "ok")
        self.assertIn("duration_seconds", result)
        self.assertEqual(result["release_dates"]["status"], "skipped")
        self.assertEqual(result["usage"]["status"], "skipped")
        self.assertEqual(result["catalog"]["status"], "ok")
        release_dates.assert_not_awaited()

    async def test_release_dates_are_explicit_maintenance_only(self):
        boards = [board("one", "source")]
        release_dates = AsyncMock(return_value=7)

        with (
            patch.object(service, "BOARDS", boards),
            patch.object(service, "BOARD_BY_SLUG", {"one": boards[0]}),
            patch.object(service, "fetch_board", new=AsyncMock(return_value=BoardFetchResult(rows=rows("one")))),
            patch.object(service, "refresh_news", new=AsyncMock(return_value=True)),
            patch.object(
                service,
                "fetch_openrouter_catalog_models",
                new=AsyncMock(return_value=[]),
            ),
            patch.object(service, "refresh_missing_release_dates", new=release_dates),
        ):
            skipped = await service.refresh_all()
            included = await service.refresh_all(include_release_dates=True)

        self.assertEqual(skipped["release_dates"], {
            "status": "skipped",
            "models": 0,
            "duration_seconds": 0,
        })
        self.assertEqual(included["release_dates"]["status"], "ok")
        self.assertEqual(included["release_dates"]["models"], 7)
        release_dates.assert_awaited_once_with(limit=12)

    async def test_concurrent_refresh_is_rejected_and_admin_returns_409(self):
        entered = asyncio.Event()
        release = asyncio.Event()
        boards = [board("one", "source")]

        async def fetch(candidate, livebench_cache=None):
            entered.set()
            await release.wait()
            return BoardFetchResult(rows=rows(candidate["slug"]))

        with (
            patch.object(service, "BOARDS", boards),
            patch.object(service, "BOARD_BY_SLUG", {"one": boards[0]}),
            patch.object(service, "fetch_board", side_effect=fetch),
            patch.object(service, "refresh_news", new=AsyncMock(return_value=True)),
            patch.object(
                service,
                "fetch_openrouter_catalog_models",
                new=AsyncMock(return_value=[]),
            ),
            patch.object(main, "ALLOW_UNAUTHENTICATED_REFRESH", True),
        ):
            running = asyncio.create_task(service.refresh_all())
            await asyncio.wait_for(entered.wait(), timeout=1)
            with self.assertRaises(service.RefreshBusyError):
                await service.refresh_all()
            with self.assertRaises(HTTPException) as captured:
                await main.admin_refresh()
            self.assertEqual(captured.exception.status_code, 409)
            await main.scheduled_refresh()
            release.set()
            await running

        self.assertFalse(service._REFRESH_RUNNING)

    async def test_board_source_id_is_persisted_without_board_registry_field(self):
        boards = [board("one", "swebench")]
        boards[0].pop("source_id")

        with (
            patch.object(service, "BOARDS", boards),
            patch.object(service, "BOARD_BY_SLUG", {"one": boards[0]}),
            patch.object(
                service,
                "fetch_board",
                new=AsyncMock(return_value=BoardFetchResult(rows=rows("model-one"))),
            ),
            patch.object(service, "refresh_news", new=AsyncMock(return_value=True)),
            patch.object(
                service,
                "fetch_openrouter_catalog_models",
                new=AsyncMock(return_value=[]),
            ),
        ):
            await service.refresh_all()

        with db.get_conn() as conn:
            row = conn.execute(
                "SELECT source_id FROM models WHERE slug='model-one'"
            ).fetchone()
        self.assertEqual(row["source_id"], "swebench")


if __name__ == "__main__":
    unittest.main()
