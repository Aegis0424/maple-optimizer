CREATE TABLE app_setting (
    setting_key   TEXT PRIMARY KEY,
    setting_value TEXT NOT NULL,
    description   TEXT,
    updated_at    TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE api_cache (
    cache_key  TEXT PRIMARY KEY,
    body       JSONB NOT NULL,
    fetched_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_api_cache_fetched ON api_cache (fetched_at);

CREATE TABLE set_effect (
    id            SERIAL PRIMARY KEY,
    set_name      TEXT    NOT NULL,
    piece_count   INT     NOT NULL,
    main_sub_stat INT     NOT NULL DEFAULT 0,
    all_stat      INT     NOT NULL DEFAULT 0,
    atk           INT     NOT NULL DEFAULT 0,
    boss          NUMERIC NOT NULL DEFAULT 0,
    ied           NUMERIC NOT NULL DEFAULT 0,
    dmg           NUMERIC NOT NULL DEFAULT 0,
    cd            NUMERIC NOT NULL DEFAULT 0,
    UNIQUE (set_name, piece_count)
);

CREATE TABLE set_keyword (
    keyword  TEXT PRIMARY KEY,
    set_name TEXT    NOT NULL,
    lucky    BOOLEAN NOT NULL DEFAULT FALSE
);

CREATE TABLE listing (
    id             BIGSERIAL PRIMARY KEY,
    item_name      TEXT    NOT NULL,
    slot           TEXT    NOT NULL,
    set_name       TEXT,
    job_group      TEXT    NOT NULL DEFAULT '공용',
    starforce      INT     NOT NULL DEFAULT 0,
    nostar         BOOLEAN NOT NULL DEFAULT FALSE,
    str_flat       INT     NOT NULL DEFAULT 0,
    dex_flat       INT     NOT NULL DEFAULT 0,
    int_flat       INT     NOT NULL DEFAULT 0,
    luk_flat       INT     NOT NULL DEFAULT 0,
    str_pct        NUMERIC NOT NULL DEFAULT 0,
    dex_pct        NUMERIC NOT NULL DEFAULT 0,
    int_pct        NUMERIC NOT NULL DEFAULT 0,
    luk_pct        NUMERIC NOT NULL DEFAULT 0,
    all_pct        NUMERIC NOT NULL DEFAULT 0,
    atk            INT     NOT NULL DEFAULT 0,
    matk           INT     NOT NULL DEFAULT 0,
    atk_pct        NUMERIC NOT NULL DEFAULT 0,
    matk_pct       NUMERIC NOT NULL DEFAULT 0,
    boss           NUMERIC NOT NULL DEFAULT 0,
    ied            NUMERIC NOT NULL DEFAULT 0,
    dmg            NUMERIC NOT NULL DEFAULT 0,
    cd             NUMERIC NOT NULL DEFAULT 0,
    price          BIGINT  NOT NULL,
    world          TEXT    NOT NULL DEFAULT '스카니아',
    scissors       INT     NOT NULL DEFAULT 1 CHECK (scissors >= 1),
    collected_week DATE    NOT NULL,
    demo           BOOLEAN NOT NULL DEFAULT FALSE,
    created_at     TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_listing_week ON listing (collected_week);
CREATE INDEX idx_listing_slot ON listing (slot);

CREATE TABLE material_price (
    item_name      TEXT NOT NULL,
    collected_week DATE NOT NULL,
    unit_price     BIGINT NOT NULL,
    demo           BOOLEAN NOT NULL DEFAULT FALSE,
    PRIMARY KEY (item_name, collected_week)
);

CREATE TABLE boss (
    id            SERIAL PRIMARY KEY,
    name          TEXT    NOT NULL,
    difficulty    TEXT    NOT NULL,
    pdr           INT     NOT NULL DEFAULT 300,
    h100          NUMERIC,
    min_low       NUMERIC NOT NULL DEFAULT 1.10,
    min_high      NUMERIC NOT NULL DEFAULT 1.20,
    safe_low      NUMERIC NOT NULL DEFAULT 1.50,
    safe_high     NUMERIC NOT NULL DEFAULT 1.60,
    note          TEXT,
    demo          BOOLEAN NOT NULL DEFAULT FALSE,
    sort_order    INT     NOT NULL DEFAULT 0,
    UNIQUE (name, difficulty)
);

CREATE TABLE calibration_sample (
    id             BIGSERIAL PRIMARY KEY,
    character_name TEXT    NOT NULL,
    job            TEXT,
    boss_id        INT     NOT NULL REFERENCES boss (id) ON DELETE CASCADE,
    site_ratio     NUMERIC NOT NULL,
    site_hwansan   NUMERIC,
    our_x          NUMERIC NOT NULL,
    our_x_ref      NUMERIC NOT NULL,
    created_at     TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE starforce_rate (
    star       INT PRIMARY KEY,
    success    NUMERIC NOT NULL,
    destroy    NUMERIC NOT NULL,
    cost_lv200 BIGINT  NOT NULL,
    cost_lv250 BIGINT  NOT NULL
);

CREATE TABLE hexa_coef (
    job             TEXT PRIMARY KEY,
    fd_per_fragment NUMERIC NOT NULL,
    source          TEXT
);

CREATE TABLE radiance_watch (
    id         BIGSERIAL PRIMARY KEY,
    email      TEXT   NOT NULL,
    slot       TEXT   NOT NULL,
    min_star   INT    NOT NULL DEFAULT 0,
    potential  TEXT,
    max_price  BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE popup_image (
    id           INT PRIMARY KEY DEFAULT 1 CHECK (id = 1),
    content_type TEXT  NOT NULL,
    data         BYTEA NOT NULL,
    updated_at   TIMESTAMPTZ NOT NULL DEFAULT now()
);
