import csv
import asyncio
import json
import re
import unittest
from pathlib import Path
from unittest.mock import AsyncMock, patch

import httpx

from app.boards import BOARD_BY_SLUG
from app.scraper import (
    fetch_board,
    fetch_html,
    parse_aa_board,
    parse_arena_board,
    parse_livebench_board,
    parse_release_date,
    parse_swe_bench_board,
    slugify,
)
from app.url_safety import UnsafeUrlError

FIXTURES = Path(__file__).parent / "fixtures"


def load_livebench_fixtures():
    with (FIXTURES / "livebench_table.csv").open(encoding="utf-8", newline="") as f:
        table = list(csv.DictReader(f))
    with (FIXTURES / "livebench_cost.csv").open(encoding="utf-8", newline="") as f:
        costs = list(csv.DictReader(f))
    categories = json.loads((FIXTURES / "livebench_categories.json").read_text(encoding="utf-8"))
    return table, categories, costs


class ScraperRegressionTests(unittest.TestCase):
    @staticmethod
    def _run_with_transport(handler, operation):
        async def run():
            transport = httpx.MockTransport(handler)
            async with httpx.AsyncClient(
                transport=transport,
                follow_redirects=False,
            ) as client:
                return await operation(client)

        return asyncio.run(run())

    def test_redirect_to_private_network_is_rejected(self) -> None:
        requested = []

        def handler(request):
            requested.append(str(request.url))
            return httpx.Response(
                302,
                headers={"location": "http://127.0.0.1/private"},
            )

        with self.assertRaises(UnsafeUrlError):
            self._run_with_transport(
                handler,
                lambda client: fetch_html(client, "http://93.184.216.34/start"),
            )
        self.assertEqual(requested, ["http://93.184.216.34/start"])

    def test_https_to_http_downgrade_is_rejected(self) -> None:
        requested = []

        def handler(request):
            requested.append(str(request.url))
            return httpx.Response(
                302,
                headers={"location": "http://example.com/insecure"},
            )

        with self.assertRaisesRegex(UnsafeUrlError, "downgrade"):
            self._run_with_transport(
                handler,
                lambda client: fetch_html(client, "https://93.184.216.34/start"),
            )
        self.assertEqual(requested, ["https://93.184.216.34/start"])

    def test_response_body_is_streamed_with_a_hard_byte_limit(self) -> None:
        def handler(request):
            return httpx.Response(200, content=b"123456789")

        with self.assertRaisesRegex(ValueError, "byte limit"):
            self._run_with_transport(
                handler,
                lambda client: fetch_html(
                    client,
                    "http://93.184.216.34/large",
                    max_bytes=8,
                ),
            )

    def test_fixed_4xx_is_not_retried_but_5xx_is_retried(self) -> None:
        not_found_calls = []

        def not_found(request):
            not_found_calls.append(request)
            return httpx.Response(404)

        with self.assertRaises(httpx.HTTPStatusError):
            self._run_with_transport(
                not_found,
                lambda client: fetch_html(
                    client,
                    "http://93.184.216.34/missing",
                ),
            )
        self.assertEqual(len(not_found_calls), 1)

        server_error_calls = []

        def server_error(request):
            server_error_calls.append(request)
            return httpx.Response(500)

        async def operation(client):
            with patch("app.scraper.MAX_RETRIES", 1), patch(
                "app.scraper.asyncio.sleep",
                new=AsyncMock(),
            ):
                return await fetch_html(
                    client,
                    "http://93.184.216.34/error",
                )

        with self.assertRaises(RuntimeError):
            self._run_with_transport(server_error, operation)
        self.assertEqual(len(server_error_calls), 2)

    def test_slugify_keeps_model_plus_variants_distinct(self) -> None:
        self.assertEqual(slugify("Command R"), "command-r")
        self.assertEqual(slugify("Command R+"), "command-r-plus")

    def test_release_date_from_json_ld(self) -> None:
        html = """
        <html><body>
        <script type="application/ld+json">
        {"@type":"Product","name":"GPT-X","releaseDate":"2025-08-07"}
        </script>
        </body></html>
        """
        self.assertEqual(parse_release_date(html), "2025-08-07")
        self.assertIsNone(parse_release_date('<script type="application/ld+json">{}</script>'))

    def test_aa_board_fixture(self) -> None:
        html = (FIXTURES / "aa_overall.html").read_text(encoding="utf-8")
        rows = parse_aa_board(html)

        self.assertGreater(len(rows), 50)
        self.assertEqual(rows[0]["rank"], 1)
        self.assertTrue(all(row["name"] for row in rows))
        self.assertTrue(all(row["vendor"] for row in rows))
        self.assertTrue(all(row["score"] is not None for row in rows))
        self.assertTrue(all(row["source_url"].startswith("https://modelsage.cn/model/") for row in rows))
        self.assertEqual([row["rank"] for row in rows], list(range(1, len(rows) + 1)))

    def test_aa_board_chinese_headers_and_strict_rows(self) -> None:
        html = """
        <table>
          <thead><tr>
            <th>排名</th><th>模型</th><th>厂商</th><th>得分</th>
            <th>输入</th><th>输出</th><th>性价比</th>
          </tr></thead>
          <tbody>
            <tr>
              <td>1</td>
              <td><a href="/model/example-model"><span class="font-semibold">Example Model</span></a></td>
              <td>Example Lab</td><td>100.0</td><td>¥2.5</td><td>¥10</td><td>1.2</td>
            </tr>
          </tbody>
        </table>
        """
        rows = parse_aa_board(html)

        self.assertEqual(len(rows), 1)
        self.assertEqual(rows[0]["name"], "Example Model")
        self.assertEqual(rows[0]["vendor"], "Example Lab")
        self.assertEqual(rows[0]["rank"], 1)
        self.assertEqual(rows[0]["score"], 100.0)
        self.assertEqual(rows[0]["price_in"], 2.5)
        self.assertEqual(rows[0]["price_out"], 10.0)

        invalid_rows = [
            html.replace("<td>100.0</td>", "<td>not-a-score</td>"),
            html.replace("<td>1</td>", "<td>not-a-rank</td>"),
            html.replace('<a href="/model/example-model">', '<a href="/models/example-model">'),
            html.replace(">排名</th>", ">Position</th>"),
            html.replace("<tbody>", "<tbody><tr><td>broken</td></tr>"),
        ]
        for changed in invalid_rows:
            with self.subTest():
                with self.assertRaises(ValueError):
                    parse_aa_board(changed)

    def test_arena_board_fixture(self) -> None:
        html = (FIXTURES / "arena_text.html").read_text(encoding="utf-8")
        rows = parse_arena_board(html)

        self.assertGreater(len(rows), 50)
        self.assertEqual(rows[0]["rank"], 1)
        self.assertTrue(all(row["name"] for row in rows))
        self.assertTrue(all(row["score"] is not None for row in rows))
        self.assertTrue(all(row["currency"] == "USD" for row in rows))
        self.assertTrue(all(row["license"] for row in rows))
        self.assertTrue(
            all(
                row["price_in"] is None or row["price_in"] >= 0
                for row in rows
            )
        )
        self.assertEqual([row["rank"] for row in rows], list(range(1, len(rows) + 1)))

    def test_price_and_votes_are_numeric(self) -> None:
        html = (FIXTURES / "arena_text.html").read_text(encoding="utf-8")
        rows = parse_arena_board(html)
        priced = [row for row in rows if row["price_in"] is not None and row["price_out"] is not None]
        voted = [row for row in rows if row["votes"] is not None]

        self.assertGreater(len(priced), 10)
        self.assertGreater(len(voted), 10)
        self.assertTrue(all(row["price_out"] >= row["price_in"] for row in priced))
        self.assertTrue(all(re.fullmatch(r"\d+", str(row["votes"])) for row in voted))

    def test_livebench_overall(self) -> None:
        table, categories, costs = load_livebench_fixtures()
        rows = parse_livebench_board(table, categories, costs, "*")

        self.assertGreater(len(rows), 50)
        self.assertTrue(all(row["score"] is not None for row in rows))
        self.assertEqual([row["rank"] for row in rows], list(range(1, len(rows) + 1)))
        self.assertGreaterEqual(rows[0]["score"], rows[-1]["score"])
        self.assertIn(rows[0]["vendor"], {"Anthropic", "OpenAI", "Google DeepMind", "DeepSeek"})
        priced = [row for row in rows if row["price_in"] is not None and row["price_out"] is not None]
        self.assertGreater(len(priced), 20)
        self.assertTrue(all(row["currency"] == "USD" for row in rows))

    def test_livebench_coding_uses_one_category(self) -> None:
        table, categories, costs = load_livebench_fixtures()
        overall = parse_livebench_board(table, categories, costs, "*")
        coding = parse_livebench_board(table, categories, costs, "Coding")

        self.assertEqual(len(overall), len(coding))
        self.assertNotEqual(coding[0]["score"], overall[0]["score"])

    def test_livebench_cost_file_is_optional(self) -> None:
        table, categories, _ = load_livebench_fixtures()
        rows = parse_livebench_board(table, categories, None, "*")

        self.assertGreater(len(rows), 50)
        self.assertIsNone(rows[0]["price_in"])
        self.assertIsNone(rows[0]["price_out"])

    def test_livebench_fetch_uses_versioned_v1_assets(self) -> None:
        table, categories, costs = load_livebench_fixtures()
        with patch(
            "app.scraper.fetch_csv",
            new=AsyncMock(side_effect=[table, costs]),
        ) as fetch_csv, patch(
            "app.scraper.fetch_json",
            new=AsyncMock(return_value=categories),
        ):
            rows = asyncio.run(fetch_board(BOARD_BY_SLUG["livebench-overall"]))

        self.assertGreater(len(rows), 50)
        urls = [call.args[1] for call in fetch_csv.call_args_list]
        self.assertEqual(
            urls,
            [
                "https://livebench.ai/v1/table_2026_06_25.csv",
                "https://livebench.ai/v1/cost_2026_06_25.csv",
            ],
        )

    def test_livebench_v1_assets_are_shared_only_within_refresh_cache(self) -> None:
        table, categories, costs = load_livebench_fixtures()
        cache = {}
        with patch("app.scraper.fetch_csv", new=AsyncMock(side_effect=[table, costs, table, costs])), \
             patch("app.scraper.fetch_json", new=AsyncMock(return_value=categories)) as fetch_json:
            overall = asyncio.run(fetch_board(BOARD_BY_SLUG["livebench-overall"], fetch_cache=cache))
            coding = asyncio.run(fetch_board(BOARD_BY_SLUG["livebench-coding"], fetch_cache=cache))
            asyncio.run(fetch_board(BOARD_BY_SLUG["livebench-overall"], fetch_cache={}))

        self.assertEqual(fetch_json.await_count, 2)
        self.assertEqual(len(overall.rows), len(coding.rows))
        self.assertNotEqual(overall.rows[0]["score"], coding.rows[0]["score"])

    def test_swe_bench_assets_are_shared_within_refresh_cache(self) -> None:
        data = json.loads((FIXTURES / "swebench_leaderboards.json").read_text(encoding="utf-8"))
        cache = {}
        with patch("app.scraper.fetch_json", new=AsyncMock(return_value=data)) as fetch_json:
            verified = asyncio.run(fetch_board(BOARD_BY_SLUG["swe-bench-verified"], fetch_cache=cache))
            multilingual = asyncio.run(fetch_board(BOARD_BY_SLUG["swe-bench-multilingual"], fetch_cache=cache))

        self.assertEqual(fetch_json.await_count, 1)
        self.assertTrue(verified.rows)
        self.assertTrue(multilingual.rows)
        self.assertNotEqual(verified.rows[0]["slug"], multilingual.rows[0]["slug"])

    def test_evalplus_assets_are_shared_but_categories_remain_separate(self) -> None:
        data = {"Model A": {"pass@1": {"humaneval+": 80, "mbpp+": 60}}}
        cache = {}
        with patch("app.scraper.fetch_json", new=AsyncMock(return_value=data)) as fetch_json:
            humaneval = asyncio.run(fetch_board(BOARD_BY_SLUG["evalplus-humaneval-plus"], fetch_cache=cache))
            mbpp = asyncio.run(fetch_board(BOARD_BY_SLUG["evalplus-mbpp-plus"], fetch_cache=cache))

        self.assertEqual(fetch_json.await_count, 1)
        self.assertEqual(humaneval.rows[0]["score"], 80)
        self.assertEqual(mbpp.rows[0]["score"], 60)

    def test_swe_bench_verified(self) -> None:
        data = json.loads((FIXTURES / "swebench_leaderboards.json").read_text(encoding="utf-8"))
        rows = parse_swe_bench_board(data, "Verified")

        self.assertGreater(len(rows), 100)
        self.assertEqual(rows[0]["rank"], 1)
        self.assertGreater(len([row for row in rows if row["vendor"]]), 100)
        self.assertTrue(all(row["score"] is not None for row in rows))
        self.assertTrue(all(row["license"] in {"open", "proprietary"} for row in rows))
        self.assertEqual([row["rank"] for row in rows], list(range(1, len(rows) + 1)))


if __name__ == "__main__":
    unittest.main()
