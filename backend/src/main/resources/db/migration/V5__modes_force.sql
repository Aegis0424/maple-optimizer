-- 챔피언 난이도 제외, 메이플스카우터 상태 기준(최소컷 90% / 솔플 가능 110% / 여유컷 200%),
-- 보스 레벨·요구 포스·최대 파티 인원, 주요 모드 4종

DELETE FROM boss WHERE boss_code LIKE 'champion\_%';

ALTER TABLE boss ADD COLUMN boss_level INT;
ALTER TABLE boss ADD COLUMN req_arcane INT NOT NULL DEFAULT 0;
ALTER TABLE boss ADD COLUMN req_authentic INT NOT NULL DEFAULT 0;
ALTER TABLE boss ADD COLUMN max_party INT NOT NULL DEFAULT 6;
ALTER TABLE boss ADD COLUMN force_verified BOOLEAN NOT NULL DEFAULT FALSE;

UPDATE boss SET min_low = 0.90, min_high = 1.10, safe_low = 2.00, safe_high = 2.00;

-- (boss_code, 레벨, 아케인, 어센틱, 최대 파티, 출처 확인 여부)
UPDATE boss b SET boss_level = v.lv, req_arcane = v.arc, req_authentic = v.aut, max_party = v.party,
                  force_verified = v.ok,
                  note = CASE WHEN v.ok THEN '요구 포스·레벨: 메이플 위키 확인' ELSE '요구 포스·레벨: 추정값, 확인 필요' END
FROM (VALUES
  ('hard_lucid',          230, 360,    0, 6, FALSE),
  ('hard_blackMage',      275, 1320,   0, 6, FALSE),
  ('extreme_blackMage',   280, 1320,   0, 6, FALSE),
  ('normal_seren',        270,    0, 200, 6, FALSE),
  ('hard_seren',          275,    0, 200, 6, FALSE),
  ('extreme_seren',       280,    0, 200, 6, FALSE),
  ('destiny_seren',       275,    0, 200, 1, FALSE),
  ('easy_kalos',          270,    0, 200, 6, FALSE),
  ('normal_kalos',        280,    0, 250, 6, FALSE),
  ('chaos_kalos',         280,    0, 300, 6, FALSE),
  ('extreme_kalos',       280,    0, 440, 6, FALSE),
  ('destiny_kalos',       280,    0, 300, 1, FALSE),
  ('easy_kaling',         275,    0, 230, 6, TRUE),
  ('normal_kaling',       285,    0, 330, 6, TRUE),
  ('hard_kaling',         285,    0, 350, 6, TRUE),
  ('extreme_kaling',      285,    0, 480, 6, FALSE),
  ('destiny_kaling',      285,    0, 350, 1, FALSE),
  ('easy_adversary',      270,    0, 220, 3, TRUE),
  ('normal_adversary',    280,    0, 320, 3, TRUE),
  ('hard_adversary',      285,    0, 340, 3, TRUE),
  ('extreme_adversary',   290,    0, 460, 3, TRUE),
  ('destiny_adversary',   285,    0, 340, 1, FALSE),
  ('extreme_lotus',       285,    0,   0, 6, FALSE),
  ('normal_maleficStar',  285,    0, 400, 3, FALSE),
  ('hard_maleficStar',    285,    0, 500, 3, FALSE),
  ('easy_bellona',        280,    0, 400, 3, FALSE),
  ('normal_bellona',      285,    0, 500, 3, FALSE),
  ('hard_bellona',        290,    0, 550, 3, FALSE),
  ('normal_limbo',        285,    0, 500, 3, TRUE),
  ('hard_limbo',          285,    0, 500, 3, TRUE),
  ('destiny_limbo',       285,    0, 500, 1, FALSE),
  ('normal_bardrix',      290,    0, 700, 3, TRUE),
  ('hard_bardrix',        290,    0, 700, 3, TRUE),
  ('destiny_bardrix',     290,    0, 700, 1, FALSE),
  ('normal_jupiter',      295,    0, 760, 3, FALSE)
) AS v(code, lv, arc, aut, party, ok)
WHERE b.boss_code = v.code;

UPDATE boss SET max_party = 1 WHERE difficulty = '데스티니';

CREATE TABLE boss_mode (
    id            SERIAL PRIMARY KEY,
    name          TEXT   NOT NULL,
    description   TEXT,
    boss_codes    TEXT[] NOT NULL,
    party_options INT[]  NOT NULL,
    sort_order    INT    NOT NULL DEFAULT 0
);

INSERT INTO boss_mode (name, description, boss_codes, party_options, sort_order) VALUES
  ('노말 흉성 · 익스트림 스우', '솔플 또는 2인 세팅', ARRAY['normal_maleficStar', 'extreme_lotus'], ARRAY[1, 2], 10),
  ('카오스 칼로스 · 노말 벨로나', '2인 세팅', ARRAY['chaos_kalos', 'normal_bellona'], ARRAY[2], 20),
  ('데스티니 카링', '데티카링 컷 (솔플)', ARRAY['destiny_kaling'], ARRAY[1], 30),
  ('익스트림 세렌 · 하드 대적자 · 하드 카링', '3인 세팅', ARRAY['extreme_seren', 'hard_adversary', 'hard_kaling'], ARRAY[3], 40);
