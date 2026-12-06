import asyncio
import unittest
from unittest.mock import AsyncMock, patch

from app.boards import BOARD_BY_SLUG, source_id_for_board
from app.public_sources import parse_benchleader, parse_benchlm, parse_benchlm_models
from app.scraper import fetch_board


def benchlm_payload(score=93.2, category_score=91.0, ranking_eligible=True, license_="CC BY-NC 4.0"):
    item = {
        "rank": 1,
        "slug": "example-model",
        "canonicalModelKey": "example-model",
        "model": "Example Model",
        "creator": "Example Lab",
        "sourceType": "Open Weight",
        "contextWindow": "128K",
        "displayScore": score,
        "rankingEligible": ranking_eligible,
        "url": "https://benchlm.ai/models/example-model",
        "category": None,
    }
    category = {
        **item,
        "displayScore": category_score,
        "category": "coding",
        "categoryLabel": "Coding",
    }
    return {
        "schemaVersion": "1.0",
        "license": license_,
        "rankingMode": "bench-align-v5",
        "sourceLastUpdated": "December 3, 2026",
        "items": [item],
        "categories": {
            "agentic": [{**category, "category": "agentic"}],
            "coding": [category],
            "reasoning": [{**category, "category": "reasoning"}],
            "multimodalGrounded": [{**category, "category": "multimodalGrounded"}],
            "knowledge": [{**category, "category": "knowledge"}],
            "multilingual": [{**category, "category": "multilingual"}],
            "instructionFollowing": [{**category, "category": "instructionFollowing"}],
            "math": [{**category, "category": "math"}],
        },
    }


def benchlm_models_payload(release_date="2026-11-09"):
    return {
        "schemaVersion": "1.0",
        "license": "CC BY-NC 4.0",
        "items": [{
            "slug": "example-model",
            "canonicalModelKey": "example-model",
            "model": "Example Model",
            "creator": "Example Lab",
            "sourceType": "Open Weight",
            "contextWindow": "256K",
            "releaseDate": release_date,
            "url": "https://benchlm.ai/models/example-model",
        }],
    }


def benchleader_html():
    return """
    <table>
      <thead><tr>
        <th>#</th><th>Model</th><th>Index &#8595;</th><th>Price $/M</th>
        <th>Speed tok/s</th><th>First answer</th><th>Context</th>
        <th>Released &#8597;</th><th>Last measured &#8597;</th>
      </tr></thead>
      <tbody>
        <tr>
          <td>1</td>
          <td>
            <a href="/models/claude-fable-5-2#max"><span class="font-medium">Claude Fable 5.2</span></a>
            <a class="effort" href="/models/claude-fable-5-2#max">max</a>
            <span class="ml-2 hidden">Anthropic</span>
          </td>
          <td>70.6 <span>±3</span></td>
          <td>$16.00</td><td>108</td><td>203 s</td><td>1M</td>
          <td>2026-11-09</td><td>2026-12-03</td>
        </tr>
      </tbody>
    </table>
    """


class BenchSourceParserTests(unittest.TestCase):
    def test_benchlm_parses_json_overall_and_categories_with_provenance(self):
        boards, version, updated = parse_benchlm(benchlm_payload())

        self.assertEqual(version, "bench-align-v5")
        self.assertEqual(updated, "2026-12-03")
        self.assertEqual(len(boards), 9)
        self.assertEqual(boards["overall"][0]["rank"], 1)
        self.assertEqual(boards["overall"][0]["score"], 93.2)
        self.assertEqual(boards["coding"][0]["score"], 91.0)
        self.assertEqual(boards["overall"][0]["license"], "open")
        self.assertEqual(
            boards["overall"][0]["source_url"],
            "https://benchlm.ai/models/example-model",
        )

    def test_benchlm_models_supply_release_date_and_evidence_only(self):
        metadata = parse_benchlm_models(benchlm_models_payload())
        self.assertEqual(metadata["example-model"]["release_date"], "2026-11-09")
        self.assertEqual(
            metadata["example-model"]["release_date_source_url"],
            "https://benchlm.ai/models/example-model",
        )

    def test_benchlm_rejects_impossible_calendar_dates(self):
        metadata = parse_benchlm_models(
            benchlm_models_payload(release_date="2026-02-30")
        )
        self.assertIsNone(metadata["example-model"]["release_date"])
        self.assertIsNone(
            metadata["example-model"]["release_date_source_url"]
        )

        boards, _, _ = parse_benchlm(benchlm_payload(), benchlm_models_payload())
        self.assertEqual(boards["overall"][0]["release_date"], "2026-11-09")
        self.assertEqual(
            boards["overall"][0]["release_date_source_url"],
            "https://benchlm.ai/models/example-model",
        )

    def test_benchleader_keeps_configuration_dates_and_rejects_fake_prices(self):
        rows, updated = parse_benchleader(benchleader_html())
        self.assertEqual(updated, "2026-12-03")
        self.assertEqual(len(rows), 1)
        self.assertEqual(rows[0]["name"], "Claude Fable 5.2 (max)")
        self.assertEqual(rows[0]["vendor"], "Anthropic")
        self.assertEqual(rows[0]["score"], 70.6)
        self.assertEqual(rows[0]["score_ci"], 3.0)
        self.assertEqual(rows[0]["release_date"], "2026-11-09")
        self.assertEqual(rows[0]["release_date_source_url"], "https://www.benchleader.com/models/claude-fable-5-2#max")
        self.assertIsNone(rows[0]["price_in"])
        self.assertIsNone(rows[0]["price_out"])

    def test_benchlm_rejects_license_changes_and_drops_ineligible_rows(self):
        with self.assertRaises(ValueError):
            parse_benchlm(benchlm_payload(license_="unknown"))
        with self.assertRaises(ValueError):
            parse_benchlm(benchlm_payload(ranking_eligible=False))
        with self.assertRaises(ValueError):
            parse_benchlm(benchlm_payload(score=101))

    def test_fetch_routes_to_json_and_shares_one_download(self):
        payload = benchlm_payload()
        with patch(
            "app.scraper.fetch_json",
            new=AsyncMock(return_value=payload),
        ) as fetch:
            cache = {}
            overall = asyncio.run(
                fetch_board(BOARD_BY_SLUG["benchlm-overall"], fetch_cache=cache)
            )
            coding = asyncio.run(
                fetch_board(BOARD_BY_SLUG["benchlm-coding"], fetch_cache=cache)
            )
        self.assertEqual(fetch.await_count, 2)
        self.assertEqual(
            [call.args[1] for call in fetch.call_args_list],
            [
                "https://benchlm.ai/data/leaderboard.json",
                "https://benchlm.ai/data/models.json",
            ],
        )
        self.assertEqual(overall.evaluation_version, "bench-align-v5")
        self.assertEqual(overall.upstream_updated_at, "2026-12-03")
        self.assertEqual(coding.rows[0]["score"], 91.0)

    def test_supplied_ranking_sources_have_transparent_identity(self):
        expected = {
            "overall": "artificial-analysis",
            "arena-text": "arena",
            "benchlm-overall": "benchlm",
            "benchleader-index": "benchleader",
            "livebench-v2-overall": "livebench",
            "openrouter-weekly-usage": "openrouter",
        }
        self.assertEqual(
            {slug: source_id_for_board(BOARD_BY_SLUG[slug]) for slug in expected},
            expected,
        )
        self.assertEqual(BOARD_BY_SLUG["overall"]["retrieval_via"], "ModelSage")
        self.assertEqual(BOARD_BY_SLUG["arena-text"]["retrieval_via"], "ModelSage")


if __name__ == "__main__":
    unittest.main()
