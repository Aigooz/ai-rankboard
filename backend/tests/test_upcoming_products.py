import tempfile
import unittest
from datetime import datetime, timedelta, timezone
from pathlib import Path

from app import db
from app.upcoming_products import (
    UPCOMING_SOURCES,
    _dedupe_signals,
    build_upcoming_snapshot,
    parse_upcoming_feed,
    save_upcoming_collection,
)


OFFICIAL = UPCOMING_SOURCES[0]
MEDIA = next(item for item in UPCOMING_SOURCES if item["id"] == "9to5mac")


class UpcomingProductTests(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.original_db_path = db.DB_PATH
        self.original_data_dir = db.DATA_DIR
        db.DATA_DIR = Path(self.tmp.name)
        db.DB_PATH = db.DATA_DIR / "upcoming.db"
        db.init_db()
        self.now = datetime(2026, 11, 28, 12, 0, tzinfo=timezone.utc)

    def tearDown(self):
        db.DB_PATH, db.DATA_DIR = self.original_db_path, self.original_data_dir
        self.tmp.cleanup()

    def test_official_rss_teaser_is_attributed_and_keeps_expected_window(self):
        payload = """<?xml version="1.0"?>
        <rss><channel><item>
          <title>Apple teases iPhone 18 Pro event for September 2026</title>
          <link>https://www.apple.com/newsroom/2026/11/iphone-event/?utm_source=rss</link>
          <pubDate>Sat, 28 Nov 2026 08:00:00 +0000</pubDate>
          <description><![CDATA[An early look at the next phone.]]></description>
        </item></channel></rss>"""
        signals = parse_upcoming_feed(payload, OFFICIAL, fetched_at=self.now)
        self.assertEqual(len(signals), 1)
        signal = signals[0]
        self.assertEqual(signal["evidenceLevel"], "teased")
        self.assertEqual(signal["brand"], "Apple")
        self.assertIn("iPhone 18", signal["productHint"])
        self.assertEqual(signal["expectedWindow"], "September 2026")
        self.assertEqual(signal["sourceTier"], "S0")
        self.assertNotIn("utm_source", signal["url"])

    def test_media_rumor_is_kept_but_reviews_and_stale_rumors_are_rejected(self):
        payload = """<?xml version="1.0"?>
        <rss><channel>
          <item>
            <title>Galaxy S27 Ultra leak points to Snapdragon launch</title>
            <link>https://9to5mac.example/galaxy-rumor</link>
            <pubDate>Sat, 28 Nov 2026 07:00:00 +0000</pubDate>
          </item>
          <item>
            <title>Galaxy S27 Ultra review</title>
            <link>https://9to5mac.example/galaxy-review</link>
            <pubDate>Sat, 28 Nov 2026 06:00:00 +0000</pubDate>
          </item>
          <item>
            <title>Pixel 11 Pro leak from last month</title>
            <link>https://9to5mac.example/old-pixel</link>
            <pubDate>Mon, 05 Oct 2026 06:00:00 +0000</pubDate>
          </item>
          <item>
            <title>Galaxy S23 FE gets another update that owners are waiting for</title>
            <link>https://9to5mac.example/galaxy-update</link>
            <pubDate>Sat, 28 Nov 2026 05:00:00 +0000</pubDate>
          </item>
          <item>
            <title>If Samsung kills the Galaxy Z Flip 9, AI could bring it back</title>
            <link>https://9to5mac.example/flip-hypothetical</link>
            <pubDate>Sat, 28 Nov 2026 04:00:00 +0000</pubDate>
          </item>
          <item>
            <title>Galaxy A38 could use a new MediaTek chip</title>
            <link>https://9to5mac.example/galaxy-a38</link>
            <pubDate>Sat, 28 Nov 2026 03:00:00 +0000</pubDate>
          </item>
        </channel></rss>"""
        signals = parse_upcoming_feed(payload, MEDIA, fetched_at=self.now)
        self.assertEqual(len(signals), 2)
        self.assertEqual(
            {signal["productHint"] for signal in signals},
            {"Galaxy S27 Ultra", "Galaxy A38"},
        )
        self.assertTrue(all(signal["evidenceLevel"] == "rumor" for signal in signals))

    def test_atom_links_and_invalid_feed_are_handled(self):
        payload = """<?xml version="1.0"?>
        <feed xmlns="http://www.w3.org/2005/Atom"><entry>
          <title>Qualcomm announces next Snapdragon chipset</title>
          <link rel="alternate" href="https://example.com/snapdragon-next"/>
          <updated>2026-11-28T09:00:00Z</updated>
        </entry></feed>"""
        signals = parse_upcoming_feed(payload, OFFICIAL, fetched_at=self.now)
        self.assertEqual(len(signals), 1)
        self.assertEqual(signals[0]["url"], "https://example.com/snapdragon-next")
        self.assertEqual(
            parse_upcoming_feed("<rss><broken>", OFFICIAL, fetched_at=self.now),
            [],
        )

    def test_official_samsung_and_mediatek_launch_terms_are_detected(self):
        samsung = next(item for item in UPCOMING_SOURCES if item["id"] == "samsung-newsroom")
        mediatek = next(item for item in UPCOMING_SOURCES if item["id"] == "mediatek-newsroom")
        samsung_feed = """<rss><channel><item>
          <title>Samsung teases Galaxy Z Fold 8 Unpacked experience</title>
          <link>https://news.samsung.com/global/galaxy-z-fold-8-teaser</link>
          <pubDate>Sat, 28 Nov 2026 09:00:00 +0000</pubDate>
        </item></channel></rss>"""
        mediatek_feed = """<rss><channel><item>
          <title>MediaTek announces Dimensity 9600 for next-generation phones</title>
          <link>https://www.mediatek.com/press-room/dimensity-9600</link>
          <pubDate>Sat, 28 Nov 2026 08:00:00 +0000</pubDate>
        </item></channel></rss>"""
        samsung_signals = parse_upcoming_feed(
            samsung_feed,
            samsung,
            fetched_at=self.now,
        )
        mediatek_signals = parse_upcoming_feed(
            mediatek_feed,
            mediatek,
            fetched_at=self.now,
        )
        self.assertEqual(samsung_signals[0]["productHint"], "Galaxy Z Fold 8")
        self.assertEqual(samsung_signals[0]["evidenceLevel"], "teased")
        self.assertEqual(mediatek_signals[0]["brand"], "MediaTek")
        self.assertEqual(mediatek_signals[0]["category"], "chip")
        self.assertEqual(mediatek_signals[0]["evidenceLevel"], "announced")

    def test_persisted_signals_mark_stale_source_and_expire_old_evidence(self):
        signal = {
            "id": "signal-1",
            "sourceId": "9to5mac",
            "sourceName": "9to5Mac",
            "sourceUrl": "https://9to5mac.com/",
            "sourceKind": "news_media",
            "sourceTier": "S2",
            "title": "iPhone 18 report",
            "url": "https://9to5mac.com/iphone-18",
            "publishedAt": (
                self.now - timedelta(days=16)
            ).isoformat(timespec="seconds"),
            "fetchedAt": (
                self.now - timedelta(days=1)
            ).isoformat(timespec="seconds"),
            "evidenceLevel": "rumor",
            "brand": "Apple",
            "productHint": "iPhone 18",
            "category": "phone",
            "expectedWindow": None,
            "expiresAt": (
                self.now - timedelta(days=2)
            ).isoformat(timespec="seconds"),
        }
        collection = {
            "generatedAt": self.now.isoformat(timespec="seconds"),
            "sources": [{
                "id": "9to5mac",
                "name": "9to5Mac",
                "url": "https://9to5mac.com/",
                "feedUrl": "https://9to5mac.com/feed/",
                "kind": "news_media",
                "tier": "S2",
                "status": "error",
                "checkedAt": self.now.isoformat(timespec="seconds"),
                "lastSuccessAt": (
                    self.now - timedelta(hours=1)
                ).isoformat(timespec="seconds"),
                "itemCount": 0,
                "error": "timeout",
            }],
            "signals": [signal],
        }
        self.assertEqual(save_upcoming_collection(collection), 1)
        snapshot = build_upcoming_snapshot(now=self.now)
        self.assertEqual(snapshot["status"], "stale")
        self.assertEqual(len(snapshot["signals"]), 1)
        self.assertEqual(snapshot["signals"][0]["freshness"], "stale")
        self.assertEqual(snapshot["sources"][0]["lastSuccessAt"], collection["sources"][0]["lastSuccessAt"])

    def test_persisted_signals_dedupe_same_product_and_prefer_official_source(self):
        now = self.now.isoformat(timespec="seconds")
        common = {
            "sourceUrl": "https://example.com/",
            "sourceKind": "news_media",
            "brand": "Samsung",
            "productHint": "Galaxy S27 Ultra",
            "category": "phone",
            "expectedWindow": None,
            "expiresAt": (self.now + timedelta(days=10)).isoformat(timespec="seconds"),
        }
        collection = {
            "generatedAt": now,
            "sources": [],
            "signals": [
                {
                    **common,
                    "id": "media-signal",
                    "sourceId": "gsmarena",
                    "sourceName": "GSMArena",
                    "sourceTier": "S2",
                    "title": "Galaxy S27 Ultra camera leak",
                    "url": "https://example.com/media",
                    "publishedAt": now,
                    "fetchedAt": now,
                    "evidenceLevel": "rumor",
                },
                {
                    **common,
                    "id": "official-signal",
                    "sourceId": "samsung-newsroom",
                    "sourceName": "Samsung Newsroom",
                    "sourceTier": "S0",
                    "title": "Samsung announces Galaxy S27 Ultra event",
                    "url": "https://example.com/official",
                    "publishedAt": (
                        self.now - timedelta(hours=2)
                    ).isoformat(timespec="seconds"),
                    "fetchedAt": now,
                    "evidenceLevel": "announced",
                },
            ],
        }
        save_upcoming_collection(collection)
        snapshot = build_upcoming_snapshot(now=self.now)
        self.assertEqual(len(snapshot["signals"]), 1)
        self.assertEqual(snapshot["signals"][0]["id"], "official-signal")

    def test_dedupe_prefers_stronger_evidence_then_official_tier(self):
        base = {
            "brand": "Samsung",
            "productHint": "Galaxy S27 Ultra",
            "category": "phone",
        }
        signals = [
            {
                **base,
                "id": "official-rumor",
                "sourceTier": "S0",
                "evidenceLevel": "rumor",
                "expectedWindow": None,
                "publishedAt": self.now.isoformat(timespec="seconds"),
            },
            {
                **base,
                "id": "media-reported",
                "sourceTier": "S2",
                "evidenceLevel": "reported",
                "expectedWindow": None,
                "publishedAt": (
                    self.now - timedelta(hours=1)
                ).isoformat(timespec="seconds"),
            },
        ]
        self.assertEqual(_dedupe_signals(signals)[0]["id"], "media-reported")

        signals[0]["evidenceLevel"] = "reported"
        signals[0]["expectedWindow"] = "February 2027"
        self.assertEqual(_dedupe_signals(signals)[0]["id"], "official-rumor")

    def test_empty_database_is_unavailable_without_fake_freshness(self):
        snapshot = build_upcoming_snapshot(now=self.now)
        self.assertEqual(snapshot["status"], "unavailable")
        self.assertEqual(snapshot["signals"], [])
        self.assertEqual(snapshot["sources"], [])
        self.assertFalse(snapshot["policy"]["specsFromSignals"])
        self.assertFalse(snapshot["policy"]["releaseDatesInferred"])
        self.assertTrue(snapshot["policy"]["attributionRequired"])


if __name__ == "__main__":
    unittest.main()
