"""Regression tests with minimal synthetic fixtures matching official source shapes."""
import asyncio
import json
import tempfile
import unittest
from pathlib import Path
from unittest.mock import AsyncMock, patch

from app import db
from app.boards import BOARD_BY_SLUG
from app.model_identity import canonical_model_slug
from app.public_sources import parse_aider_polyglot, parse_evalplus, parse_openrouter_catalog
from app.publish import restore_baseline
from app.scraper import fetch_board
from app.snapshot import build_snapshot
from app.store import save_board_data, upsert_catalog_models

AIDER = """
- model: Example reasoner (high)
  edit_format: diff
  pass_rate_2: 80.0
  total_cost: 100.0
  date: 2025-01-01
- model: Example reasoner (high)
  edit_format: whole
  pass_rate_2: 70.0
- model: Example zero
  edit_format: diff
  pass_rate_2: 0
- model: Missing score
  edit_format: whole
"""
EVALPLUS = {
    "Model A": {"link": "https://example.com/model", "pass@1": {"humaneval+": 90.0, "mbpp+": None}, "prompted": True},
    "Model B": {"pass@1": {"humaneval+": 90, "mbpp+": 70}},
    "Zero": {"pass@1": {"humaneval+": 0, "mbpp+": 0}},
    "Missing": {"pass@1": {"humaneval+": None}},
    "Invalid": {"pass@1": {"humaneval+": float("nan"), "mbpp+": 101}},
    "Bool": {"pass@1": {"humaneval+": True}},
}


class PublicSourceParserTests(unittest.TestCase):
    def test_openrouter_catalog_keeps_models_without_scores_or_invented_dates(self):
        models = parse_openrouter_catalog({
            "data": [
                {
                    "id": "vendor/example-model",
                    "name": "Example Model",
                    "context_length": 131072,
                    "created": 1760000000,
                    "description": "Public description",
                },
                {
                    "id": "vendor/second-model",
                    "name": "Second Model",
                    "context_length": 8192,
                },
            ],
        })
        self.assertEqual(len(models), 2)
        self.assertEqual(models[0]["upstream_id"], "vendor/example-model")
        self.assertEqual(models[0]["vendor"], "vendor")
        self.assertEqual(models[0]["context_window"], "131,072")
        self.assertIsNone(models[0]["release_date"])
        with tempfile.TemporaryDirectory() as tmp:
            old_path, old_dir = db.DB_PATH, db.DATA_DIR
            try:
                db.DATA_DIR = Path(tmp)
                db.DB_PATH = Path(tmp) / "catalog.db"
                db.init_db()
                connection = db.connect()
                try:
                    changed = upsert_catalog_models(
                        models, "2026-11-28T00:00:00+00:00", catalog_source="openrouter"
                    )
                    self.assertEqual(changed, 2)
                    row = connection.execute(
                        "SELECT first_seen_at,catalog_source,catalog_status,release_date "
                        "FROM models WHERE upstream_id=?",
                        ("vendor/example-model",),
                    ).fetchone()
                    self.assertIsNotNone(row)
                    self.assertIsNone(row["release_date"])
                finally:
                    connection.close()

                models[0]["display_name"] = "Example Model Updated"
                changed = upsert_catalog_models(
                    models, "2026-11-28T01:00:00+00:00", catalog_source="openrouter"
                )
                self.assertEqual(changed, 1)
            finally:
                db.DB_PATH, db.DATA_DIR = old_path, old_dir

    def test_openrouter_catalog_rejects_canonical_slug_conflicts(self):
        with self.assertRaisesRegex(ValueError, "canonical slug conflict"):
            parse_openrouter_catalog({
                "data": [
                    {
                        "id": "vendor/example-model",
                        "name": "Example Model",
                    },
                    {
                        "id": "other/example-model",
                        "name": "Example-Model",
                    },
                ],
            })

    def test_catalog_fill_does_not_overwrite_scored_model_provenance(self):
        with tempfile.TemporaryDirectory() as tmp:
            old_path, old_dir = db.DB_PATH, db.DATA_DIR
            try:
                db.DATA_DIR = Path(tmp)
                db.DB_PATH = Path(tmp) / "provenance.db"
                db.init_db()
                with db.get_conn() as conn:
                    conn.execute(
                        """INSERT INTO models(
                               slug, display_name, vendor, source_id, upstream_id,
                               catalog_source, catalog_status, first_seen_at, updated_at)
                           VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)""",
                        (
                            "example-model",
                            "Example Model",
                            "vendor",
                            "evalplus",
                            "benchmark-row",
                            None,
                            None,
                            "2026-01-01T00:00:00+00:00",
                            "2026-01-01T00:00:00+00:00",
                        ),
                    )
                changed = upsert_catalog_models(
                    [{
                        "slug": "example-model",
                        "display_name": "Example Model",
                        "upstream_id": "vendor/example-model",
                        "vendor": "vendor",
                        "source_url": "https://openrouter.ai/vendor/example-model",
                    }],
                    "2026-11-28T00:00:00+00:00",
                    catalog_source="openrouter",
                )
                self.assertEqual(changed, 1)
                with db.get_conn() as conn:
                    row = conn.execute(
                        "SELECT source_id, upstream_id, catalog_source, catalog_status "
                        "FROM models WHERE slug='example-model'"
                    ).fetchone()
                self.assertEqual(row["source_id"], "evalplus")
                self.assertEqual(row["upstream_id"], "benchmark-row")
                self.assertEqual(row["catalog_source"], "openrouter")
                self.assertEqual(row["catalog_status"], "active")
            finally:
                db.DB_PATH, db.DATA_DIR = old_path, old_dir

    def test_catalog_never_overwrites_scored_metadata(self):
        with tempfile.TemporaryDirectory() as tmp:
            old_path, old_dir = db.DB_PATH, db.DATA_DIR
            try:
                db.DATA_DIR = Path(tmp)
                db.DB_PATH = Path(tmp) / "catalog-metadata.db"
                db.init_db()
                save_board_data(
                    BOARD_BY_SLUG["evalplus-humaneval-plus"],
                    [{
                        "name": "GPT-4o",
                        "slug": "gpt-4o",
                        "vendor": "OpenAI",
                        "license": "proprietary",
                        "context_window": "128k",
                        "source_url": "https://example.com/scored",
                        "rank": 1,
                        "score": 90,
                        "score_ci": None,
                        "votes": None,
                        "price_in": None,
                        "price_out": None,
                        "currency": "USD",
                    }],
                    "2026-01-01T00:00:00+00:00",
                )
                upsert_catalog_models(
                    [{
                        "slug": "gpt-4o",
                        "display_name": "GPT-4o",
                        "upstream_id": "openai/gpt-4o",
                        "vendor": "wrong-vendor",
                        "params_b": 8,
                        "context_window": "8k",
                        "source_url": "https://openrouter.ai/openai/gpt-4o",
                    }],
                    "2026-01-02T00:00:00+00:00",
                    catalog_source="openrouter",
                )
                with db.get_conn() as conn:
                    row = conn.execute(
                        "SELECT vendor,params_b,context_window,source_url,source_id "
                        "FROM models WHERE slug='gpt-4o'"
                    ).fetchone()
                self.assertEqual(row["vendor"], "OpenAI")
                self.assertIsNone(row["params_b"])
                self.assertEqual(row["context_window"], "128k")
                self.assertEqual(row["source_url"], "https://example.com/scored")
                self.assertEqual(row["source_id"], "evalplus")

                # A later scored refresh must replace catalog-only metadata rather
                # than being blocked by the catalog's provisional ids.
                save_board_data(
                    BOARD_BY_SLUG["evalplus-humaneval-plus"],
                    [{
                        "name": "GPT-4o",
                        "slug": "openai/gpt-4o",
                        "vendor": "OpenAI",
                        "license": "proprietary",
                        "context_window": "128k",
                        "source_url": "https://example.com/scored",
                        "rank": 1,
                        "score": 91,
                        "score_ci": None,
                        "votes": None,
                        "price_in": None,
                        "price_out": None,
                        "currency": "USD",
                    }],
                    "2026-01-03T00:00:00+00:00",
                )
                with db.get_conn() as conn:
                    row = conn.execute(
                        "SELECT source_id,upstream_id FROM models WHERE slug='gpt-4o'"
                    ).fetchone()
                self.assertEqual(row["source_id"], "evalplus")
                self.assertEqual(row["upstream_id"], "openai/gpt-4o")
            finally:
                db.DB_PATH, db.DATA_DIR = old_path, old_dir

    def test_scored_refresh_replaces_catalog_only_metadata(self):
        with tempfile.TemporaryDirectory() as tmp:
            old_path, old_dir = db.DB_PATH, db.DATA_DIR
            try:
                db.DATA_DIR = Path(tmp)
                db.DB_PATH = Path(tmp) / "catalog-first.db"
                db.init_db()
                upsert_catalog_models(
                    [{
                        "slug": "gpt-4o",
                        "display_name": "GPT-4o",
                        "upstream_id": "openai/gpt-4o",
                        "vendor": "wrong-vendor",
                        "params_b": 8,
                        "context_window": "8k",
                        "source_url": "https://openrouter.ai/openai/gpt-4o",
                    }],
                    "2026-01-01T00:00:00+00:00",
                    catalog_source="openrouter",
                )
                save_board_data(
                    BOARD_BY_SLUG["evalplus-humaneval-plus"],
                    [{
                        "name": "GPT-4o",
                        "slug": "openai/gpt-4o",
                        "vendor": "OpenAI",
                        "license": "proprietary",
                        "context_window": "128k",
                        "source_url": "https://example.com/scored",
                        "rank": 1,
                        "score": 90,
                        "score_ci": None,
                        "votes": None,
                        "price_in": None,
                        "price_out": None,
                        "currency": "USD",
                    }],
                    "2026-01-02T00:00:00+00:00",
                )
                with db.get_conn() as conn:
                    row = conn.execute(
                        "SELECT vendor,params_b,context_window,source_url,source_id,"
                        "upstream_id,catalog_source,catalog_status "
                        "FROM models WHERE slug='gpt-4o'"
                    ).fetchone()
                self.assertEqual(row["vendor"], "OpenAI")
                self.assertIsNone(row["params_b"])
                self.assertEqual(row["context_window"], "128k")
                self.assertEqual(row["source_url"], "https://example.com/scored")
                self.assertEqual(row["source_id"], "evalplus")
                self.assertEqual(row["upstream_id"], "openai/gpt-4o")
                self.assertEqual(row["catalog_source"], "openrouter")
                self.assertEqual(row["catalog_status"], "active")
            finally:
                db.DB_PATH, db.DATA_DIR = old_path, old_dir

    def test_catalog_removal_hides_only_unscored_rows(self):
        with tempfile.TemporaryDirectory() as tmp:
            old_path, old_dir = db.DB_PATH, db.DATA_DIR
            try:
                db.DATA_DIR = Path(tmp)
                db.DB_PATH = Path(tmp) / "catalog-removed.db"
                db.init_db()
                models = [
                    {"slug": "kept", "display_name": "Kept", "upstream_id": "v/kept"},
                    {"slug": "gone", "display_name": "Gone", "upstream_id": "v/gone"},
                ]
                upsert_catalog_models(
                    models, "2026-01-01T00:00:00+00:00", catalog_source="openrouter"
                )
                upsert_catalog_models(
                    models[:1], "2026-01-02T00:00:00+00:00", catalog_source="openrouter"
                )
                snapshot = build_snapshot()
                self.assertIn("kept", snapshot["models"])
                self.assertNotIn("gone", snapshot["models"])
                with db.get_conn() as conn:
                    status = conn.execute(
                        "SELECT catalog_status FROM models WHERE slug='gone'"
                    ).fetchone()
                self.assertEqual(status["catalog_status"], "removed")
            finally:
                db.DB_PATH, db.DATA_DIR = old_path, old_dir

    def test_catalog_removal_keeps_scored_rows_active(self):
        with tempfile.TemporaryDirectory() as tmp:
            old_path, old_dir = db.DB_PATH, db.DATA_DIR
            try:
                db.DATA_DIR = Path(tmp)
                db.DB_PATH = Path(tmp) / "catalog-scored-removal.db"
                db.init_db()
                save_board_data(
                    BOARD_BY_SLUG["evalplus-humaneval-plus"],
                    [{"name": "Scored", "slug": "scored", "vendor": "Vendor",
                      "license": None, "context_window": None, "source_url": None,
                      "rank": 1, "score": 90, "score_ci": None, "votes": None,
                      "price_in": None, "price_out": None, "currency": "USD"}],
                    "2026-01-01T00:00:00+00:00",
                )
                upsert_catalog_models(
                    [{"slug": "scored", "display_name": "Scored",
                      "upstream_id": "vendor/scored"}],
                    "2026-01-02T00:00:00+00:00",
                    catalog_source="openrouter",
                )
                upsert_catalog_models(
                    [],
                    "2026-01-03T00:00:00+00:00",
                    catalog_source="openrouter",
                )
                with db.get_conn() as conn:
                    row = conn.execute(
                        "SELECT catalog_status FROM models WHERE slug='scored'"
                    ).fetchone()
                self.assertEqual(row["catalog_status"], "active")
            finally:
                db.DB_PATH, db.DATA_DIR = old_path, old_dir

    def test_catalog_removal_marks_only_unscored_rows_removed(self):
        with tempfile.TemporaryDirectory() as tmp:
            old_path, old_dir = db.DB_PATH, db.DATA_DIR
            try:
                db.DATA_DIR = Path(tmp)
                db.DB_PATH = Path(tmp) / "catalog-mixed-removal.db"
                db.init_db()
                upsert_catalog_models(
                    [
                        {"slug": "scored", "display_name": "Scored",
                         "upstream_id": "vendor/scored"},
                        {"slug": "catalog-only", "display_name": "Catalog Only",
                         "upstream_id": "vendor/catalog-only"},
                    ],
                    "2026-01-01T00:00:00+00:00",
                    catalog_source="openrouter",
                )
                save_board_data(
                    BOARD_BY_SLUG["evalplus-humaneval-plus"],
                    [{"name": "Scored", "slug": "scored", "vendor": "Vendor",
                      "license": None, "context_window": None, "source_url": None,
                      "rank": 1, "score": 90, "score_ci": None, "votes": None,
                      "price_in": None, "price_out": None, "currency": "USD"}],
                    "2026-01-02T00:00:00+00:00",
                )
                upsert_catalog_models(
                    [], "2026-01-03T00:00:00+00:00", catalog_source="openrouter"
                )
                with db.get_conn() as conn:
                    rows = {
                        row["slug"]: row["catalog_status"]
                        for row in conn.execute(
                            "SELECT slug,catalog_status FROM models ORDER BY slug"
                        )
                    }
                self.assertEqual(rows, {
                    "catalog-only": "removed",
                    "scored": "active",
                })
            finally:
                db.DB_PATH, db.DATA_DIR = old_path, old_dir

    def test_unscored_models_without_catalog_are_cleaned_up(self):
        with tempfile.TemporaryDirectory() as tmp:
            old_path, old_dir = db.DB_PATH, db.DATA_DIR
            try:
                db.DATA_DIR = Path(tmp)
                db.DB_PATH = Path(tmp) / "orphans.db"
                db.init_db()
                board = BOARD_BY_SLUG["aider-polyglot"]
                save_board_data(
                    board,
                    [{"name": "Old Name", "slug": "old", "vendor": None,
                      "license": None, "context_window": None, "source_url": None,
                      "rank": 1, "score": 50, "score_ci": None, "votes": None,
                      "price_in": None, "price_out": None, "currency": "USD"}],
                    "2026-01-01T00:00:00+00:00",
                )
                save_board_data(
                    board,
                    [{"name": "New Name", "slug": "new", "vendor": None,
                      "license": None, "context_window": None, "source_url": None,
                      "rank": 1, "score": 60, "score_ci": None, "votes": None,
                      "price_in": None, "price_out": None, "currency": "USD"}],
                    "2026-01-02T00:00:00+00:00",
                )
                with db.get_conn() as conn:
                    slugs = {row["slug"] for row in conn.execute("SELECT slug FROM models")}
                self.assertNotIn("old", slugs)
                self.assertIn("new-name", slugs)
            finally:
                db.DB_PATH, db.DATA_DIR = old_path, old_dir

    def test_aider_metric_configuration_and_honest_nulls(self):
        rows = parse_aider_polyglot(AIDER)
        self.assertEqual(len(rows), 3)
        self.assertEqual(rows[0]["score"], 80)
        self.assertEqual(rows[-1]["score"], 0)
        self.assertNotEqual(canonical_model_slug(rows[0]["name"], rows[0]["slug"]), canonical_model_slug(rows[1]["name"], rows[1]["slug"]))
        self.assertIn("high", rows[0]["name"])
        self.assertIsNone(rows[0]["price_in"])
        self.assertIsNone(rows[0]["price_out"])
        self.assertNotIn("release_date", rows[0])  # result date is not model release
        self.assertIsNone(rows[0]["license"])

    def test_aider_rejects_bad_shape_empty_duplicate_and_unsafe_yaml(self):
        for content in ["{}", "[]", AIDER + AIDER, "!!python/object/apply:os.system ['echo unsafe']"]:
            with self.assertRaises(Exception):
                parse_aider_polyglot(content)

    def test_evalplus_selects_exact_metric_preserves_ties_and_zero(self):
        human = parse_evalplus(EVALPLUS)
        mbpp = parse_evalplus(EVALPLUS, "mbpp+")
        self.assertEqual([row["score"] for row in human], [90, 90, 0])
        self.assertEqual([row["rank"] for row in human], [1, 2, 3])
        self.assertEqual([row["score"] for row in mbpp], [70, 0])
        self.assertIsNone(human[0]["license"])
        self.assertEqual(human[0]["source_url"], "https://example.com/model")
        for bad in [[], {}, {"model": {"pass@1": {"humaneval+": "95"}}}]:
            with self.assertRaises(ValueError):
                parse_evalplus(bad)
        with self.assertRaises(ValueError):
            parse_evalplus(EVALPLUS, "humaneval")

    def test_fetch_routes_to_official_data(self):
        with patch("app.scraper.fetch_html", new=AsyncMock(return_value=AIDER)) as html:
            rows = asyncio.run(fetch_board(BOARD_BY_SLUG["aider-polyglot"]))
        self.assertEqual(len(rows), 3)
        self.assertIn("Aider-AI/aider", html.call_args.args[1])
        with patch("app.scraper.fetch_json", new=AsyncMock(return_value=EVALPLUS)) as data:
            rows = asyncio.run(fetch_board(BOARD_BY_SLUG["evalplus-mbpp-plus"]))
        self.assertEqual(len(rows), 2)
        self.assertIn("evalplus.github.io", data.call_args.args[1])

    def test_new_sources_store_snapshot_and_baseline_restore(self):
        with tempfile.TemporaryDirectory() as tmp:
            old_path, old_dir = db.DB_PATH, db.DATA_DIR
            try:
                db.DATA_DIR = Path(tmp)
                db.DB_PATH = Path(tmp) / "sources.db"
                db.init_db()
                for slug, rows in [("aider-polyglot", parse_aider_polyglot(AIDER)),
                                   ("evalplus-humaneval-plus", parse_evalplus(EVALPLUS)),
                                   ("evalplus-mbpp-plus", parse_evalplus(EVALPLUS, "mbpp+"))]:
                    self.assertEqual(save_board_data(BOARD_BY_SLUG[slug], rows, "2026-10-19T04:00:00+00:00"), len(rows))
                snapshot = build_snapshot()
                self.assertEqual(
                    set(BOARD_BY_SLUG),
                    {board["slug"] for board in snapshot["boards"]},
                )
                for board in snapshot["boards"]:
                    if board["slug"] not in {
                        "aider-polyglot",
                        "evalplus-humaneval-plus",
                        "evalplus-mbpp-plus",
                    }:
                        continue
                    self.assertEqual(board["metric"]["unit"], "%")
                    self.assertTrue(board["metric"]["higherIsBetter"])
                    expected_version = BOARD_BY_SLUG[board["slug"]].get("release")
                    self.assertEqual(board["evaluation"]["version"], expected_version)
                    self.assertIsNone(board["evaluation"]["upstreamUpdatedAt"])
                    self.assertTrue(board["source"]["licenseUrl"])
                    self.assertEqual(len(snapshot["entriesByBoard"][board["slug"]]), board["model_count"])
                path = Path(tmp) / "baseline.json"
                path.write_text(json.dumps(snapshot), encoding="utf-8")
                db.DB_PATH = Path(tmp) / "restored.db"
                restore_baseline(path)
                restored = build_snapshot()
                self.assertEqual(restored["entriesByBoard"], snapshot["entriesByBoard"])
                self.assertEqual(restored["historyByBoard"], snapshot["historyByBoard"])
            finally:
                db.DB_PATH, db.DATA_DIR = old_path, old_dir


if __name__ == "__main__":
    unittest.main()
