import copy
import json
import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch

from app import db
from app.hardware_catalog import (
    HARDWARE_VERSION,
    HARDWARE_SOURCES,
    OFFERS,
    PRODUCTS,
    REVIEWS,
    SPEC_CLAIMS,
    _safe_https_url,
    build_hardware_snapshot,
    resolve_spec_claims,
    validate_catalog,
)
from app.store import sync_hardware_catalog


class HardwareCatalogTests(unittest.TestCase):
    def resolved_spec(self, product_slug: str, field_key: str) -> dict:
        snapshot = build_hardware_snapshot()
        spec = snapshot["resolvedSpecsByProduct"][product_slug].get(field_key)
        self.assertIsNotNone(spec, f"{product_slug}/{field_key} missing")
        self.assertEqual(spec["status"], "verified")
        return spec

    def test_catalog_has_expected_curated_coverage_and_link_only_retail(self):
        snapshot = build_hardware_snapshot()
        phones = [item for item in products(snapshot) if item["kind"] == "phone"]
        chips = [item for item in products(snapshot) if item["kind"] == "chip"]

        self.assertEqual(len(phones), 8)
        self.assertEqual(len(chips), 3)
        self.assertEqual(len(snapshot["offers"]), 16)
        self.assertEqual(len(snapshot["reviews"]), 4)
        self.assertTrue(all(offer["price"] is None for offer in snapshot["offers"]))
        self.assertEqual(
            {offer["channel_id"] for offer in snapshot["offers"]},
            {"jd", "taobao"},
        )
        self.assertEqual(
            {review["source_id"] for review in snapshot["reviews"]},
            {"antutu", "dxomark", "socpk", "geekerwan"},
        )
        self.assertTrue(all(
            source["collection_mode"] in {"curated", "link_only"}
            for source in snapshot["sources"]
        ))
        self.assertEqual(snapshot["dataStatus"]["status"], "curated")
        self.assertEqual(snapshot["dataStatus"]["products"], 11)
        self.assertEqual(snapshot["dataStatus"]["officialSources"], 9)
        self.assertEqual(snapshot["dataStatus"]["linkOnlySources"], 6)
        self.assertEqual(snapshot["version"], HARDWARE_VERSION)
        self.assertGreaterEqual(snapshot["version"], 2)

    def test_retail_and_independent_sources_stay_link_only(self):
        snapshot = build_hardware_snapshot()
        sources = {source["id"]: source for source in snapshot["sources"]}
        for source_id in ("jd", "taobao", "antutu", "dxomark", "socpk", "geekerwan"):
            self.assertEqual(sources[source_id]["collection_mode"], "link_only")
        for offer in snapshot["offers"]:
            self.assertIsNone(offer["price"])
            self.assertTrue(offer["url"].startswith("https://"))
        for review in snapshot["reviews"]:
            self.assertEqual(review["collection_mode"], "link_only")
            self.assertIsNone(review["score"])

    def test_expanded_official_fields_are_attributed_and_resolved(self):
        expected = {
            ("iphone-17-pro", "gpu_cores"): (6, "核"),
            ("iphone-17-pro", "battery_life"): (31, "小时"),
            ("huawei-mate70", "battery_rated"): (5200, "mAh"),
            ("huawei-mate70", "starflash"): ("支持，星闪 E1.0", None),
            ("oppo-find-x9-pro", "charging_protocols"): (
                "80W 超级闪充 / 80W UFCS / 55W PPS / 11.7W PD",
                None,
            ),
            ("honor-magic8-pro", "wireless_reverse"): ("支持", None),
            ("xiaomi-17", "sim"): (
                "双 SIM（nano SIM + nano SIM / nano SIM + eSIM，依地区）",
                None,
            ),
        }
        for (product_slug, field_key), (value, unit) in expected.items():
            with self.subTest(product=product_slug, field=field_key):
                spec = self.resolved_spec(product_slug, field_key)
                self.assertEqual(spec["value"], value)
                self.assertEqual(spec["unit"], unit)
                self.assertTrue(spec["source_url"].startswith("https://"))
                self.assertEqual(spec["observed_at"], "2026-11-28")

    def test_device_specific_official_claims_regression(self):
        cases = [
            ("oppo-find-x9-pro", "water_resistance", "IP66 / IP68 / IP69"),
            ("honor-magic8-pro", "battery", 7200),
            ("honor-magic8-pro", "charging_power", 120),
            ("honor-magic8-pro", "wireless_charging", 80),
            ("honor-magic8-pro", "water_resistance", "IP68 / IP69 / IP69K"),
            ("honor-magic8-pro", "display_type", "OLED，120Hz LTPO 自适应刷新率"),
            ("mediatek-dimensity-9500", "gpu", "Flagship G1-Ultra GPU"),
            ("mediatek-dimensity-9500", "npu", "第三代双 NPU"),
            ("xiaomi-17", "display_type", "CrystalRes OLED"),
        ]
        for product_slug, field_key, value in cases:
            with self.subTest(product=product_slug, field=field_key):
                self.assertEqual(
                    self.resolved_spec(product_slug, field_key)["value"],
                    value,
                )

    def test_samsung_charging_claim_keeps_adapter_condition_in_label(self):
        spec = self.resolved_spec("samsung-galaxy-s26-ultra", "charging_power")
        self.assertEqual(spec["value"], 60)
        self.assertEqual(spec["unit"], "瓦")
        self.assertIn("适配器", spec["label"])
        self.assertNotEqual(spec["label"], "有线快充")

    def test_numeric_claims_are_not_conflicted_by_float_representation(self):
        base = copy.deepcopy(SPEC_CLAIMS[0])
        base.update({
            "product_slug": "iphone-17-pro",
            "field_key": "numeric_test",
            "label": "数值测试",
            "value": 40,
            "numeric_value": 40,
            "unit": "瓦",
        })
        equivalent = copy.deepcopy(base)
        equivalent["value"] = 40.0
        equivalent["source_id"] = "apple"
        equivalent["source_url"] = "https://support.apple.com/zh-cn/125090"
        resolved = resolve_spec_claims([base, equivalent])
        self.assertEqual(resolved["numeric_test"]["status"], "verified")
        self.assertEqual(resolved["numeric_test"]["value"], 40)

    def test_official_conflict_is_not_resolved_by_guessing(self):
        base = copy.deepcopy(SPEC_CLAIMS[0])
        base.update({
            "product_slug": "iphone-17-pro",
            "field_key": "display_size",
            "label": "显示屏尺寸",
            "value": 6.3,
            "numeric_value": 6.3,
            "unit": "英寸",
        })
        conflicting = copy.deepcopy(base)
        conflicting["value"] = 6.7
        conflicting["numeric_value"] = 6.7
        resolved = resolve_spec_claims([base, conflicting])
        self.assertEqual(resolved["display_size"]["status"], "conflicted")
        self.assertIsNone(resolved["display_size"]["value"])

    def test_third_party_claim_does_not_override_official_claim(self):
        official = copy.deepcopy(SPEC_CLAIMS[0])
        official.update({
            "product_slug": "iphone-17-pro",
            "field_key": "third_party_check",
            "label": "测试字段",
            "value": 1,
            "numeric_value": 1,
            "unit": "分",
            "source_tier": "S0",
            "verification": "official_page",
        })
        third_party = copy.deepcopy(official)
        third_party.update({
            "source_id": "dxomark",
            "source_url": "https://www.dxomark.com/",
            "source_tier": "S2",
            "verification": "third_party",
            "value": 999,
            "numeric_value": 999,
        })
        resolved = resolve_spec_claims([third_party, official])
        self.assertEqual(resolved["third_party_check"]["status"], "verified")
        self.assertEqual(resolved["third_party_check"]["value"], 1)

    def test_catalog_validation_rejects_insecure_and_credentialed_urls(self):
        self.assertFalse(_safe_https_url("http://example.com/specs"))
        self.assertFalse(_safe_https_url("https://user:pass@example.com/specs"))
        self.assertFalse(_safe_https_url("https://example.com/a b"))
        self.assertTrue(_safe_https_url("https://www.mi.com/global/product/xiaomi-17/specs/"))
        self.assertEqual(len(PRODUCTS), 11)
        self.assertEqual(len(HARDWARE_SOURCES), 15)
        self.assertEqual(len(OFFERS), 16)
        self.assertEqual(len(REVIEWS), 4)
        validate_catalog()

    def test_catalog_rejects_placeholder_claims_as_specs(self):
        placeholder = copy.deepcopy(SPEC_CLAIMS[0])
        placeholder.update({
            "product_slug": "iphone-17-pro",
            "field_key": "placeholder_test",
            "label": "测试字段",
            "value": "未提供具体容量",
            "numeric_value": None,
        })
        with patch("app.hardware_catalog.SPEC_CLAIMS", [*SPEC_CLAIMS, placeholder]):
            with self.assertRaisesRegex(ValueError, "placeholder claim value"):
                validate_catalog()

    def test_catalog_rejects_third_party_spec_claims(self):
        contaminated = copy.deepcopy(SPEC_CLAIMS[0])
        contaminated.update({
            "field_key": "third_party_spec",
            "source_id": "geekerwan",
            "source_url": "https://www.geekerwan.com/",
            "source_tier": "S2",
            "verification": "third_party",
        })
        with patch("app.hardware_catalog.SPEC_CLAIMS", [*SPEC_CLAIMS, contaminated]):
            with self.assertRaisesRegex(ValueError, "curated official source"):
                validate_catalog()

    def test_hardware_catalog_sync_writes_relations_without_foreign_key_failure(self):
        with tempfile.TemporaryDirectory() as tmp:
            original = db.DB_PATH, db.DATA_DIR
            try:
                db.DATA_DIR = Path(tmp)
                db.DB_PATH = db.DATA_DIR / "hardware.db"
                db.init_db()
                self.assertEqual(sync_hardware_catalog(), 11)
                with db.get_conn() as conn:
                    product_count = conn.execute(
                        "SELECT COUNT(*) FROM hardware_products"
                    ).fetchone()[0]
                    relation_count = conn.execute(
                        "SELECT COUNT(*) FROM hardware_relations WHERE relation='uses_soc'"
                    ).fetchone()[0]
                    offer_count = conn.execute(
                        "SELECT COUNT(*) FROM hardware_offers"
                    ).fetchone()[0]
                    modes = {
                        row[0] for row in conn.execute(
                            "SELECT collection_mode FROM hardware_sources"
                        )
                    }
                self.assertEqual(product_count, 11)
                self.assertEqual(relation_count, 7)
                self.assertEqual(offer_count, 16)
                self.assertEqual(modes, {"curated", "link_only"})
            finally:
                db.DB_PATH, db.DATA_DIR = original

    def test_snapshot_json_is_serializable(self):
        payload = json.dumps(build_hardware_snapshot(), ensure_ascii=False, allow_nan=False)
        self.assertIn("xiaomi-17-ultra", payload)
        self.assertIn('"price": null', payload)


def products(snapshot):
    return snapshot["products"]


if __name__ == "__main__":
    unittest.main()
