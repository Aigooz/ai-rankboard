"""Stable model identity and deterministic conflict auditing."""

from collections import defaultdict
from collections.abc import Iterable, Mapping
from datetime import date
import re


SOURCE_SUFFIX = re.compile(
    r"\s*\[(?:livebench(?:\s+\d+(?:\.\d+)?)?)\]\s*$",
    re.I,
)
RELEASE_CONFIGURATION_SUFFIX = re.compile(
    r"\s+\((?:xhigh|high|medium|low|max|non-reasoning|reasoning)"
    r"(?:\s+with\s+fallback)?\)\s*$",
    re.I,
)


def strip_source_suffix(name: str) -> str:
    """Remove a source label without changing the persisted display metadata."""
    return SOURCE_SUFFIX.sub("", name or "").strip()


def _clean_name(name: str) -> str:
    value = strip_source_suffix(name)
    value = re.sub(r"\s*with fallback\s*", " ", value, flags=re.I)
    value = value.replace("（", "(").replace("）", ")")
    return re.sub(r"\s+", " ", value).strip()


def _family_value(lower: str, family: str, version_pattern: str = r"\d+(?:\.\d+)?") -> str:
    match = re.search(rf"\b{family}\s*[- ]?\s*({version_pattern})(.*)", lower)
    if not match:
        return lower
    version, rest = match.groups()
    rest = rest.replace("-", " ").replace("_", " ")
    return f"{family} {version}{rest}"


def canonical_slug(name: str) -> str:
    """Normalize formatting while preserving model configuration.

    Reasoning/effort, harness, and model-tier tokens such as max, pro, flash,
    thinking, and xhigh remain in the slug. Only source labels that are not
    part of the model identity are removed.
    """
    value = _clean_name(name)
    lower = value.lower()

    # Anthropic puts version/family in different orders across boards.
    claude_value = lower.replace(".", "-")
    claude_match = re.search(
        r"claude\s+"
        r"(?:(?P<version_first>\d+(?:-\d+)?)\s+(?P<family_first>opus|sonnet|haiku|fable)"
        r"|(?P<family_second>opus|sonnet|haiku|fable)\s+(?P<version_second>\d+(?:-\d+)?))",
        claude_value,
    )
    if claude_match:
        family = claude_match.group("family_first") or claude_match.group("family_second")
        version = claude_match.group("version_first") or claude_match.group("version_second")
        suffix = claude_value[claude_match.end():]
        value = f"claude {family} {version}{suffix}"
        value = re.sub(r"\s+", " ", value).strip()

    match = re.search(r"gpt[- ]?(\d+(?:\.\d+)?o?)\s+(mini|nano|codex|luna|sol)(.*)", lower)
    if match:
        version, variant, rest = match.groups()
        value = "gpt %s %s%s" % (version, variant, rest)

    match = re.search(
        r"deepseek\s+v?(\d+(?:\.\d+)?)(?:\s+(pro|flash|terminus|exp))?(.*)",
        lower,
    )
    if match:
        version, variant, rest = match.groups()
        value = "deepseek v%s%s%s" % (
            version,
            " " + variant if variant else "",
            rest,
        )

    match = re.search(
        r"gemini\s+(\d+(?:\.\d+)?)(?:\s+(pro|flash|ultra|nano))?(.*)",
        lower,
    )
    if match:
        version, variant, rest = match.groups()
        value = "gemini %s%s%s" % (
            version,
            " " + variant if variant else "",
            rest,
        )

    # Qwen uses compact family releases in the existing catalog: "Qwen3",
    # "Qwen3.5", and "Qwen4" are all written without a separator. Normalize
    # every spacing variant before the later punctuation pass.
    qwen_match = re.match(
        r"^qwen\s*[- ]?\s*([1-9](?:\.\d+)*)(?!\d)(.*)$",
        value,
        flags=re.I,
    )
    if qwen_match:
        version, rest = qwen_match.groups()
        rest = rest.replace("-", " ").replace("_", " ")
        value = f"qwen{version}{rest}"

    # These other families also use different separator styles across sites.
    value = _family_value(value, "kimi", r"k?\d+(?:\.\d+)*(?:-\d+)?")
    value = _family_value(value, "glm")
    value = _family_value(
        value,
        "mistral",
        r"(?:large|medium|small|codestral|devstral|nemo|ministral)\s+\d+(?:\.\d+)?|",
    )
    value = _family_value(value, "grok")
    value = _family_value(value, "llama")

    value = value.lower()
    value = value.replace("(", " ").replace(")", " ")
    value = value.replace("+", "-plus").replace(".", "-")
    value = re.sub(r"[^a-z0-9\u4e00-\u9fff]+", "-", value)
    return value.strip("-")


def canonical_model_slug(display_name: str, source_slug: str) -> str:
    display_slug = canonical_slug(display_name)
    if display_slug:
        return display_slug
    source_value = strip_source_suffix(str(source_slug or "")).lower()
    source_value = source_value.replace(".", "-")
    return re.sub(r"[^a-z0-9\u4e00-\u9fff]+", "-", source_value).strip("-")


def release_lineage_slug(display_name: str) -> str:
    """Map an evaluation configuration to its base model for date lookup only."""
    cleaned = _clean_name(display_name)
    base_name = RELEASE_CONFIGURATION_SUFFIX.sub("", cleaned).strip()
    return canonical_slug(base_name)


def inherit_release_dates(models: Mapping[str, Mapping]) -> dict[str, dict[str, str]]:
    """Safely inherit a base model's release date for evaluation configurations.

    Only explicit parenthetical evaluation configurations are eligible. A date
    is inherited when every dated base model for that lineage agrees on one
    canonical day. Conflicting or missing evidence is left unresolved.
    """
    evidence_by_lineage: dict[str, list[Mapping]] = defaultdict(list)
    for model in models.values():
        release_date = str(model.get("release_date") or "").strip()
        try:
            if date.fromisoformat(release_date).isoformat() != release_date:
                continue
        except ValueError:
            continue
        lineage = release_lineage_slug(str(model.get("display_name") or ""))
        if lineage:
            evidence_by_lineage[lineage].append(model)

    result: dict[str, dict[str, str]] = {}
    for slug, model in models.items():
        if str(model.get("release_date") or "").strip():
            continue
        display_name = str(model.get("display_name") or "")
        lineage = release_lineage_slug(display_name)
        if not lineage or lineage == canonical_slug(display_name):
            continue
        candidates = evidence_by_lineage.get(lineage, [])
        dates = {
            str(candidate.get("release_date") or "").strip()
            for candidate in candidates
        }
        if len(dates) != 1:
            continue
        release_date = next(iter(dates))
        preferred = next(
            (
                candidate
                for candidate in candidates
                if canonical_slug(str(candidate.get("display_name") or "")) == lineage
            ),
            candidates[0],
        )
        source_url = str(preferred.get("release_date_source_url") or "").strip()
        result[slug] = {
            "release_date": release_date,
            "source_url": source_url,
        }
    return result


def normalize_upstream_id(value: str) -> str:
    cleaned = strip_source_suffix(str(value or "")).casefold()
    cleaned = re.sub(r"-(?:livebench)(?:-\d+(?:-\d+)?)?$", "", cleaned)
    cleaned = cleaned.replace("_", "-").replace(".", "-")
    return re.sub(r"[^a-z0-9\u4e00-\u9fff/]+", "-", cleaned).strip("-/")


def _records(records) -> list[Mapping]:
    if isinstance(records, Mapping):
        records = records.values()
    if not isinstance(records, Iterable) or isinstance(records, (str, bytes)):
        raise TypeError("model records must be a mapping or an iterable of mappings")
    return [record for record in records if isinstance(record, Mapping)]


def _field(item: Mapping, *names: str) -> str:
    for name in names:
        value = item.get(name)
        if value is not None and str(value).strip():
            return str(value).strip()
    return ""


def audit_model_identity(records) -> dict:
    """Return deterministic, publication-blocking identity conflicts.

    Different display names mapping to one canonical slug usually signal a bad
    merge. Upstream ids are compared only within the same source because
    benchmark and vendor ids legitimately differ for the same model.
    """
    grouped: dict[str, list[Mapping]] = defaultdict(list)
    for record in _records(records):
        slug = _field(record, "slug", "canonical_slug", "canonicalSlug")
        if not slug:
            slug = canonical_model_slug(
                _field(record, "display_name", "displayName", "name"),
                _field(record, "upstream_id", "upstreamId", "source_slug"),
            )
        if slug:
            grouped[slug].append(record)

    conflicts = []
    upstream_owners: dict[tuple[str, str], set[str]] = defaultdict(set)
    upstream_samples: dict[tuple[str, str], set[str]] = defaultdict(set)
    for slug, items in grouped.items():
        for item in items:
            source = _field(
                item, "source_id", "sourceId", "catalog_source", "catalogSource"
            )
            upstream = _field(item, "upstream_id", "upstreamId")
            if source and upstream:
                key = (source, normalize_upstream_id(upstream))
                upstream_owners[key].add(slug)
                upstream_samples[key].add(upstream)

    for slug, items in sorted(grouped.items()):
        display_names = sorted({
            _field(item, "display_name", "displayName", "name")
            for item in items
            if _field(item, "display_name", "displayName", "name")
        })
        canonical_names = {
            canonical_slug(name) for name in display_names if canonical_slug(name)
        }
        if len(canonical_names) > 1:
            conflicts.append({
                "code": "display_name_collision",
                "severity": "blocking",
                "slug": slug,
                "displayNames": display_names,
                "upstreamIds": sorted({
                    _field(item, "upstream_id", "upstreamId")
                    for item in items
                    if _field(item, "upstream_id", "upstreamId")
                }),
                "sources": sorted({
                    _field(item, "source_id", "sourceId", "catalog_source", "catalogSource")
                    for item in items
                    if _field(item, "source_id", "sourceId", "catalog_source", "catalogSource")
                }),
                "message": "不同模型名称被合并到了同一 slug。",
            })

        upstream_by_source: dict[str, set[str]] = defaultdict(set)
        raw_by_source: dict[str, set[str]] = defaultdict(set)
        for item in items:
            source = _field(
                item, "source_id", "sourceId", "catalog_source", "catalogSource"
            )
            upstream = _field(item, "upstream_id", "upstreamId")
            if source and upstream:
                upstream_by_source[source].add(normalize_upstream_id(upstream))
                raw_by_source[source].add(upstream)
        for source, normalized in sorted(upstream_by_source.items()):
            if len(normalized) > 1:
                conflicts.append({
                    "code": "upstream_id_conflict",
                    "severity": "blocking",
                    "slug": slug,
                    "sourceId": source,
                    "upstreamIds": sorted(raw_by_source[source]),
                    "displayNames": display_names,
                    "message": "同一来源的两个 upstream id 被合并到了同一 slug。",
                })

    for (source, normalized), slugs in sorted(upstream_owners.items()):
        if len(slugs) <= 1:
            continue
        conflicts.append({
            "code": "upstream_id_collision",
            "severity": "blocking",
            "sourceId": source,
            "slugs": sorted(slugs),
            "upstreamIds": sorted(upstream_samples[(source, normalized)]),
            "message": "同一来源的 upstream id 被拆分到了多个 slug。",
        })

    conflicts.sort(key=lambda item: (
        item.get("slug", ""),
        item["code"],
        item.get("sourceId", ""),
        ",".join(item.get("slugs", [])),
    ))
    return {
        "ok": not conflicts,
        "conflictCount": len(conflicts),
        "checkedModels": len(grouped),
        "checkedRecords": len(_records(records)),
        "conflicts": conflicts,
    }
