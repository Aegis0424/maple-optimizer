-- 사용자가 입력한 메이플스카우터 헥사환산 기준점. damage_ref는 입력 시점 보스 세팅의 자체 데미지(기준 방어율, 기준점 미반영).
CREATE TABLE IF NOT EXISTS character_anchor (
    character_name TEXT PRIMARY KEY,
    site_hwansan   NUMERIC     NOT NULL,
    damage_ref     NUMERIC     NOT NULL,
    created_at     TIMESTAMPTZ NOT NULL DEFAULT now()
);
