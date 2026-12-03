"""Persistence: upsert parsed rows into SQLite."""

import json
import re

from .db import get_conn, now_iso
from .hardware_catalog import (
    HARDWARE_SOURCES,
    OFFERS,
    PRODUCTS,
    REVIEWS,
    SPEC_CLAIMS,
    OBSERVED_AT,
)
from .model_identity import (
    canonical_model_slug,
    normalize_upstream_id,
    strip_source_suffix,
)
from .scraper import _PARAMS_RE, BoardFetchResult
from .config import LIVEBENCH_URL, SWE_BENCH_URL

HISTORY_LIMIT = 12
HISTORY_ENTRY_LIMIT = 100
CODE_LIKE_NAME = re.compile(r"^[a-z0-9._-]+$", re.I)


def safe_fetch_error(error: str) -> str:
    """Do not publish URLs, local paths, or arbitrary upstream exception bodies."""
    # Exceptions may contain credentials or response bodies; publish only a generic
    # diagnostic, preserving detailed exceptions exclusively in server-side logs.
    return "抓取失败；保留上次成功数据。请检查来源可用性或服务端日志。"


def extract_params_b(name: str):
    m = _PARAMS_RE.search(name)
    return float(m.group(1)) if m else None


def clean_model_name(name: str) -> str:
    """Remove the retired duplicated version tag from persisted model names."""
    return strip_source_suffix(name or "")


def choose_display_name(existing: str, incoming: str) -> str:
    """Keep a more informative name when a later source exposes only a code id."""
    existing = clean_model_name(existing)
    incoming = clean_model_name(incoming)
    if not existing:
        return incoming
    if not incoming:
        return existing
    if CODE_LIKE_NAME.fullmatch(incoming) and not CODE_LIKE_NAME.fullmatch(existing):
        return existing
    if len(existing) > len(incoming) and not CODE_LIKE_NAME.fullmatch(existing):
        return existing
    return incoming


def upsert_board_meta(conn, board: dict) -> None:
    if board.get("url"):
        url = board["url"]
    elif board.get("kind") == "livebench":
        url = f"{LIVEBENCH_URL}/"
    elif board.get("kind") == "swe_bench":
        url = SWE_BENCH_URL
    elif board.get("kind") == "bfcl":
        url = "https://gorilla.cs.berkeley.edu/leaderboard.html"
    elif board.get("kind") == "terminal_bench":
        url = (
            "https://hub.harborframework.com/datasets/terminal-bench/terminal-bench/latest"
            "?tab=leaderboard&leaderboard=4-1-0"
        )
    else:
        url = "https://modelsage.cn" + board["path"]
    conn.execute(
        """INSERT INTO boards(slug, name, dimension, score_type, url)
           VALUES (?, ?, ?, ?, ?)
           ON CONFLICT(slug) DO UPDATE SET name=excluded.name, dimension=excluded.dimension,
               score_type=excluded.score_type, url=excluded.url""",
        (board["slug"], board["name"], board["dimension"], board["score_type"], url),
    )


def save_board_data(
    board: dict,
    rows: list | BoardFetchResult,
    fetched_at: str,
    upstream_updated_at: str | None = None,
    row_metadata: dict | None = None,
    source_id: str | None = None,
) -> int:
    if isinstance(rows, BoardFetchResult):
        if row_metadata is None:
            row_metadata = rows.metadata
        if upstream_updated_at is None:
            upstream_updated_at = rows.upstream_updated_at
        rows = rows.rows
    if not rows:
        raise ValueError(f"board {board['slug']}: parsed 0 rows, refusing to wipe existing data")

    for row in rows:
        row["name"] = clean_model_name(row["name"])

    # 名次可以不唯一；同一模型+配置=同一行。这样既保留官方并列，
    # 又能折叠同一配置的重复记录（例如站点改名带来的两代残留）。
    seen: set[str] = set()
    by_model: dict[str, dict] = {}
    for row in rows:
        model_slug = canonical_model_slug(row["name"], row["slug"])
        if model_slug in seen:
            current = by_model[model_slug]
            if len(row["name"] or "") > len(current["name"] or ""):
                by_model[model_slug] = row
            continue
        seen.add(model_slug)
        by_model[model_slug] = row

    deduped = []
    for model_slug in sorted(
        by_model,
        key=lambda slug: (by_model[slug]["rank"], by_model[slug]["name"].casefold()),
    ):
        row = by_model[model_slug]
        deduped.append((model_slug, row))

    with get_conn() as conn:
        upsert_board_meta(conn, board)
        # Capture only observed successful fetches, never backfill invented history.
        weekly_changes = dict((row_metadata or {}).get("weekly_changes", {}))
        history_entries = []
        for slug, row in deduped[:HISTORY_ENTRY_LIMIT]:
            entry = {
                "slug": slug,
                "display_name": row["name"],
                "rank": row["rank"],
                "score": row["score"],
            }
            change = row.get("weekly_change") or weekly_changes.get(row["slug"])
            if change is not None:
                entry["weekly_change"] = change
                weekly_changes[slug] = change
            history_entries.append(entry)
        conn.execute(
            "UPDATE boards SET score_metadata=? WHERE slug=?",
            (
                json.dumps(
                    {"weekly_changes": weekly_changes},
                    ensure_ascii=False,
                    allow_nan=False,
                ),
                board["slug"],
            ),
        )
        conn.execute(
            """INSERT OR REPLACE INTO board_history
               (board_slug, fetched_at, model_count, evaluation_version,
                upstream_updated_at, entries_json)
               VALUES (?, ?, ?, ?, ?, ?)""",
            (board["slug"], fetched_at, len(deduped), board.get("release"),
             upstream_updated_at,
             json.dumps(history_entries, ensure_ascii=False, allow_nan=False)),
        )
        conn.execute(
            """DELETE FROM board_history WHERE board_slug=? AND fetched_at NOT IN
               (SELECT fetched_at FROM board_history WHERE board_slug=?
                ORDER BY fetched_at DESC LIMIT ?)""",
            (board["slug"], board["slug"], HISTORY_LIMIT),
        )
        # 榜单内容以本次抓取为准：先清掉该榜旧成绩再写入，避免站点改了命名后
        # 新旧两代 slug 并存出现"模型分身"。抓取失败不会走到这里，旧数据得以保留。
        conn.execute("DELETE FROM scores WHERE board_slug=?", (board["slug"],))
        provenance_source = source_id or board.get("source_id")
        for model_slug, row in deduped:
            existing = conn.execute(
                "SELECT display_name FROM models WHERE slug=?", (model_slug,)
            ).fetchone()
            existing_name = existing["display_name"] if existing else ""
            display_name = choose_display_name(existing_name, row["name"])
            conn.execute(
                """INSERT INTO models(slug, display_name, vendor, params_b, license,
                       context_window, source_url, release_date, first_seen_at,
                       updated_at, source_id, upstream_id)
                   VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                   ON CONFLICT(slug) DO UPDATE SET
                       display_name=excluded.display_name,
                       vendor=COALESCE(excluded.vendor, models.vendor),
                       params_b=CASE
                           WHEN models.catalog_status IS NOT NULL
                                AND models.source_id IS NOT NULL
                                AND models.source_id=models.catalog_source
                           THEN excluded.params_b
                           ELSE COALESCE(models.params_b, excluded.params_b)
                       END,
                       license=COALESCE(excluded.license, models.license),
                       context_window=CASE
                           WHEN models.catalog_status IS NOT NULL
                                AND models.source_id IS NOT NULL
                                AND models.source_id=models.catalog_source
                           THEN COALESCE(excluded.context_window, models.context_window)
                           ELSE COALESCE(models.context_window, excluded.context_window)
                       END,
                       source_url=CASE
                           WHEN models.catalog_status IS NOT NULL
                                AND models.source_id IS NOT NULL
                                AND models.source_id=models.catalog_source
                           THEN COALESCE(excluded.source_url, models.source_url)
                           ELSE COALESCE(models.source_url, excluded.source_url)
                       END,
                       release_date=COALESCE(models.release_date, excluded.release_date),
                       first_seen_at=COALESCE(models.first_seen_at, excluded.first_seen_at),
                       source_id=CASE
                           WHEN models.source_id IS NULL
                                OR models.source_id=''
                                OR (
                                    models.catalog_source IS NOT NULL
                                    AND models.source_id=models.catalog_source
                                )
                           THEN COALESCE(excluded.source_id, models.source_id)
                           ELSE models.source_id
                       END,
                       upstream_id=CASE
                           WHEN excluded.source_id IS NOT NULL
                                AND excluded.source_id<>''
                                AND (
                                    excluded.source_id=COALESCE(models.source_id, '')
                                    OR (
                                        models.catalog_source IS NOT NULL
                                        AND models.source_id=models.catalog_source
                                    )
                                )
                           THEN COALESCE(excluded.upstream_id, models.upstream_id)
                           WHEN models.upstream_id IS NULL
                                OR models.upstream_id=''
                                OR (
                                    models.catalog_source IS NOT NULL
                                    AND models.source_id=models.catalog_source
                               )
                           THEN COALESCE(excluded.upstream_id, models.upstream_id)
                           ELSE models.upstream_id
                       END,
                       updated_at=CASE
                           WHEN models.display_name IS excluded.display_name
                            AND COALESCE(models.vendor, '') IS COALESCE(excluded.vendor, '')
                            AND (
                                models.params_b IS excluded.params_b
                                OR (
                                    models.params_b IS NOT NULL
                                    AND excluded.params_b IS NOT NULL
                                    AND ABS(models.params_b - excluded.params_b) < 0.0000001
                                )
                            )
                            AND COALESCE(models.license, '') IS COALESCE(excluded.license, '')
                            AND COALESCE(models.context_window, '') IS COALESCE(excluded.context_window, '')
                            AND COALESCE(models.source_url, '') IS COALESCE(excluded.source_url, '')
                            AND COALESCE(models.release_date, '') IS COALESCE(excluded.release_date, '')
                            AND COALESCE(models.source_id, '') IS COALESCE(excluded.source_id, '')
                            AND COALESCE(models.upstream_id, '') IS COALESCE(excluded.upstream_id, '')
                           THEN models.updated_at ELSE excluded.updated_at END""",
                (model_slug, display_name, row["vendor"], extract_params_b(row["name"]),
                 row["license"], row["context_window"], row["source_url"], row.get("release_date"),
                 fetched_at, fetched_at, provenance_source, row.get("slug")),
            )
            conn.execute(
                """INSERT INTO scores(board_slug, model_slug, rank, score, score_ci, votes, price_in, price_out, currency, fetched_at)
                   VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                   ON CONFLICT(board_slug, model_slug) DO UPDATE SET
                       rank=excluded.rank, score=excluded.score, score_ci=excluded.score_ci,
                       votes=excluded.votes, price_in=excluded.price_in, price_out=excluded.price_out,
                       currency=excluded.currency, fetched_at=excluded.fetched_at""",
                (board["slug"], model_slug, row["rank"], row["score"], row["score_ci"],
                 row["votes"], row["price_in"], row["price_out"], row["currency"], fetched_at),
            )
        # A score removal must not leave an unscored, catalog-less ghost model.
        # Catalog-only rows are retained so the snapshot can expose discovered
        # models and their first-seen time until the catalog explicitly removes them.
        conn.execute(
            """DELETE FROM models
               WHERE COALESCE(catalog_status, '') = ''
                 AND NOT EXISTS (
                     SELECT 1 FROM scores WHERE scores.model_slug=models.slug
                 )"""
        )
        conn.execute(
            """UPDATE boards SET last_success_at=?, last_attempt_at=?, last_status='ok',
               last_error=NULL, evaluation_version=?, upstream_updated_at=? WHERE slug=?""",
            (fetched_at, fetched_at, board.get("release"), upstream_updated_at, board["slug"]),
        )
    return len(deduped)


def save_model_dates_by_slug(dates: dict[str, dict[str, str]]) -> int:
    changed = 0
    changed_at = now_iso()
    with get_conn() as conn:
        for slug, evidence in dates.items():
            cursor = conn.execute(
                "UPDATE models SET release_date=?, release_date_source_url=?, updated_at=? "
                "WHERE slug=? AND (release_date IS NULL OR release_date='')",
                (evidence["release_date"], evidence["source_url"], changed_at, slug),
            )
            changed += cursor.rowcount
    return changed


def save_model_release_dates(dates: dict[str, str]) -> int:
    if not dates:
        return 0
    changed_at = now_iso()
    with get_conn() as conn:
        for source_url, release_date in dates.items():
            conn.execute(
                "UPDATE models SET release_date=?, updated_at=? "
                "WHERE source_url=? AND (release_date IS NULL OR release_date='')",
                (release_date, changed_at, source_url),
            )
    return len(dates)


def upsert_catalog_models(
    models: list[dict],
    fetched_at: str,
    *,
    catalog_source: str,
    catalog_status: str = "active",
) -> int:
    """Upsert a public model catalog without manufacturing scores or dates.

    Models absent from a complete catalog payload are marked as removed rather
    than exposed as active forever.
    """
    changed = 0
    with get_conn() as conn:
        seen_slugs: set[str] = set()
        for model in models:
            upstream_id = str(
                model.get("upstream_id")
                or model.get("upstreamId")
                or model.get("id")
                or ""
            ).strip()
            display_name = str(
                model.get("display_name")
                or model.get("displayName")
                or model.get("name")
                or upstream_id
            ).strip()
            if not upstream_id or not display_name:
                continue
            slug = str(
                model.get("slug") or canonical_model_slug(display_name, upstream_id)
            ).strip()
            if not slug:
                continue
            seen_slugs.add(slug)
            existing = conn.execute(
                "SELECT * FROM models WHERE slug=?", (slug,)
            ).fetchone()
            scored = bool(
                existing
                and conn.execute(
                    "SELECT 1 FROM scores WHERE model_slug=? LIMIT 1", (slug,)
                ).fetchone()
            )
            values = {
                "display_name": (
                    existing["display_name"]
                    if scored and existing["display_name"]
                    else choose_display_name(
                        existing["display_name"] if existing else "",
                        clean_model_name(display_name),
                    )
                ),
                "vendor": model.get("vendor"),
                "params_b": model.get("params_b"),
                "license": model.get("license"),
                "context_window": model.get("context_window"),
                "source_url": model.get("source_url"),
                "release_date": None,
                "release_date_source_url": None,
                "source_id": catalog_source,
                "upstream_id": upstream_id,
                "catalog_source": catalog_source,
                "catalog_status": catalog_status,
            }
            if existing:
                # A scored benchmark owns the descriptive metadata. A catalog
                # must never downgrade it just because the catalog row arrived
                # later; catalog-only rows can still improve from each refresh.
                catalog_owned = existing["source_id"] in (None, "", catalog_source)
                scored_metadata = scored and not catalog_owned
                merged = {
                    "display_name": values["display_name"],
                    "vendor": (
                        existing["vendor"]
                        if scored_metadata
                        else values["vendor"] or existing["vendor"]
                    ),
                    "params_b": (
                        existing["params_b"]
                        if scored_metadata
                        else values["params_b"]
                        if values["params_b"] is not None
                        else existing["params_b"]
                    ),
                    "license": (
                        existing["license"]
                        if scored_metadata
                        else values["license"] or existing["license"]
                    ),
                    "context_window": (
                        existing["context_window"]
                        if scored_metadata
                        else values["context_window"] or existing["context_window"]
                    ),
                    "source_url": (
                        existing["source_url"]
                        if scored_metadata
                        else values["source_url"] or existing["source_url"]
                    ),
                    "release_date": existing["release_date"],
                    "release_date_source_url": existing["release_date_source_url"],
                    # A catalog is supplementary coverage. It must not overwrite
                    # provenance established by a scored benchmark refresh.
                    "source_id": (
                        values["source_id"] if catalog_owned else existing["source_id"]
                    ),
                    "upstream_id": (
                        values["upstream_id"]
                        if catalog_owned
                        else existing["upstream_id"] or values["upstream_id"]
                    ),
                    "catalog_source": (
                        values["catalog_source"] or existing["catalog_source"]
                    ),
                    "catalog_status": values["catalog_status"] or existing["catalog_status"],
                }
                metadata_columns = (
                    "display_name", "vendor", "params_b", "license",
                    "context_window", "source_url", "release_date",
                    "release_date_source_url", "source_id", "upstream_id",
                    "catalog_source", "catalog_status",
                )
                if any(existing[column] != merged[column] for column in metadata_columns):
                    assignments = ", ".join(
                        f"{column}=?" for column in (*metadata_columns, "updated_at")
                    )
                    conn.execute(
                        f"UPDATE models SET {assignments} WHERE slug=?",
                        (*[merged[column] for column in metadata_columns], fetched_at, slug),
                    )
                    changed += 1
                continue

            conn.execute(
                """INSERT INTO models(slug, display_name, vendor, params_b, license,
                       context_window, source_url, release_date,
                       release_date_source_url, source_id, upstream_id,
                       catalog_source, catalog_status, first_seen_at, updated_at)
                   VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""",
                (
                    slug,
                    values["display_name"],
                    values["vendor"],
                    values["params_b"],
                    values["license"],
                    values["context_window"],
                    values["source_url"],
                    values["release_date"],
                    values["release_date_source_url"],
                    values["source_id"],
                    values["upstream_id"],
                    values["catalog_source"],
                    values["catalog_status"],
                    fetched_at,
                    fetched_at,
                ),
            )
            changed += 1
        # ``models`` is the complete, already validated catalog payload. An
        # empty list therefore means every catalog row was withdrawn, not that
        # the fetch failed (parse errors never reach this function). Keep
        # scored rows active because benchmark results remain authoritative.
        placeholders = ",".join("?" for _ in seen_slugs)
        absent_clause = f"AND slug NOT IN ({placeholders})" if seen_slugs else ""
        cursor = conn.execute(
            f"""UPDATE models SET catalog_status='removed', updated_at=?
                WHERE catalog_source=? AND catalog_status='active'
                {absent_clause}
                AND NOT EXISTS (
                    SELECT 1 FROM scores WHERE scores.model_slug=models.slug
                )""",
            (fetched_at, catalog_source, *sorted(seen_slugs)),
        )
        changed += cursor.rowcount
    return changed


def save_usage_trend(data: dict, fetched_at: str) -> int:
    with get_conn() as conn:
        conn.execute("DELETE FROM usage_ranking")
        for entry in data["entries"]:
            conn.execute(
                """INSERT INTO usage_ranking(position, name, model_url, tokens, share, wow,
                                             week_label, total_tokens, platform_wow, fetched_at)
                   VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""",
                (entry["position"], entry["name"], entry.get("model_url"), entry["tokens"],
                 entry["share"], entry["wow"], data.get("week_label", ""),
                 data.get("total_tokens", ""), data.get("platform_wow", ""), fetched_at),
            )
    return len(data["entries"])


def save_news_articles(articles: list[dict], fetched_at: str) -> int:
    with get_conn() as conn:
        conn.execute("DELETE FROM news_articles")
        for article in articles:
            conn.execute(
                """INSERT INTO news_articles(position, title, url, published_at, content, fetched_at)
                   VALUES (?, ?, ?, ?, ?, ?)""",
                (article["position"], article["title"], article["url"],
                 article.get("published_at"), article.get("content"), fetched_at),
            )
    return len(articles)


def sync_hardware_catalog() -> int:
    """Upsert the curated hardware catalog without deleting source history.

    Claims are keyed by product, field, source and serialized value. A changed
    official value therefore remains visible as a separate claim; callers can
    then surface a conflict rather than silently overwrite the old number.
    """
    with get_conn() as conn:
        for source in HARDWARE_SOURCES:
            conn.execute(
                """INSERT INTO hardware_sources
                   (id, name, tier, kind, url, auto_collected, collection_mode, note)
                   VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                   ON CONFLICT(id) DO UPDATE SET
                       name=excluded.name, tier=excluded.tier, kind=excluded.kind,
                       url=excluded.url, auto_collected=excluded.auto_collected,
                       collection_mode=excluded.collection_mode, note=excluded.note""",
                (
                    source["id"], source["name"], source["tier"], source["kind"],
                    source["url"],
                    int(source.get("collection_mode") == "curated"),
                    source.get("collection_mode", "curated"),
                    source.get("note"),
                ),
            )
        # Products must exist before relations can reference component chips.
        # Keep this as a distinct pass: phones may point at a chip inserted later
        # in PRODUCTS, and SQLite foreign keys are checked per statement.
        for product in PRODUCTS:
            conn.execute(
                """INSERT INTO hardware_products
                   (slug, kind, brand, display_name, model_code, release_year,
                    release_date, soc_slug, source_id, source_url, observed_at)
                   VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                   ON CONFLICT(slug) DO UPDATE SET
                       kind=excluded.kind, brand=excluded.brand,
                       display_name=excluded.display_name, model_code=excluded.model_code,
                       release_year=excluded.release_year, release_date=excluded.release_date,
                       soc_slug=excluded.soc_slug, source_id=excluded.source_id,
                       source_url=excluded.source_url, observed_at=excluded.observed_at""",
                (
                    product["slug"], product["kind"], product["brand"],
                    product["display_name"], product.get("model_code"),
                    product.get("release_year"), product.get("release_date"),
                    product.get("soc_slug"), product["source_id"],
                    product["source_url"], OBSERVED_AT,
                ),
            )
        for product in PRODUCTS:
            if product.get("soc_slug"):
                conn.execute(
                    """INSERT OR IGNORE INTO hardware_relations
                       (product_slug, component_slug, relation, source_id)
                       VALUES (?, ?, 'uses_soc', ?)""",
                    (product["slug"], product["soc_slug"], product["source_id"]),
                )
        for claim in SPEC_CLAIMS:
            conn.execute(
                """INSERT INTO hardware_spec_claims
                   (product_slug, field_key, label, value_json, numeric_value, unit,
                    category, source_id, source_url, source_tier, verification, observed_at)
                   VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                   ON CONFLICT(product_slug, field_key, source_id, value_json) DO UPDATE SET
                       label=excluded.label, numeric_value=excluded.numeric_value,
                       unit=excluded.unit, category=excluded.category,
                       source_url=excluded.source_url, source_tier=excluded.source_tier,
                       verification=excluded.verification, observed_at=excluded.observed_at""",
                (
                    claim["product_slug"], claim["field_key"], claim["label"],
                    json.dumps(claim["value"], ensure_ascii=False, allow_nan=False),
                    claim.get("numeric_value"), claim.get("unit"), claim["category"],
                    claim["source_id"], claim["source_url"], claim["source_tier"],
                    claim.get("verification", "official_page"), claim["observed_at"],
                ),
            )
        for review in REVIEWS:
            conn.execute(
                """INSERT INTO hardware_reviews
                   (id, product_slug, source_id, title, url, published_at, score,
                    scale, methodology, observed_at, auto_collected, collection_mode)
                   VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                   ON CONFLICT(id) DO UPDATE SET
                       product_slug=excluded.product_slug, source_id=excluded.source_id,
                       title=excluded.title, url=excluded.url,
                       published_at=excluded.published_at, score=excluded.score,
                       scale=excluded.scale, methodology=excluded.methodology,
                       observed_at=excluded.observed_at,
                       auto_collected=excluded.auto_collected,
                       collection_mode=excluded.collection_mode""",
                (
                    review["id"], review.get("product_slug"), review["source_id"],
                    review["title"], review["url"], review.get("published_at"),
                    review.get("score"), review.get("scale"), review.get("methodology"),
                    review["observed_at"],
                    int(review.get("collection_mode") == "curated"),
                    review.get("collection_mode", "curated"),
                ),
            )
        for offer in OFFERS:
            conn.execute(
                """INSERT INTO hardware_offers
                   (id, product_slug, channel_id, channel, label, url, price,
                    currency, region, observed_at, note)
                   VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                   ON CONFLICT(id) DO UPDATE SET
                       product_slug=excluded.product_slug, channel_id=excluded.channel_id,
                       channel=excluded.channel, label=excluded.label, url=excluded.url,
                       price=excluded.price, currency=excluded.currency,
                       region=excluded.region, observed_at=excluded.observed_at,
                       note=excluded.note""",
                (
                    offer["id"], offer["product_slug"], offer["channel_id"],
                    offer["channel"], offer["label"], offer["url"], offer.get("price"),
                    offer["currency"], offer["region"], offer.get("observed_at"),
                    offer.get("note"),
                ),
            )
    return len(PRODUCTS)


def mark_board_error(board: dict, error: str, attempted_at: str | None = None) -> None:
    with get_conn() as conn:
        upsert_board_meta(conn, board)
        conn.execute(
            "UPDATE boards SET last_status='error', last_error=?, last_attempt_at=? WHERE slug=?",
            (safe_fetch_error(error), attempted_at or now_iso(), board["slug"]),
        )
