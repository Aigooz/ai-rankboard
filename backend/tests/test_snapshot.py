import json
import re
import tempfile
import unittest
from datetime import date, datetime
from pathlib import Path
from unittest.mock import patch

import app.db as db
from app.boards import BOARD_BY_SLUG
from app.snapshot import CST, build_snapshot, business_fingerprint, write_artifacts

ASSET = Path(__file__).resolve().parents[2] / "android" / "app" / "src" / "main" / "assets" / "leaderboards.json"
LIVEBENCH_SUFFIX = re.compile(r"\s*\[LiveBench 2\.0\]\s*$")


class SnapshotContractTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls) -> None:
        # CI 没有本地开发库：用临时数据库自建 schema + 种子数据，保证测试可移植
        cls._tmp = tempfile.TemporaryDirectory()
        cls._orig_db_path = db.DB_PATH
        cls._orig_data_dir = db.DATA_DIR
        tmp = Path(cls._tmp.name)
        db.DATA_DIR = tmp
        db.DB_PATH = tmp / "test.db"
        db.init_db()
        now = db.now_iso()
        with db.get_conn() as conn:
            conn.executemany(
                "INSERT INTO boards (slug, name, dimension, score_type, url, last_success_at) VALUES (?,?,?,?,?,?)",
                [
                    ("modelsage-arena", "ModelSage Arena", "overall", "elo", "https://modelsage.cn", now),
                ],
            )
            conn.executemany(
                "INSERT INTO models (slug, display_name, vendor, params_b, license, context_window, source_url, release_date, first_seen_at, updated_at) VALUES (?,?,?,?,?,?,?,?,?,?)",
                [
                    ("gpt-x", "GPT-X", "openai", 1000.0, "proprietary", "128k", "https://example.com/gpt-x", "2025-08-07", now, now),
                    ("open-y", "Open-Y", "meta", 70.0, "open", "128k", "https://example.com/open-y", "2025-01-01", now, now),
                ],
            )
            conn.executemany(
                "INSERT INTO scores (board_slug, model_slug, rank, score, votes, fetched_at) VALUES (?,?,?,?,?,?)",
                [
                    ("modelsage-arena", "gpt-x", 1, 1280.5, 1000, now),
                    ("modelsage-arena", "open-y", 2, 1210.0, 900, now),
                ],
            )

    @classmethod
    def tearDownClass(cls) -> None:
        db.DB_PATH = cls._orig_db_path
        db.DATA_DIR = cls._orig_data_dir
        cls._tmp.cleanup()

    def test_snapshot_schema_from_db(self) -> None:
        snapshot = build_snapshot()

        self.assertEqual(snapshot["schemaVersion"], 3)
        self.assertTrue(re.match(r"^\d{4}-\d{2}-\d{2}T", snapshot["generatedAt"]))
        self.assertEqual(
            {board["slug"] for board in snapshot["boards"]}, set(BOARD_BY_SLUG)
        )
        self.assertIn("agent", snapshot["entriesByBoard"])
        self.assertEqual(snapshot["entriesByBoard"]["agent"], [])
        self.assertIn("gpt-x", snapshot["models"])
        self.assertEqual(
            snapshot["models"]["gpt-x"]["firstSeenAt"],
            snapshot["models"]["gpt-x"]["first_seen_at"],
        )
        self.assertIn("benchmarkMeta", snapshot)
        self.assertIn("livebench", snapshot["benchmarkMeta"])
        self.assertNotIn("hardware", snapshot)
        for board in snapshot["boards"]:
            self.assertIn(board["slug"], snapshot["entriesByBoard"])
            self.assertEqual(len(snapshot["entriesByBoard"][board["slug"]]), board["model_count"])

    def test_bundled_snapshot_matches_schema(self) -> None:
        snapshot = json.loads(ASSET.read_text(encoding="utf-8"))

        self.assertEqual(snapshot["schemaVersion"], 3)
        self.assertTrue(snapshot["source"]["id"])
        self.assertTrue(snapshot["sources"])
        self.assertIn("openrouter", {item["id"] for item in snapshot["sources"]})
        self.assertNotIn("helm", {item["id"] for item in snapshot["sources"]})
        self.assertTrue(snapshot["generatedAt"])
        self.assertTrue(snapshot["boards"])
        self.assertTrue(snapshot["models"])
        self.assertTrue(snapshot["entriesByBoard"])
        usage = [
            board for board in snapshot["boards"]
            if board["dimension"] == "usage"
        ]
        self.assertEqual(
            [board["slug"] for board in usage],
            ["openrouter-weekly-usage"],
        )
        self.assertEqual(len(snapshot["entriesByBoard"][usage[0]["slug"]]), 10)
        upstream = usage[0]["evaluation"]["upstreamUpdatedAt"]
        self.assertRegex(upstream, r"^\d{4}-\d{2}-\d{2}$")
        age_days = (
            date.fromisoformat(snapshot["generatedAt"][:10])
            - date.fromisoformat(upstream)
        ).days
        self.assertGreaterEqual(age_days, 0)
        # A stale upstream page is retained as the last known value, but must
        # never be presented as fresh. The publication remains explicitly
        # degraded until a newer complete page is available.
        if age_days > 7:
            self.assertEqual(usage[0]["health"]["latestAttemptStatus"], "error")
            self.assertTrue(usage[0]["health"]["stale"])
            self.assertEqual(snapshot["dataStatus"]["status"], "degraded")
        livebench_boards = [
            board for board in snapshot["boards"] if board.get("kind") == "livebench_v2"
        ]
        self.assertEqual(len(livebench_boards), 8)
        self.assertTrue(all(
            board["name"].startswith("LiveBench 2.0 ")
            for board in livebench_boards
        ))
        display_names = [
            entry["display_name"]
            for board in livebench_boards
            for entry in snapshot["entriesByBoard"][board["slug"]]
        ]
        display_names.extend(
            model["display_name"] for model in snapshot["models"].values()
        )
        display_names.extend(
            entry["display_name"]
            for board in livebench_boards
            for observation in snapshot["historyByBoard"][board["slug"]]
            for entry in observation["entries"]
        )
        self.assertFalse(any(
            LIVEBENCH_SUFFIX.search(name) for name in display_names
        ))

    def test_build_snapshot_migrates_an_old_database_before_querying(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            original = db.DB_PATH, db.DATA_DIR
            try:
                db.DATA_DIR = Path(tmp)
                db.DB_PATH = db.DATA_DIR / "legacy.db"
                with db.get_conn() as conn:
                    conn.executescript(
                        """
                        CREATE TABLE boards (
                            slug TEXT PRIMARY KEY, name TEXT NOT NULL,
                            dimension TEXT NOT NULL, score_type TEXT NOT NULL,
                            url TEXT NOT NULL, last_success_at TEXT,
                            last_status TEXT, last_error TEXT
                        );
                        CREATE TABLE models (
                            slug TEXT PRIMARY KEY, display_name TEXT NOT NULL,
                            vendor TEXT, params_b REAL, license TEXT,
                            context_window TEXT, source_url TEXT,
                            first_seen_at TEXT NOT NULL, updated_at TEXT NOT NULL
                        );
                        CREATE TABLE scores (
                            board_slug TEXT NOT NULL, model_slug TEXT NOT NULL,
                            rank INTEGER NOT NULL, score REAL, score_ci REAL,
                            votes INTEGER, price_in REAL, price_out REAL,
                            currency TEXT NOT NULL DEFAULT 'CNY',
                            fetched_at TEXT NOT NULL,
                            PRIMARY KEY (board_slug, model_slug)
                        );
                        """
                    )

                snapshot = build_snapshot()

                self.assertEqual(
                    {board["slug"] for board in snapshot["boards"]},
                    set(BOARD_BY_SLUG),
                )
                with db.get_conn() as conn:
                    board_columns = {
                        row[1] for row in conn.execute("PRAGMA table_info(boards)")
                    }
                self.assertIn("score_metadata", board_columns)
                self.assertIn("upstream_updated_at", board_columns)
            finally:
                db.DB_PATH, db.DATA_DIR = original

    def test_artifacts_are_consistent_and_stable_when_business_data_is_unchanged(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            output = Path(tmp) / "leaderboards.candidate.json"
            first = write_artifacts(output)
            first_data = (Path(tmp) / "leaderboards.json").read_bytes()
            first_manifest = json.loads(
                (Path(tmp) / "leaderboards.manifest.json").read_text(encoding="utf-8")
            )
            first_status = json.loads(
                (Path(tmp) / "leaderboards.status.json").read_text(encoding="utf-8")
            )
            self.assertEqual(first_manifest["revision"], 1)
            self.assertEqual(first_manifest["dataSha256"], first["digest"])
            self.assertEqual(
                first_manifest["statusSha256"],
                __import__("hashlib").sha256(
                    (Path(tmp) / "leaderboards.status.json").read_bytes()
                ).hexdigest(),
            )
            self.assertEqual(first_status["revision"], 1)
            self.assertFalse((Path(tmp) / "leaderboards.candidate.json").exists())

            second = write_artifacts(output)

            self.assertEqual(
                second["digest"],
                __import__("hashlib").sha256(first_data).hexdigest(),
            )
            self.assertEqual(second["revision"], 1)
            self.assertEqual(
                (Path(tmp) / "leaderboards.json").read_bytes(),
                first_data,
            )

    def test_artifacts_revision_increases_for_forced_changes(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            output = Path(tmp) / "leaderboards.json"
            first = write_artifacts(output)
            second = write_artifacts(output, force=True)
            self.assertEqual(first["revision"], 1)
            self.assertEqual(second["revision"], 2)
            self.assertNotEqual(first["digest"], second["digest"])

    def test_transport_and_health_times_do_not_change_business_fingerprint(self) -> None:
        first = build_snapshot()
        second = json.loads(json.dumps(first))
        second["generatedAt"] = "2099-01-01T00:00:00+08:00"
        second["boards"][0]["last_success_at"] = "2099-01-01T00:00:00+00:00"
        second["boards"][0]["health"]["lastSuccessAt"] = "2099-01-01T00:00:00+00:00"
        for rows in second["entriesByBoard"].values():
            for row in rows:
                row["fetched_at"] = "2099-01-01T00:00:00+00:00"
        for model in second["models"].values():
            model["updated_at"] = "2099-01-01T00:00:00+00:00"
            model["updatedAt"] = "2099-01-01T00:00:00+00:00"
        for observations in second["historyByBoard"].values():
            for observation in observations:
                observation["fetchedAt"] = "2099-01-01T00:00:00+00:00"
        self.assertEqual(
            business_fingerprint(first),
            business_fingerprint(second),
        )

    def test_snapshot_output_drops_unsafe_legacy_model_urls(self) -> None:
        with db.get_conn() as conn:
            conn.execute(
                "UPDATE models SET source_url=?, release_date_source_url=? "
                "WHERE slug='gpt-x'",
                (
                    "http://127.0.0.1/model",
                    "https://user:password@example.com/release",
                ),
            )
        try:
            model = build_snapshot()["models"]["gpt-x"]
            self.assertIsNone(model["source_url"])
            self.assertIsNone(model["release_date_source_url"])
        finally:
            with db.get_conn() as conn:
                conn.execute(
                    "UPDATE models SET source_url=?, release_date_source_url=? "
                    "WHERE slug='gpt-x'",
                    ("https://example.com/gpt-x", None),
                )

    def test_build_snapshot_reads_one_consistent_database_version(self) -> None:
        import app.snapshot as snapshot_module

        original_health = snapshot_module.health_info
        injected = False

        def write_after_first_read(board, history, now):
            nonlocal injected
            if not injected:
                injected = True
                with db.get_conn() as conn:
                    conn.execute(
                        """INSERT INTO models
                           (slug, display_name, first_seen_at, updated_at)
                           VALUES (?, ?, ?, ?)""",
                        (
                            "concurrent-model",
                            "Concurrent Model",
                            "2026-01-01T00:00:00+00:00",
                            "2026-01-01T00:00:00+00:00",
                        ),
                    )
                    conn.execute(
                        """INSERT INTO scores
                           (board_slug, model_slug, rank, score, currency, fetched_at)
                           VALUES (?, ?, ?, ?, ?, ?)""",
                        (
                            "livebench-overall",
                            "concurrent-model",
                            3,
                            1000.0,
                            "CNY",
                            "2026-01-01T00:00:00+00:00",
                        ),
                    )
            return original_health(board, history, now)

        try:
            with patch("app.snapshot.health_info", side_effect=write_after_first_read):
                snapshot = build_snapshot()
            self.assertTrue(injected)
            self.assertNotIn("concurrent-model", snapshot["models"])
            self.assertNotIn(
                "concurrent-model",
                {
                    entry["slug"]
                    for entry in snapshot["entriesByBoard"]["livebench-overall"]
                },
            )
        finally:
            with db.get_conn() as conn:
                conn.execute(
                    "DELETE FROM scores WHERE model_slug='concurrent-model'"
                )
                conn.execute(
                    "DELETE FROM models WHERE slug='concurrent-model'"
                )

    def test_health_changes_publish_without_incrementing_business_revision(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            output = Path(tmp) / "leaderboards.json"
            first = build_snapshot()
            with patch("app.snapshot.build_snapshot", return_value=first):
                write_artifacts(output)
            original = (Path(tmp) / "leaderboards.json").read_bytes()
            first_manifest = json.loads(
                (Path(tmp) / "leaderboards.manifest.json").read_text(encoding="utf-8")
            )
            first_fingerprint = business_fingerprint(first)

            changed = json.loads(json.dumps(first))
            changed["generatedAt"] = "2099-01-01T00:00:00+08:00"
            changed["publishedAt"] = "2099-01-01T00:00:00+08:00"
            changed["boards"][0]["health"] = {
                **(changed["boards"][0].get("health") or {}),
                "lastSuccessAt": "2099-01-01T00:00:00+00:00",
            }
            with patch("app.snapshot.build_snapshot", return_value=changed):
                second = write_artifacts(output)

            self.assertEqual(second["revision"], 1)
            self.assertEqual(second["businessFingerprint"], first_fingerprint)
            self.assertNotEqual(second["digest"], first_manifest["dataSha256"])
            self.assertNotEqual(
                (Path(tmp) / "leaderboards.json").read_bytes(),
                original,
            )
            self.assertEqual(
                json.loads(
                    (Path(tmp) / "leaderboards.manifest.json").read_text(
                        encoding="utf-8"
                    )
                )["dataSha256"],
                second["digest"],
            )

            business_change = json.loads(json.dumps(first))
            business_change["generatedAt"] = "2099-01-01T00:00:00+08:00"
            business_change["benchmarkMeta"]["livebench"]["note"] = "changed"
            with patch("app.snapshot.build_snapshot", return_value=business_change):
                third = write_artifacts(output)
            third_json = json.loads(
                (Path(tmp) / "leaderboards.json").read_text(encoding="utf-8")
            )
            self.assertEqual(third["revision"], 2)
            self.assertNotEqual(third["digest"], second["digest"])
            published_at = datetime.fromisoformat(third["manifest"]["publishedAt"])
            self.assertLessEqual(
                abs((datetime.now(CST) - published_at).total_seconds()),
                5,
            )
            self.assertEqual(third_json["publishedAt"], third["manifest"]["publishedAt"])

    def test_data_status_changes_publish_without_business_revision(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            output = Path(tmp) / "leaderboards.json"
            first = build_snapshot()
            with patch("app.snapshot.build_snapshot", return_value=first):
                first_result = write_artifacts(output)
            first_bytes = (Path(tmp) / "leaderboards.json").read_bytes()

            changed = json.loads(json.dumps(first))
            changed["dataStatus"] = {
                **changed["dataStatus"],
                "status": (
                    "ok"
                    if changed["dataStatus"].get("status") != "ok"
                    else "degraded"
                ),
            }
            with patch("app.snapshot.build_snapshot", return_value=changed):
                second = write_artifacts(output)

            self.assertEqual(second["revision"], first_result["revision"])
            self.assertEqual(
                second["businessFingerprint"],
                first_result["businessFingerprint"],
            )
            self.assertNotEqual(second["digest"], first_result["digest"])
            self.assertNotEqual(
                (Path(tmp) / "leaderboards.json").read_bytes(),
                first_bytes,
            )


if __name__ == "__main__":
    unittest.main()
