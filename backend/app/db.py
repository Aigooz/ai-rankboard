import sqlite3
from contextlib import contextmanager
from datetime import datetime, timezone

from .config import DATA_DIR, DB_PATH
from .boards import BOARDS

SCHEMA = """
CREATE TABLE IF NOT EXISTS boards (
    slug TEXT PRIMARY KEY,
    name TEXT NOT NULL,
    dimension TEXT NOT NULL,
    score_type TEXT NOT NULL,
    url TEXT NOT NULL,
    last_success_at TEXT,
    last_status TEXT,
    last_error TEXT,
    last_attempt_at TEXT,
    evaluation_version TEXT,
    upstream_updated_at TEXT,
    score_metadata TEXT
);
CREATE TABLE IF NOT EXISTS board_history (
    board_slug TEXT NOT NULL,
    fetched_at TEXT NOT NULL,
    model_count INTEGER NOT NULL,
    evaluation_version TEXT,
    upstream_updated_at TEXT,
    entries_json TEXT NOT NULL,
    PRIMARY KEY (board_slug, fetched_at),
    FOREIGN KEY (board_slug) REFERENCES boards(slug)
);
CREATE TABLE IF NOT EXISTS models (
    slug TEXT PRIMARY KEY,
    display_name TEXT NOT NULL,
    vendor TEXT,
    params_b REAL,
    license TEXT,
    context_window TEXT,
    source_url TEXT,
    release_date TEXT,
    source_id TEXT,
    upstream_id TEXT,
    catalog_source TEXT,
    catalog_status TEXT,
    first_seen_at TEXT NOT NULL,
    updated_at TEXT NOT NULL,
    release_date_source_url TEXT
);
CREATE TABLE IF NOT EXISTS scores (
    board_slug TEXT NOT NULL,
    model_slug TEXT NOT NULL,
    rank INTEGER NOT NULL,
    score REAL,
    score_ci REAL,
    votes INTEGER,
    price_in REAL,
    price_out REAL,
    currency TEXT NOT NULL DEFAULT 'CNY',
    fetched_at TEXT NOT NULL,
    PRIMARY KEY (board_slug, model_slug),
    FOREIGN KEY (board_slug) REFERENCES boards(slug),
    FOREIGN KEY (model_slug) REFERENCES models(slug)
);
CREATE INDEX IF NOT EXISTS idx_scores_board_rank ON scores(board_slug, rank);
CREATE INDEX IF NOT EXISTS idx_scores_model ON scores(model_slug);
CREATE TABLE IF NOT EXISTS usage_ranking (
    position INTEGER PRIMARY KEY,
    name TEXT NOT NULL,
    model_url TEXT,
    tokens TEXT,
    share REAL,
    wow TEXT,
    week_label TEXT,
    total_tokens TEXT,
    platform_wow TEXT,
    fetched_at TEXT NOT NULL
);
CREATE TABLE IF NOT EXISTS news_articles (
    position INTEGER PRIMARY KEY,
    title TEXT NOT NULL,
    url TEXT NOT NULL,
    published_at TEXT,
    content TEXT,
    fetched_at TEXT NOT NULL
);
CREATE TABLE IF NOT EXISTS hardware_products (
    slug TEXT PRIMARY KEY,
    kind TEXT NOT NULL,
    brand TEXT NOT NULL,
    display_name TEXT NOT NULL,
    model_code TEXT,
    release_year INTEGER,
    release_date TEXT,
    soc_slug TEXT,
    source_id TEXT NOT NULL,
    source_url TEXT NOT NULL,
    observed_at TEXT NOT NULL
);
CREATE TABLE IF NOT EXISTS hardware_aliases (
    product_slug TEXT NOT NULL,
    source_id TEXT NOT NULL,
    upstream_id TEXT,
    alias TEXT NOT NULL,
    PRIMARY KEY (product_slug, source_id, alias),
    FOREIGN KEY (product_slug) REFERENCES hardware_products(slug)
);
CREATE TABLE IF NOT EXISTS hardware_relations (
    product_slug TEXT NOT NULL,
    component_slug TEXT NOT NULL,
    relation TEXT NOT NULL,
    source_id TEXT NOT NULL,
    PRIMARY KEY (product_slug, component_slug, relation),
    FOREIGN KEY (product_slug) REFERENCES hardware_products(slug),
    FOREIGN KEY (component_slug) REFERENCES hardware_products(slug)
);
CREATE TABLE IF NOT EXISTS hardware_spec_claims (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    product_slug TEXT NOT NULL,
    field_key TEXT NOT NULL,
    label TEXT NOT NULL,
    value_json TEXT NOT NULL,
    numeric_value REAL,
    unit TEXT,
    category TEXT NOT NULL,
    source_id TEXT NOT NULL,
    source_url TEXT NOT NULL,
    source_tier TEXT NOT NULL,
    verification TEXT NOT NULL,
    observed_at TEXT NOT NULL,
    UNIQUE (product_slug, field_key, source_id, value_json)
);
CREATE TABLE IF NOT EXISTS hardware_reviews (
    id TEXT PRIMARY KEY,
    product_slug TEXT,
    source_id TEXT NOT NULL,
    title TEXT NOT NULL,
    url TEXT NOT NULL,
    published_at TEXT,
    score REAL,
    scale TEXT,
    methodology TEXT,
    observed_at TEXT NOT NULL,
    auto_collected INTEGER NOT NULL DEFAULT 0,
    collection_mode TEXT NOT NULL DEFAULT 'curated'
);
CREATE TABLE IF NOT EXISTS hardware_offers (
    id TEXT PRIMARY KEY,
    product_slug TEXT NOT NULL,
    channel_id TEXT NOT NULL,
    channel TEXT NOT NULL,
    label TEXT NOT NULL,
    url TEXT NOT NULL,
    price REAL,
    currency TEXT NOT NULL,
    region TEXT NOT NULL,
    observed_at TEXT,
    note TEXT
);
CREATE TABLE IF NOT EXISTS hardware_sources (
    id TEXT PRIMARY KEY,
    name TEXT NOT NULL,
    tier TEXT NOT NULL,
    kind TEXT NOT NULL,
    url TEXT NOT NULL,
    auto_collected INTEGER NOT NULL DEFAULT 1,
    collection_mode TEXT NOT NULL DEFAULT 'curated',
    note TEXT
);
CREATE TABLE IF NOT EXISTS hardware_upcoming_source_health (
    source_id TEXT PRIMARY KEY,
    source_name TEXT NOT NULL,
    source_url TEXT NOT NULL,
    feed_url TEXT NOT NULL,
    source_kind TEXT NOT NULL,
    source_tier TEXT NOT NULL,
    status TEXT NOT NULL,
    checked_at TEXT NOT NULL,
    last_success_at TEXT,
    item_count INTEGER NOT NULL DEFAULT 0,
    error TEXT
);
CREATE TABLE IF NOT EXISTS hardware_upcoming_signals (
    id TEXT PRIMARY KEY,
    source_id TEXT NOT NULL,
    source_name TEXT NOT NULL,
    source_url TEXT NOT NULL,
    source_kind TEXT NOT NULL,
    source_tier TEXT NOT NULL,
    title TEXT NOT NULL,
    url TEXT NOT NULL,
    published_at TEXT NOT NULL,
    fetched_at TEXT NOT NULL,
    evidence_level TEXT NOT NULL,
    brand TEXT,
    product_hint TEXT,
    category TEXT NOT NULL,
    expected_window TEXT,
    expires_at TEXT NOT NULL,
    first_seen_at TEXT NOT NULL,
    last_seen_at TEXT NOT NULL
);
CREATE INDEX IF NOT EXISTS idx_hardware_claims_product
    ON hardware_spec_claims(product_slug, field_key);
CREATE INDEX IF NOT EXISTS idx_hardware_products_kind
    ON hardware_products(kind);
CREATE INDEX IF NOT EXISTS idx_upcoming_signals_date
    ON hardware_upcoming_signals(published_at DESC);
CREATE INDEX IF NOT EXISTS idx_upcoming_signals_source
    ON hardware_upcoming_signals(source_id);
"""


def now_iso() -> str:
    return datetime.now(timezone.utc).isoformat(timespec="seconds")


def parse_iso_datetime(value: str | None) -> datetime | None:
    if not isinstance(value, str) or not value.strip():
        return None
    try:
        parsed = datetime.fromisoformat(value.strip().replace("Z", "+00:00"))
    except (ValueError, TypeError):
        return None
    return parsed if parsed.tzinfo is not None else None


def connect() -> sqlite3.Connection:
    conn = sqlite3.connect(DB_PATH, timeout=30)
    conn.row_factory = sqlite3.Row
    conn.execute("PRAGMA journal_mode=WAL")
    conn.execute("PRAGMA foreign_keys=ON")
    return conn


@contextmanager
def get_conn():
    conn = connect()
    try:
        yield conn
        conn.commit()
    finally:
        conn.close()


def init_db() -> None:
    # Imported lazily so store can import database helpers without a cycle.
    from .store import upsert_board_meta

    DATA_DIR.mkdir(parents=True, exist_ok=True)
    with get_conn() as conn:
        conn.executescript(SCHEMA)
        news_columns = {row[1] for row in conn.execute("PRAGMA table_info(news_articles)")}
        if "content" not in news_columns:
            conn.execute("ALTER TABLE news_articles ADD COLUMN content TEXT")
        board_columns = {row[1] for row in conn.execute("PRAGMA table_info(boards)")}
        if "last_attempt_at" not in board_columns:
            conn.execute("ALTER TABLE boards ADD COLUMN last_attempt_at TEXT")
        if "evaluation_version" not in board_columns:
            conn.execute("ALTER TABLE boards ADD COLUMN evaluation_version TEXT")
        if "upstream_updated_at" not in board_columns:
            conn.execute("ALTER TABLE boards ADD COLUMN upstream_updated_at TEXT")
        if "score_metadata" not in board_columns:
            conn.execute("ALTER TABLE boards ADD COLUMN score_metadata TEXT")
        history_columns = {row[1] for row in conn.execute("PRAGMA table_info(board_history)")}
        if "upstream_updated_at" not in history_columns:
            conn.execute(
                "ALTER TABLE board_history ADD COLUMN upstream_updated_at TEXT"
            )
        for table, column, definition in (
            ("hardware_sources", "collection_mode", "TEXT NOT NULL DEFAULT 'curated'"),
            ("hardware_reviews", "collection_mode", "TEXT NOT NULL DEFAULT 'curated'"),
        ):
            columns = {row[1] for row in conn.execute(f"PRAGMA table_info({table})")}
            if column not in columns:
                conn.execute(f"ALTER TABLE {table} ADD COLUMN {column} {definition}")
        # HELM was a fixed 2023 benchmark release, not a live board. Remove its
        # retired rows even when this database predates the registry change.
        retired = conn.execute(
            "SELECT slug FROM boards WHERE score_type='helm_classic' "
            "OR slug='helm-classic-accuracy'"
        ).fetchall()
        for row in retired:
            conn.execute("DELETE FROM scores WHERE board_slug=?", (row["slug"],))
            conn.execute("DELETE FROM board_history WHERE board_slug=?", (row["slug"],))
            conn.execute("DELETE FROM boards WHERE slug=?", (row["slug"],))
        columns = {row[1] for row in conn.execute("PRAGMA table_info(models)")}
        if "release_date" not in columns:
            conn.execute("ALTER TABLE models ADD COLUMN release_date TEXT")
        if "release_date_source_url" not in columns:
            conn.execute("ALTER TABLE models ADD COLUMN release_date_source_url TEXT")
        for name in ("source_id", "upstream_id", "catalog_source", "catalog_status"):
            if name not in columns:
                conn.execute(f"ALTER TABLE models ADD COLUMN {name} TEXT")
        conn.execute(
            "CREATE INDEX IF NOT EXISTS idx_models_catalog_status "
            "ON models(catalog_status)"
        )
        conn.execute(
            "CREATE INDEX IF NOT EXISTS idx_models_upstream_id "
            "ON models(upstream_id)"
        )
        add = {b["slug"]: b for b in BOARDS}
        board_slugs = list(add)
        placeholders = ",".join("?" for _ in board_slugs)
        # Keep score-aware board metadata even before the first successful
        # fetch. A configured board with no rows stays visible as a verification
        # failure rather than silently disappearing from the snapshot.
        for board in add.values():
            upsert_board_meta(conn, board)
        # Scores reference boards, so retired score rows must be removed before
        # the registry-only board cleanup can satisfy the foreign key.
        retained_slugs = list(add)
        retained_placeholders = ",".join("?" for _ in retained_slugs)
        conn.execute(
            f"DELETE FROM scores WHERE board_slug NOT IN ({retained_placeholders})",
            retained_slugs,
        )
        conn.execute(
            f"DELETE FROM board_history WHERE board_slug NOT IN ({retained_placeholders})",
            retained_slugs,
        )
        conn.execute(
            f"DELETE FROM boards WHERE slug NOT IN ({placeholders})",
            board_slugs,
        )
