"""Prepare GitHub Release assets from the legacy signed staging channel."""

import argparse
import hashlib
import json
import re
import sys
import time
from dataclasses import dataclass
from pathlib import Path
from urllib.parse import urlsplit
from urllib.request import Request, urlopen


LEGACY_CHANNEL = "https://raw.githubusercontent.com/Aigooz/ai-rankboard-updates/main/"
PRODUCT_RELEASE_ASSET_BASE = (
    "https://github.com/Aigooz/ai-rankboard/releases/latest/download/"
)
PUBLIC_APK_URL = PRODUCT_RELEASE_ASSET_BASE + "app-release.apk"
MIRROR_URLS = [
    "https://ghfast.top/" + PUBLIC_APK_URL,
    "https://gh-proxy.com/" + PUBLIC_APK_URL,
]
ROOT = Path(__file__).resolve().parents[1]
GRADLE_PATH = ROOT / "android/app/build.gradle.kts"
IOS_PROJECT_PATH = ROOT / "ios/project.yml"
CHANGELOG_PATH = ROOT / "CHANGELOG.md"

SEMVER_PATTERN = re.compile(r"(0|[1-9]\d*)\.(0|[1-9]\d*)\.(0|[1-9]\d*)\Z")
MAJOR_LIMIT = 2099
COMPONENT_LIMIT = 999


@dataclass(frozen=True)
class AppVersion:
    major: int
    minor: int
    patch: int

    @property
    def name(self):
        return f"{self.major}.{self.minor}.{self.patch}"


def parse_version(value):
    if not isinstance(value, str):
        raise ValueError("Version must be a string")
    match = SEMVER_PATTERN.fullmatch(value)
    if not match:
        raise ValueError("Version must be stable SemVer: MAJOR.MINOR.PATCH without v")
    return AppVersion(*(int(component) for component in match.groups()))


def version_code(version):
    if not 0 <= version.major <= MAJOR_LIMIT:
        raise ValueError(f"MAJOR must be between 0 and {MAJOR_LIMIT}")
    if not 0 <= version.minor <= COMPONENT_LIMIT:
        raise ValueError(f"MINOR must be between 0 and {COMPONENT_LIMIT}")
    if not 0 <= version.patch <= COMPONENT_LIMIT:
        raise ValueError(f"PATCH must be between 0 and {COMPONENT_LIMIT}")
    code = version.major * 1_000_000 + version.minor * 1_000 + version.patch
    if code <= 0:
        raise ValueError("0.0.0 cannot map to a positive Android versionCode")
    return code


def read_source_version(gradle):
    patterns = {
        "MAJOR": r"(?m)^\s*val\s+appVersionMajor\s*(?::\s*Int)?\s*=\s*(\d+)\s*$",
        "MINOR": r"(?m)^\s*val\s+appVersionMinor\s*(?::\s*Int)?\s*=\s*(\d+)\s*$",
        "PATCH": r"(?m)^\s*val\s+appVersionPatch\s*(?::\s*Int)?\s*=\s*(\d+)\s*$",
    }
    components = {}
    for component, pattern in patterns.items():
        matches = re.findall(pattern, gradle)
        if len(matches) != 1:
            raise ValueError(
                f"Cannot read exactly one hard-coded appVersion{component.title()} literal"
            )
        components[component] = int(matches[0])
    if not re.search(r"(?m)^\s*versionCode\s*=\s*appVersionCode\s*$", gradle):
        raise ValueError("versionCode must use the computed appVersionCode")
    if not re.search(r'(?m)^\s*versionName\s*=\s*appVersionName\s*$', gradle):
        raise ValueError("versionName must use the computed appVersionName")
    source = AppVersion(
        major=components["MAJOR"],
        minor=components["MINOR"],
        patch=components["PATCH"],
    )
    version_code(source)
    return source


def read_ios_version(project):
    patterns = {
        "MARKETING_VERSION": r"(?m)^\s*MARKETING_VERSION:\s*([^\s#]+)\s*(?:#.*)?$",
        "CURRENT_PROJECT_VERSION": r"(?m)^\s*CURRENT_PROJECT_VERSION:\s*([^\s#]+)\s*(?:#.*)?$",
    }
    values = {}
    for field, pattern in patterns.items():
        matches = re.findall(pattern, project)
        if len(matches) != 1:
            raise ValueError(f"Cannot read exactly one iOS {field} value")
        values[field] = matches[0]

    marketing_version = parse_version(values["MARKETING_VERSION"])
    if not re.fullmatch(r"[1-9]\d*", values["CURRENT_PROJECT_VERSION"]):
        raise ValueError("iOS CURRENT_PROJECT_VERSION must be a positive integer")
    return marketing_version, int(values["CURRENT_PROJECT_VERSION"])


def validate_ios_version(project, source):
    marketing_version, build_number = read_ios_version(project)
    expected_build_number = version_code(source)
    if marketing_version != source:
        raise ValueError(
            f"iOS MARKETING_VERSION {marketing_version.name} does not match Android {source.name}"
        )
    if build_number != expected_build_number:
        raise ValueError(
            "iOS CURRENT_PROJECT_VERSION must match the Android versionCode "
            f"{expected_build_number}, got {build_number}"
        )


def load_source_version():
    source = read_source_version(GRADLE_PATH.read_text(encoding="utf-8"))
    validate_ios_version(IOS_PROJECT_PATH.read_text(encoding="utf-8"), source)
    return source


def validate_version_bump(previous_value, current_value):
    previous = parse_version(previous_value)
    current = parse_version(current_value)
    if current.major != previous.major:
        if (current.major, current.minor, current.patch) != (
            previous.major + 1,
            0,
            0,
        ):
            raise ValueError("MAJOR bump must increment MAJOR by one and reset MINOR/PATCH to zero")
    elif current.minor != previous.minor:
        if (current.minor, current.patch) != (previous.minor + 1, 0):
            raise ValueError("MINOR bump must increment MINOR by one and reset PATCH to zero")
    elif current.patch != previous.patch:
        if current.patch != previous.patch + 1:
            raise ValueError("PATCH bump must increment PATCH by exactly one")
    else:
        raise ValueError("Version must increase on every public release")
    return previous, current


def changelog_versions(text):
    headings = re.findall(r"^## v([^\s（(]+)", text, re.MULTILINE)
    if len(headings) < 2:
        raise ValueError("Changelog must contain current and previous releases")
    versions = []
    for heading in headings:
        try:
            versions.append(parse_version(heading))
        except ValueError as error:
            raise ValueError(f"Invalid changelog version v{heading}") from error
    return versions


def validate_changelog_version(text, source):
    versions = changelog_versions(text)
    if versions[0] != source:
        raise ValueError(
            f"Changelog top version v{versions[0].name} does not match source v{source.name}"
        )
    validate_version_bump(versions[1].name, versions[0].name)


def validate_manifest(manifest, source):
    if not isinstance(manifest, dict):
        raise ValueError("Update manifest must be an object")
    expected_code = version_code(source)
    code = manifest.get("versionCode")
    if type(code) is not int or code <= 0:
        raise ValueError("versionCode must be a positive integer")
    if manifest.get("versionName") != source.name:
        raise ValueError("Source and update channel versionName must match")
    if code != expected_code:
        raise ValueError("Source and update channel versionCode must match")
    sha = manifest.get("sha256")
    if not isinstance(sha, str) or not re.fullmatch(r"[a-fA-F0-9]{64}", sha):
        raise ValueError("Manifest must contain a SHA-256 digest")
    size = manifest.get("sizeBytes")
    if type(size) is not int or not 0 < size <= 200_000_000:
        raise ValueError("APK size must be between 1 and 200000000 bytes")
    if manifest.get("apkUrl") != LEGACY_CHANNEL + "app-release.apk":
        raise ValueError("APK must come from the official HTTPS update channel")
    return expected_code, sha.lower(), size


def product_manifest(manifest):
    """Return a manifest whose APK and mirrors live in the product repository."""
    if not isinstance(manifest, dict):
        raise ValueError("Update manifest must be an object")
    published = dict(manifest)
    published["apkUrl"] = PUBLIC_APK_URL
    published["mirrorUrls"] = MIRROR_URLS
    return published


def verify_apk(path, sha, size):
    if path.stat().st_size != size:
        raise ValueError("APK byte count does not match update manifest")
    with path.open("rb") as stream:
        digest = hashlib.file_digest(stream, "sha256").hexdigest()
    if digest != sha:
        raise ValueError("APK SHA-256 does not match update manifest")


def changelog_section(text, version):
    match = re.search(
        rf"^## v{re.escape(version)}(?![\d.])(?:[^\r\n]*)\r?\n(.*?)(?=^## |\Z)",
        text,
        re.MULTILINE | re.DOTALL,
    )
    if not match or not match[1].strip():
        raise ValueError("Requested version has no changelog entry")
    return match[1].strip()


def download(url, destination, limit):
    request = Request(
        url + "?release=" + str(time.time_ns()),
        headers={"User-Agent": "AI-Rankboard-Release", "Cache-Control": "no-cache"},
    )
    with urlopen(request, timeout=90) as response, destination.open("wb") as output:
        if urlsplit(response.url).scheme != "https":
            raise ValueError("Insecure download redirect")
        total = 0
        while block := response.read(64 * 1024):
            total += len(block)
            if total > limit:
                raise ValueError("Download exceeds expected maximum size")
            output.write(block)


def prepare(output, previous_version=None):
    source = load_source_version()
    changelog = CHANGELOG_PATH.read_text(encoding="utf-8")
    validate_changelog_version(changelog, source)
    if previous_version is not None:
        validate_version_bump(previous_version, source.name)
    changes = changelog_section(changelog, source.name)

    output.mkdir(parents=True, exist_ok=True)
    # Use partial files so a failed verification never leaves a publishable APK.
    manifest_path = output / "app-update.json.part"
    apk_path = output / "app-release.apk.part"
    try:
        download(LEGACY_CHANNEL + "app-update.json", manifest_path, 1_000_000)
        manifest = json.loads(manifest_path.read_text(encoding="utf-8-sig"))
        code, sha, size = validate_manifest(manifest, source)
        download(manifest["apkUrl"], apk_path, size)
        verify_apk(apk_path, sha, size)
        manifest_path.write_text(
            json.dumps(product_manifest(manifest), ensure_ascii=False, indent=2) + "\n",
            encoding="utf-8",
        )
        (output / "SHA256SUMS").write_text(f"{sha}  app-release.apk\n", encoding="ascii")
        notes = (
            f"## Android {source.name}\n\n{changes}\n\n"
            f"- Android 8.0+ / `com.ai.rankboard` / versionCode `{code}`\n"
            "- 下载 Assets 中的 `app-release.apk`，不要下载 Source code。\n"
            "- 使用原发布签名，可覆盖安装；`SHA256SUMS` 提供文件完整性校验。\n"
            "- 自动检查结果见本版本发布工作流；真机覆盖安装验收需另外完成，不能由自动检查替代。\n"
            "- 榜单数据单独更新，无需为每次数据变化重装应用。\n"
        )
        (output / "release-notes.md").write_text(notes, encoding="utf-8")
        manifest_path.replace(output / "app-update.json")
        apk_path.replace(output / "app-release.apk")
        print(f"Prepared Android {source.name} (code {code}), {size} bytes, SHA-256 {sha}")
    finally:
        manifest_path.unlink(missing_ok=True)
        apk_path.unlink(missing_ok=True)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument(
        "--print-version",
        action="store_true",
        help="print the hard-coded Android semantic version and exit",
    )
    parser.add_argument(
        "--previous-version",
        help="latest public version to validate the required semantic-version bump",
    )
    parser.add_argument("--output", type=Path, default=ROOT / "dist/release")
    args = parser.parse_args()
    try:
        source = load_source_version()
        if args.print_version:
            print(source.name)
        else:
            prepare(args.output, args.previous_version)
    except (ValueError, OSError) as error:
        print(f"Release preparation failed: {error}", file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
