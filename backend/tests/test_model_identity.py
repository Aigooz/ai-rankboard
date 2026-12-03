import unittest
import tempfile
from pathlib import Path

from app import db
from app.model_identity import (
    audit_model_identity,
    canonical_slug,
    inherit_release_dates,
)
from app.snapshot import identity_audit


class ModelIdentityTests(unittest.TestCase):
    def test_claude_word_order_variants_join(self) -> None:
        self.assertEqual(
            canonical_slug("Claude 4.5 Sonnet (non-reasoning)"),
            canonical_slug("Claude Sonnet 4.5 (non-reasoning)"),
        )

    def test_reasoning_tiers_are_preserved(self) -> None:
        self.assertNotEqual(
            canonical_slug("GPT-5.2 Codex (xhigh)"),
            canonical_slug("GPT-5.2 Codex (non-reasoning)"),
        )
        self.assertEqual(canonical_slug("GPT-5.2 Codex (xhigh)"), "gpt-5-2-codex-xhigh")

    def test_fallback_text_is_removed(self) -> None:
        self.assertEqual(
            canonical_slug("Claude Opus 5.5 (high with fallback)"),
            canonical_slug("Claude Opus 5.5 (high)"),
        )

    def test_livebench_and_modelsage_variants_join(self) -> None:
        self.assertEqual(
            canonical_slug("Claude 4.5 Opus (high)"),
            canonical_slug("Claude Opus 4.5 (high with fallback)"),
        )

    def test_qwen_separator_variants_join_existing_slug_style(self) -> None:
        for name in ("Qwen 3 Max", "Qwen3 Max", "Qwen-3 Max"):
            self.assertEqual(canonical_slug(name), "qwen3-max")
        self.assertEqual(canonical_slug("Qwen 3.5 Plus"), "qwen3-5-plus")
        self.assertEqual(canonical_slug("Qwen3.5 Plus"), "qwen3-5-plus")
        self.assertEqual(canonical_slug("Qwen 4"), "qwen4")
        self.assertEqual(canonical_slug("Qwen4"), "qwen4")
        self.assertEqual(canonical_slug("Qwen-14B-Chat"), "qwen-14b-chat")

    def test_release_date_inherits_for_explicit_reasoning_configuration(self) -> None:
        models = {
            "qwen4-max": {
                "display_name": "Qwen4 Max",
                "release_date": "2026-11-16",
                "release_date_source_url": "https://example.com/qwen4-max",
            },
            "qwen4-max-xhigh": {
                "display_name": "Qwen4-Max (xHigh)",
                "release_date": None,
            },
        }

        inherited = inherit_release_dates(models)

        self.assertEqual(inherited["qwen4-max-xhigh"]["release_date"], "2026-11-16")
        self.assertEqual(
            inherited["qwen4-max-xhigh"]["source_url"],
            "https://example.com/qwen4-max",
        )

    def test_release_date_is_not_inherited_from_conflicting_evidence(self) -> None:
        models = {
            "qwen4-max": {
                "display_name": "Qwen4 Max",
                "release_date": "2026-11-16",
            },
            "qwen4-max-legacy": {
                "display_name": "Qwen4 Max",
                "release_date": "2026-10-01",
            },
            "qwen4-max-xhigh": {
                "display_name": "Qwen4-Max (xHigh)",
                "release_date": None,
            },
        }

        self.assertNotIn("qwen4-max-xhigh", inherit_release_dates(models))

    def test_release_date_is_not_inherited_without_configuration_suffix(self) -> None:
        models = {
            "qwen4-max": {
                "display_name": "Qwen4 Max",
                "release_date": "2026-11-16",
            },
            "qwen4-max-v2": {
                "display_name": "Qwen4 Max V2",
                "release_date": None,
            },
        }

        self.assertNotIn("qwen4-max-v2", inherit_release_dates(models))

    def test_upstream_collision_across_slugs_blocks_publication(self) -> None:
        audit = audit_model_identity([
            {"slug": "model-a", "source_id": "openrouter", "upstream_id": "vendor/model"},
            {"slug": "model-b", "source_id": "openrouter", "upstream_id": "vendor/model"},
        ])
        self.assertFalse(audit["ok"])
        self.assertIn(
            "upstream_id_collision",
            {conflict["code"] for conflict in audit["conflicts"]},
        )

    def test_same_upstream_id_from_different_sources_is_not_a_collision(self) -> None:
        audit = audit_model_identity([
            {"slug": "model-a", "source_id": "openrouter", "upstream_id": "vendor/model"},
            {"slug": "model-b", "source_id": "benchmark", "upstream_id": "vendor/model"},
        ])
        self.assertTrue(audit["ok"])

    def test_snapshot_audit_reads_complete_rows_including_catalog_provenance(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            old_path, old_dir = db.DB_PATH, db.DATA_DIR
            try:
                db.DATA_DIR = Path(tmp)
                db.DB_PATH = Path(tmp) / "identity.db"
                db.init_db()
                audit = identity_audit({
                    "models": {
                        "collapsed": {
                            "slug": "collapsed",
                            "source_id": "source",
                            "upstream_id": "vendor/a",
                        }
                    }
                })
                self.assertTrue(audit["ok"])
                with db.get_conn() as conn:
                    conn.execute(
                        """INSERT INTO models(slug,display_name,source_id,upstream_id,
                               first_seen_at,updated_at)
                           VALUES (?,?,?,?,?,?)""",
                        ("collapsed", "Collapsed", "source", "vendor/a",
                         "2026-01-01", "2026-01-01"),
                    )
                    conn.execute(
                        """INSERT INTO models(slug,display_name,source_id,upstream_id,
                               first_seen_at,updated_at)
                           VALUES (?,?,?,?,?,?)""",
                        ("complete", "Complete", "source", "vendor/a",
                         "2026-01-01", "2026-01-01"),
                    )
                audit = identity_audit({"models": {"collapsed": {"slug": "collapsed"}}})
                self.assertFalse(audit["ok"])
                self.assertIn(
                    "upstream_id_collision",
                    {conflict["code"] for conflict in audit["conflicts"]},
                )
            finally:
                db.DB_PATH, db.DATA_DIR = old_path, old_dir


if __name__ == "__main__":
    unittest.main()
