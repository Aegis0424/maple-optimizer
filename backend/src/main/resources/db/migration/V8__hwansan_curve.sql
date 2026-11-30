-- 헥환-데미지 변환표(46직업 헥사 툴팁) 도입: 보스별 H100을 새 곡선으로 다시 맞추고 예전 배율 보정값을 지운다.
-- 이전 보정값(x_scale, hwansan_scale)은 단위가 달라 쓸 수 없으므로 관리자 화면에서 보정 실행을 다시 해야 한다.
UPDATE boss SET x_scale = NULL, curve_k = NULL;
DELETE FROM calibration_sample;
DELETE FROM app_setting WHERE setting_key IN ('hwansan_scale', 'boss_x_scale_default', 'hwansan_calibrated_at', 'ratio_exponent');
INSERT INTO app_setting (setting_key, setting_value, description) VALUES
('sol_erda_piece_basis', '7000000', '헥사 효율 수집 당시 조각값(메소). 툴팁 효율을 최종뎀으로 바꿀 때만 사용')
ON CONFLICT (setting_key) DO UPDATE SET setting_value = EXCLUDED.setting_value;

UPDATE boss SET h100 = 90424 WHERE boss_code = 'chaos_kalos';
UPDATE boss SET h100 = 114338 WHERE boss_code = 'destiny_adversary';
UPDATE boss SET h100 = 129548 WHERE boss_code = 'destiny_bardrix';
UPDATE boss SET h100 = 99570 WHERE boss_code = 'destiny_kaling';
UPDATE boss SET h100 = 90424 WHERE boss_code = 'destiny_kalos';
UPDATE boss SET h100 = 118371 WHERE boss_code = 'destiny_limbo';
UPDATE boss SET h100 = 73149 WHERE boss_code = 'destiny_seren';
UPDATE boss SET h100 = 32470 WHERE boss_code = 'easy_adversary';
UPDATE boss SET h100 = 42131 WHERE boss_code = 'easy_bellona';
UPDATE boss SET h100 = 39011 WHERE boss_code = 'easy_kaling';
UPDATE boss SET h100 = 29334 WHERE boss_code = 'easy_kalos';
UPDATE boss SET h100 = 94724 WHERE boss_code = 'extreme_blackMage';
UPDATE boss SET h100 = 135151 WHERE boss_code = 'extreme_kalos';
UPDATE boss SET h100 = 63758 WHERE boss_code = 'extreme_lotus';
UPDATE boss SET h100 = 104754 WHERE boss_code = 'extreme_seren';
UPDATE boss SET h100 = 107526 WHERE boss_code = 'hard_adversary';
UPDATE boss SET h100 = 129548 WHERE boss_code = 'hard_bardrix';
UPDATE boss SET h100 = 124473 WHERE boss_code = 'hard_bellona';
UPDATE boss SET h100 = 26149 WHERE boss_code = 'hard_blackMage';
UPDATE boss SET h100 = 105432 WHERE boss_code = 'hard_kaling';
UPDATE boss SET h100 = 118371 WHERE boss_code = 'hard_limbo';
UPDATE boss SET h100 = 24292 WHERE boss_code = 'hard_lucid';
UPDATE boss SET h100 = 116970 WHERE boss_code = 'hard_maleficStar';
UPDATE boss SET h100 = 36858 WHERE boss_code = 'hard_seren';
UPDATE boss SET h100 = 51568 WHERE boss_code = 'normal_adversary';
UPDATE boss SET h100 = 104930 WHERE boss_code = 'normal_bardrix';
UPDATE boss SET h100 = 85089 WHERE boss_code = 'normal_bellona';
UPDATE boss SET h100 = 69426 WHERE boss_code = 'normal_kaling';
UPDATE boss SET h100 = 47014 WHERE boss_code = 'normal_kalos';
UPDATE boss SET h100 = 96920 WHERE boss_code = 'normal_limbo';
UPDATE boss SET h100 = 67981 WHERE boss_code = 'normal_maleficStar';
UPDATE boss SET h100 = 25413 WHERE boss_code = 'normal_seren';
