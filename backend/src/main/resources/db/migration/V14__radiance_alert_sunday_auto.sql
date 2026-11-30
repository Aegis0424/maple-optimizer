-- 광휘 알림 실제 서비스: 관리 토큰, 직업·주스탯% 조건, 알림 기록
ALTER TABLE radiance_watch ADD COLUMN IF NOT EXISTS token TEXT;
ALTER TABLE radiance_watch ADD COLUMN IF NOT EXISTS job_group TEXT;
ALTER TABLE radiance_watch ADD COLUMN IF NOT EXISTS min_pct NUMERIC;
ALTER TABLE radiance_watch ADD COLUMN IF NOT EXISTS active BOOLEAN NOT NULL DEFAULT TRUE;
ALTER TABLE radiance_watch ALTER COLUMN email DROP NOT NULL;
UPDATE radiance_watch SET token = md5(random()::text || id::text || clock_timestamp()::text) WHERE token IS NULL;
CREATE UNIQUE INDEX IF NOT EXISTS radiance_watch_token_idx ON radiance_watch (token);

CREATE TABLE IF NOT EXISTS radiance_hit (
    id             BIGSERIAL PRIMARY KEY,
    watch_id       BIGINT  NOT NULL REFERENCES radiance_watch (id) ON DELETE CASCADE,
    listing_id     BIGINT  NOT NULL,
    item_name      TEXT    NOT NULL,
    slot           TEXT,
    starforce      INT,
    main_pct       NUMERIC,
    price          BIGINT,
    world          TEXT,
    collected_week DATE,
    found_at       TIMESTAMPTZ NOT NULL DEFAULT now(),
    emailed        BOOLEAN NOT NULL DEFAULT FALSE,
    UNIQUE (watch_id, listing_id)
);

-- 썬데이 메이플 팝업: 넥슨 이벤트 공지 자동 감지
INSERT INTO app_setting (setting_key, setting_value, description) VALUES
('sunday_popup_auto', 'true', '넥슨 이벤트 공지에 썬데이 메이플이 올라오면 시작 이틀 전부터 종료까지 자동으로 팝업 노출')
ON CONFLICT (setting_key) DO NOTHING;
