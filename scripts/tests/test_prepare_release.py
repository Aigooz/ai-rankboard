import hashlib
import importlib.util
import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch


SPEC = importlib.util.spec_from_file_location(
    "prepare_release", Path(__file__).resolve().parents[1] / "prepare_release.py"
)
release = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(release)


class ReleaseTests(unittest.TestCase):
    def setUp(self):
        self.gradle = "\n".join(
            [
                "val appVersionMajor = 0",
                "val appVersionMinor = 21",
                "val appVersionPatch = 0",
                "",
                "defaultConfig {",
                "    versionCode = appVersionCode",
                '    versionName = appVersionName',
                "}",
            ]
        )
        self.source = release.AppVersion(0, 21, 0)
        self.ios_project = "\n".join(
            [
                "settings:",
                "  base:",
                "    MARKETING_VERSION: 0.21.0",
                "    CURRENT_PROJECT_VERSION: 21000",
            ]
        )
        self.manifest = {
            "versionCode": 21000,
            "versionName": "0.21.0",
            "apkUrl": release.LEGACY_CHANNEL + "app-release.apk",
            "sha256": hashlib.sha256(b"apk").hexdigest().upper(),
            "sizeBytes": 3,
        }

    def test_source_version_and_formula(self):
        self.assertEqual(release.read_source_version(self.gradle), self.source)
        self.assertEqual(release.version_code(self.source), 21000)
        self.assertEqual(release.version_code(release.AppVersion(1, 2, 3)), 1_002_003)

    def test_ios_version_matches_android_semver_and_version_code(self):
        self.assertEqual(release.read_ios_version(self.ios_project), (self.source, 21000))
        release.validate_ios_version(self.ios_project, self.source)

    def test_ios_version_rejects_drift(self):
        cases = [
            self.ios_project.replace("MARKETING_VERSION: 0.21.0", "MARKETING_VERSION: 0.20.0"),
            self.ios_project.replace("CURRENT_PROJECT_VERSION: 21000", "CURRENT_PROJECT_VERSION: 84"),
            self.ios_project.replace("CURRENT_PROJECT_VERSION: 21000", "CURRENT_PROJECT_VERSION: 0"),
            self.ios_project + "\n    CURRENT_PROJECT_VERSION: 21001",
            "",
        ]
        for project in cases:
            with self.subTest(project=project), self.assertRaises(ValueError):
                release.validate_ios_version(project, self.source)

    def test_source_version_rejects_drift_or_invalid_components(self):
        cases = [
            self.gradle.replace("appVersionMinor = 21", "appVersionMinor = 1000"),
            self.gradle.replace("appVersionPatch = 0", "appVersionPatch = 1000"),
            self.gradle.replace("appVersionMajor = 0", "appVersionMajor = 2100"),
            self.gradle.replace("versionCode = appVersionCode", "versionCode = 21000"),
            self.gradle.replace("versionName = appVersionName", 'versionName = "0.21.0"'),
            self.gradle + "\nval appVersionMajor = 1",
            "",
        ]
        for gradle in cases:
            with self.subTest(gradle=gradle), self.assertRaises(ValueError):
                release.read_source_version(gradle)

    def test_semver_parser_is_strict(self):
        valid = ["0.21.0", "1.0.0", "2099.999.999"]
        invalid = ["v0.21.0", "0.021.0", "0.21", "0.21.0-beta", "0.21.00", "", None]
        for version in valid:
            with self.subTest(version=version):
                self.assertEqual(release.parse_version(version).name, version)
        for version in invalid:
            with self.subTest(version=version), self.assertRaises(ValueError):
                release.parse_version(version)

    def test_version_bumps_are_exact_and_reset_lower_components(self):
        valid = [("0.20.36", "0.21.0"), ("0.20.36", "0.20.37"), ("0.20.36", "1.0.0")]
        for previous, current in valid:
            with self.subTest(previous=previous, current=current):
                release.validate_version_bump(previous, current)
        invalid = [
            ("0.20.36", "0.20.36"),
            ("0.20.36", "0.20.35"),
            ("0.20.36", "0.21.1"),
            ("0.20.36", "0.22.0"),
            ("0.20.36", "1.1.0"),
            ("0.20.36", "0.20.38"),
        ]
        for previous, current in invalid:
            with self.subTest(previous=previous, current=current), self.assertRaises(ValueError):
                release.validate_version_bump(previous, current)

    def test_changelog_top_matches_source_and_directly_follows_previous_release(self):
        text = "# Changes\n\n## v0.21.0 (date)\n\n- New\n\n## v0.20.36\n- Old\n"
        release.validate_changelog_version(text, self.source)
        with self.assertRaises(ValueError):
            release.validate_changelog_version(text.replace("0.21.0", "0.22.0"), self.source)
        with self.assertRaises(ValueError):
            release.validate_changelog_version(
                text.replace("0.20.36", "0.19.36"), self.source
            )

    def test_matching_manifest(self):
        self.assertEqual(
            release.validate_manifest(self.manifest, self.source),
            (21000, self.manifest["sha256"].lower(), 3),
        )

    def test_publishable_manifest_uses_product_repository_assets(self):
        published = release.product_manifest(
            {**self.manifest, "mirrorUrls": ["https://legacy.example/app.apk"]}
        )
        self.assertEqual(published["apkUrl"], release.PUBLIC_APK_URL)
        self.assertEqual(published["mirrorUrls"], release.MIRROR_URLS)
        self.assertEqual(
            self.manifest["apkUrl"], release.LEGACY_CHANNEL + "app-release.apk"
        )

    def test_reject_invalid_manifest_fields(self):
        cases = {
            "versionCode": [20999, "21000", True, 0],
            "versionName": ["0.20.37", None],
            "sha256": ["invalid", None, "g" * 64],
            "sizeBytes": [0, -1, "3", True, 200_000_001],
            "apkUrl": [
                "http://example.com/app.apk",
                "https://example.com/app.apk",
                None,
            ],
        }
        for field, values in cases.items():
            for value in values:
                with self.subTest(field=field, value=value), self.assertRaises(ValueError):
                    release.validate_manifest({**self.manifest, field: value}, self.source)
        with self.assertRaises(ValueError):
            release.validate_manifest([], self.source)

    def test_hash_and_size_verification(self):
        with tempfile.TemporaryDirectory() as temp:
            path = Path(temp) / "app.apk"
            path.write_bytes(b"apk")
            digest = self.manifest["sha256"].lower()
            release.verify_apk(path, digest, 3)
            for sha, size in [(digest, 4), ("0" * 64, 3)]:
                with self.assertRaises(ValueError):
                    release.verify_apk(path, sha, size)

    def test_changelog_section_does_not_include_other_versions(self):
        text = "# Changes\n\n## v0.21.0 (date)\n\n- New\n\n## v0.20.36\n- Old\n"
        self.assertEqual(release.changelog_section(text, "0.21.0"), "- New")
        for version in ["0.2.1", "0.21.1"]:
            with self.assertRaises(ValueError):
                release.changelog_section(text, version)

    def test_failed_preparation_removes_partial_files(self):
        def broken_download(url, path, limit):
            path.write_bytes(b"partial")
            raise OSError("network interrupted")

        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp)
            gradle = root / "build.gradle.kts"
            ios_project = root / "project.yml"
            changelog = root / "CHANGELOG.md"
            output = root / "out"
            gradle.write_text(self.gradle, encoding="utf-8")
            ios_project.write_text(self.ios_project, encoding="utf-8")
            changelog.write_text(
                "## v0.21.0\n\n- New\n\n## v0.20.36\n- Old\n", encoding="utf-8"
            )
            with (
                patch.object(release, "GRADLE_PATH", gradle),
                patch.object(release, "IOS_PROJECT_PATH", ios_project),
                patch.object(release, "CHANGELOG_PATH", changelog),
                patch.object(release, "download", broken_download),
            ):
                with self.assertRaises(OSError):
                    release.prepare(output)
            self.assertEqual(list(output.iterdir()), [])

    def test_repository_android_ios_and_changelog_versions_are_consistent(self):
        source = release.load_source_version()
        release.validate_changelog_version(
            release.CHANGELOG_PATH.read_text(encoding="utf-8"), source
        )


if __name__ == "__main__":
    unittest.main()
