import socket
import unittest
from unittest.mock import patch

from app.url_safety import UnsafeUrlError, public_http_url, validate_fetch_url


class PublishedUrlSafetyTests(unittest.TestCase):
    def test_published_urls_reject_non_public_or_credentialed_targets(self):
        unsafe = [
            "ftp://example.com/file",
            "javascript:alert(1)",
            "https://user:password@example.com/path",
            "https://example.com\\@evil.test/path",
            "https://example.com/bad path",
            "http://localhost/path",
            "http://app.localhost/path",
            "http://router.local/path",
            "http://127.0.0.1/path",
            "http://10.0.0.1/path",
            "http://169.254.169.254/latest/meta-data",
            "http://0.0.0.0/path",
            "http://224.0.0.1/path",
            "http://[::1]/path",
            "http://[fc00::1]/path",
            "http://[fe80::1]/path",
            "http://example.com:0/path",
        ]
        for value in unsafe:
            with self.subTest(value=value):
                self.assertIsNone(public_http_url(value))

    def test_published_urls_accept_public_http_and_https(self):
        self.assertEqual(
            public_http_url("https://example.com/path?q=1#result"),
            "https://example.com/path?q=1#result",
        )
        self.assertEqual(
            public_http_url("http://8.8.8.8:8080/model"),
            "http://8.8.8.8:8080/model",
        )
        self.assertIsNone(
            public_http_url("http://example.com/path", require_https=True)
        )


class FetchUrlSafetyTests(unittest.IsolatedAsyncioTestCase):
    async def test_fetch_rejects_every_private_dns_answer(self):
        answers = [
            (socket.AF_INET, socket.SOCK_STREAM, 6, "", ("93.184.216.34", 443)),
            (socket.AF_INET, socket.SOCK_STREAM, 6, "", ("10.0.0.8", 443)),
        ]
        with patch(
            "app.url_safety.socket.getaddrinfo",
            return_value=answers,
        ):
            with self.assertRaises(UnsafeUrlError):
                await validate_fetch_url("https://example.com/data")

    async def test_fetch_accepts_only_all_public_dns_answers(self):
        answers = [
            (socket.AF_INET, socket.SOCK_STREAM, 6, "", ("93.184.216.34", 443)),
            (socket.AF_INET, socket.SOCK_STREAM, 6, "", ("8.8.8.8", 443)),
        ]
        with patch(
            "app.url_safety.socket.getaddrinfo",
            return_value=answers,
        ):
            self.assertEqual(
                await validate_fetch_url("https://example.com/data"),
                "https://example.com/data",
            )

    async def test_fetch_rejects_unresolvable_host_and_private_literal(self):
        with patch(
            "app.url_safety.socket.getaddrinfo",
            side_effect=OSError("not found"),
        ):
            with self.assertRaises(UnsafeUrlError):
                await validate_fetch_url("https://does-not-resolve.example/data")
        with self.assertRaises(UnsafeUrlError):
            await validate_fetch_url("http://192.168.1.10/data")


if __name__ == "__main__":
    unittest.main()
