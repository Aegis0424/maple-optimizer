package com.mapleopt.service;

import com.mapleopt.calc.CharacterModel;
import com.mapleopt.calc.RefSpec;
import com.mapleopt.repo.BossRepository;
import com.mapleopt.repo.BossRepository.Boss;
import com.mapleopt.repo.MiscRepository;
import com.mapleopt.repo.SettingsRepository;
import com.mapleopt.web.ApiException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 메이플스카우터 보스컷 CSV(개발자도구 스크립트 출력)를 받아 표본으로 저장하고 보스 배율 곡선을 다시 맞춘다. */
@Service
public class BossCutService {

    private static final Logger log = LoggerFactory.getLogger(BossCutService.class);
    private static final ZoneId KST = ZoneId.of("Asia/Seoul");

    static final Map<String, String> BOSS_NAMES = Map.ofEntries(
            Map.entry("adversary", "최초의 대적자"), Map.entry("kaling", "카링"), Map.entry("seren", "선택받은 세렌"),
            Map.entry("blackMage", "검은 마법사"), Map.entry("kalos", "감시자 칼로스"), Map.entry("lotus", "스우"),
            Map.entry("verusHilla", "진 힐라"), Map.entry("lucid", "루시드"), Map.entry("maleficStar", "찬란한 흉성"),
            Map.entry("limbo", "림보"), Map.entry("bardrix", "발드릭스"), Map.entry("bellona", "벨로나"),
            Map.entry("jupiter", "유피테르"), Map.entry("will", "윌"), Map.entry("darknell", "듄켈"),
            Map.entry("guardianAngelSlime", "가디언 엔젤 슬라임"), Map.entry("damien", "데미안"));
    static final Map<String, String> DIFFS = Map.of("easy", "이지", "normal", "노말", "hard", "하드", "chaos", "카오스",
            "extreme", "익스트림", "champion", "챔피언", "destiny", "데스티니");

    public record Sample(String nickname, String bossCode, String status, double statValue, double percent,
                         OffsetDateTime crawledAt) {
    }

    private final JdbcTemplate jdbc;
    private final BossRepository bosses;
    private final SettingsRepository settings;
    private final CharacterService characters;
    private final MiscRepository misc;
    private final BossMath bossMath;

    public BossCutService(JdbcTemplate jdbc, BossRepository bosses, SettingsRepository settings,
                          CharacterService characters, MiscRepository misc, BossMath bossMath) {
        this.bossMath = bossMath;
        this.jdbc = jdbc;
        this.bosses = bosses;
        this.settings = settings;
        this.characters = characters;
        this.misc = misc;
    }

    public Map<String, Object> importFiles(List<Map.Entry<String, InputStream>> files) throws IOException {
        int inserted = 0;
        int duplicated = 0;
        int skipped = 0;
        List<String> errors = new ArrayList<>();
        for (Map.Entry<String, InputStream> f : files) {
            List<Sample> parsed = parse(f.getValue(), f.getKey(), errors);
            for (Sample s : parsed) {
                ensureBoss(s.bossCode());
                int n = jdbc.update("""
                                INSERT INTO boss_cut_sample (nickname, boss_code, status, stat_value, percent, crawled_at, source)
                                VALUES (?,?,?,?,?,?,?) ON CONFLICT DO NOTHING""",
                        s.nickname(), s.bossCode(), s.status(), s.statValue(), s.percent(),
                        Timestamp.from(s.crawledAt().toInstant()), f.getKey());
                if (n > 0) inserted++;
                else duplicated++;
            }
            if (parsed.isEmpty()) skipped++;
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("files", files.size());
        out.put("inserted", inserted);
        out.put("duplicated", duplicated);
        out.put("emptyFiles", skipped);
        out.put("errors", errors);
        out.put("fit", refit());
        return out;
    }

    List<Sample> parse(InputStream in, String fileName, List<String> errors) throws IOException {
        BufferedReader br = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
        String headerLine = br.readLine();
        List<Sample> out = new ArrayList<>();
        if (headerLine == null) {
            errors.add(fileName + ": 빈 파일");
            return out;
        }
        List<String> header = csv(headerLine.replace("﻿", ""));
        Map<String, Integer> idx = new HashMap<>();
        for (int i = 0; i < header.size(); i++) idx.put(header.get(i).trim(), i);
        for (String need : List.of("nickname", "status", "stat_value", "percent", "img_src", "crawled_at")) {
            if (!idx.containsKey(need)) {
                errors.add(fileName + ": 컬럼 없음 " + need + " (메이플스카우터 보스컷 스크립트 CSV인지 확인)");
                return out;
            }
        }
        String line;
        int lineNo = 1;
        while ((line = br.readLine()) != null) {
            lineNo++;
            if (line.isBlank()) continue;
            List<String> c = csv(line);
            try {
                if (idx.containsKey("badges") && !get(c, idx, "badges").isBlank()) continue;
                String img = get(c, idx, "img_src");
                String code = img.substring(img.lastIndexOf('/') + 1).replace(".png", "");
                if (!code.contains("_") || code.startsWith("champion_")) continue;
                String value = get(c, idx, "stat_value").replace(",", "");
                String pct = get(c, idx, "percent").replace("%", "");
                if (value.isBlank() || pct.isBlank()) continue;
                out.add(new Sample(get(c, idx, "nickname"), code, get(c, idx, "status"),
                        Double.parseDouble(value), Double.parseDouble(pct),
                        OffsetDateTime.parse(get(c, idx, "crawled_at"))));
            } catch (RuntimeException e) {
                errors.add(fileName + " " + lineNo + "행: " + e.getMessage());
            }
        }
        return out;
    }

    private void ensureBoss(String code) {
        if (bosses.findByCode(code).isPresent()) return;
        String[] p = code.split("_", 2);
        String diff = DIFFS.getOrDefault(p[0], p[0]);
        String name = BOSS_NAMES.getOrDefault(p[1], p[1]);
        bosses.insertFromCode(code, name, diff, 380, "https://maplescouter.com/bossIcon/" + code + ".png", 9999);
    }

    /** 헥환-데미지 변환표로 보스별 H100(배율 100%가 되는 헥환)을 다시 계산한다. */
    public Map<String, Object> refit() {
        List<Sample> all = allSamples();
        Map<String, List<Sample>> byBoss = new LinkedHashMap<>();
        for (Sample s : all) {
            if (s.statValue() > 0 && s.percent() > 0) byBoss.computeIfAbsent(s.bossCode(), x -> new ArrayList<>()).add(s);
        }
        var hw = bossMath.hw();
        List<Map<String, Object>> rows = new ArrayList<>();
        List<Double> errs = new ArrayList<>();
        for (Map.Entry<String, List<Sample>> e : byBoss.entrySet()) {
            Boss b = bosses.findByCode(e.getKey()).orElse(null);
            if (b == null) continue;
            List<Sample> rs = e.getValue();
            double lnG100 = 0;
            for (Sample s : rs) lnG100 += hw.lnG(s.statValue()) - Math.log(s.percent() / 100.0);
            lnG100 /= rs.size();
            double maxErr = 0;
            for (Sample s : rs) {
                double pred = 100 * Math.exp(hw.lnG(s.statValue()) - lnG100);
                double err = Math.abs(s.percent() / pred - 1);
                errs.add(err);
                maxErr = Math.max(maxErr, err);
            }
            double h = hw.h(lnG100);
            bosses.updateCurve(b.id(), h, rs.size());
            Map<String, Object> r = new LinkedHashMap<>();
            r.put("bossCode", e.getKey());
            r.put("boss", b.label());
            r.put("samples", rs.size());
            r.put("h100", Math.round(h));
            r.put("maxErrorPct", Math.round(maxErr * 1000) / 10.0);
            rows.add(r);
        }
        bosses.resortByH100();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("model", "헥환-데미지 변환표");
        out.put("medianErrorPct", errs.isEmpty() ? null : Math.round(median(errs) * 1000) / 10.0);
        out.put("samples", all.size());
        out.put("bosses", rows);
        return out;
    }

    /**
     * 표본 캐릭터를 넥슨 API로 다시 불러 자체 데미지를 구하고, 스카우터 헥환을 데미지 단위(G)로 바꾼 값과의 비율(로그)을 맞춘다.
     * 상단 헥환용 공통값은 캐릭터별 보스 헥환 중앙값과 기준 스펙(방어율 300%, 포스 미반영) 데미지로,
     * 보스별 값은 그 보스의 방어율·포스(최대 대비)를 반영한 데미지로 맞춘다.
     * 표본 수집 시점과 캐릭터 상태를 맞추기 위해 수집일(KST) 전날 데이터를 조회한다.
     */
    public Map<String, Object> calibrate() {
        List<Sample> all = allSamples();
        Map<String, List<Sample>> byChar = new LinkedHashMap<>();
        for (Sample s : all) {
            LocalDate d = s.crawledAt().atZoneSameInstant(KST).toLocalDate().minusDays(1);
            byChar.computeIfAbsent(s.nickname() + "|" + d, x -> new ArrayList<>()).add(s);
        }
        RefSpec ref = settings.refSpec();
        var hw = bossMath.hw();
        Map<String, Boss> bossByCode = new HashMap<>();
        for (Boss b : bosses.all()) if (b.bossCode() != null) bossByCode.put(b.bossCode(), b);

        jdbc.update("DELETE FROM calibration_sample WHERE source = 'bosscut'");
        Map<Integer, List<Double>> perBoss = new HashMap<>();
        List<Double> perSample = new ArrayList<>();
        List<Double> refLn = new ArrayList<>();
        List<Map<String, Object>> chars = new ArrayList<>();
        List<double[]> charRef = new ArrayList<>();
        List<String> failures = new ArrayList<>();
        boolean limited = false;
        for (Map.Entry<String, List<Sample>> e : byChar.entrySet()) {
            String[] key = e.getKey().split("\\|");
            String name = key[0];
            String date = key[1];
            try {
                CharacterService.Core core = characters.load(name, null, false, false, date);
                CharacterModel m = core.model();
                double dRef = m.damage(m.baseItems(), 0, (int) ref.pdrPct(), 1.0);
                List<Double> stats = new ArrayList<>();
                int n = 0;
                for (Sample s : e.getValue()) {
                    stats.add(s.statValue());
                    Boss b = bossByCode.get(s.bossCode());
                    if (b == null) continue;
                    double d = m.damage(m.baseItems(), 0, b.pdr(), bossMath.force(b, m.window()).rel());
                    if (d <= 0) continue;
                    double ln = hw.lnG(s.statValue()) - Math.log(d);
                    perBoss.computeIfAbsent(b.id(), x -> new ArrayList<>()).add(ln);
                    perSample.add(ln);
                    n++;
                    misc.addSample(core.name(), core.job().name(), b.id(), s.percent(), s.statValue(), d, dRef, "bosscut");
                }
                double site = median(stats);
                if (dRef > 0) {
                    refLn.add(hw.lnG(site) - Math.log(dRef));
                    charRef.add(new double[]{site, dRef});
                }
                Map<String, Object> r = new LinkedHashMap<>();
                r.put("nickname", core.name());
                r.put("job", core.job().name());
                r.put("date", date);
                r.put("samples", n);
                r.put("siteHwansan", Math.round(site));
                chars.add(r);
            } catch (ApiException ex) {
                failures.add(name + " (" + date + "): " + ex.getMessage());
                if (ex.getStatus().value() == 429) {
                    limited = true;
                    break;
                }
            } catch (RuntimeException ex) {
                log.warn("calibrate {} failed", name, ex);
                failures.add(name + " (" + date + "): " + ex.getMessage());
            }
        }
        Map<String, Object> out = new LinkedHashMap<>();
        int total = byChar.size();
        int need = Math.max(5, (int) Math.ceil(total * 0.6));
        out.put("done", refLn.size());
        out.put("total", total);
        boolean enough = refLn.size() >= need;
        if (enough) {
            double g = median(refLn);
            settings.put("ln_damage_scale", String.valueOf(g));
            settings.put("hwansan_calibrated_at", OffsetDateTime.now(KST).toString());
            out.put("lnScale", round4(g));
            List<Double> errs = new ArrayList<>();
            for (int i = 0; i < chars.size() && i < charRef.size(); i++) {
                double ours = hw.h(g + Math.log(charRef.get(i)[1]));
                double err = ours / charRef.get(i)[0] - 1;
                errs.add(Math.abs(err));
                chars.get(i).put("ourHwansan", Math.round(ours));
                chars.get(i).put("diffPct", Math.round(err * 1000) / 10.0);
            }
            out.put("medianDiffPct", Math.round(median(errs) * 1000) / 10.0);
        }
        if (!enough) {
            out.put("message", total + "명 중 " + refLn.size() + "명만 불러와 보정값을 저장하지 않았습니다(최소 " + need + "명). "
                    + (limited ? "넥슨 API 호출 한도에 걸렸습니다. 몇 분 뒤 다시 실행하면 이미 불러온 캐릭터는 저장된 응답을 써서 남은 캐릭터부터 이어집니다."
                    : "아래 실패 사유를 확인하세요."));
        } else {
            out.put("message", total + "명 중 " + refLn.size() + "명으로 보정값을 저장했습니다." + (failures.isEmpty() ? "" : " 실패 " + failures.size() + "명."));
        }
        if (enough && !perSample.isEmpty()) {
            double bg = median(perSample);
            settings.put("boss_ln_scale_default", String.valueOf(bg));
        }
        List<Map<String, Object>> bossRows = new ArrayList<>();
        for (Boss b : enough ? bosses.all() : List.<Boss>of()) {
            List<Double> v = perBoss.get(b.id());
            if (v == null || v.isEmpty()) continue;
            double med = median(v);
            bosses.updateLnScale(b.id(), med);
            List<Double> dev = new ArrayList<>();
            for (double x : v) dev.add(Math.abs(x - med));
            bossRows.add(Map.of("boss", b.label(), "samples", v.size(), "lnScale", round4(med),
                    "spreadPct", Math.round((Math.exp(1.4826 * median(dev)) - 1) * 1000) / 10.0));
        }
        out.put("characters", chars);
        out.put("bosses", bossRows);
        out.put("failures", failures);
        return out;
    }

    public Map<String, Object> summary() {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("samples", jdbc.queryForObject("SELECT count(*) FROM boss_cut_sample", Long.class));
        out.put("characters", jdbc.queryForList("""
                SELECT nickname, count(*) AS samples, max(crawled_at) AS crawled_at
                FROM boss_cut_sample GROUP BY nickname ORDER BY nickname"""));
        out.put("model", "헥환-데미지 변환표");
        out.put("lnScale", round4(bossMath.globalLnScale()));
        out.put("calibratedAt", settings.get("hwansan_calibrated_at", ""));
        return out;
    }

    public int deleteNickname(String nickname) {
        int n = jdbc.update("DELETE FROM boss_cut_sample WHERE nickname = ?", nickname);
        refit();
        return n;
    }

    private List<Sample> allSamples() {
        return jdbc.query("SELECT * FROM boss_cut_sample", (rs, i) -> new Sample(
                rs.getString("nickname"), rs.getString("boss_code"), rs.getString("status"),
                rs.getDouble("stat_value"), rs.getDouble("percent"),
                rs.getObject("crawled_at", OffsetDateTime.class)));
    }

    private static String get(List<String> c, Map<String, Integer> idx, String k) {
        Integer i = idx.get(k);
        return i == null || i >= c.size() ? "" : c.get(i).trim();
    }

    static List<String> csv(String line) {
        List<String> out = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        boolean q = false;
        for (int i = 0; i < line.length(); i++) {
            char ch = line.charAt(i);
            if (q) {
                if (ch == '"') {
                    if (i + 1 < line.length() && line.charAt(i + 1) == '"') {
                        cur.append('"');
                        i++;
                    } else {
                        q = false;
                    }
                } else {
                    cur.append(ch);
                }
            } else if (ch == '"') {
                q = true;
            } else if (ch == ',') {
                out.add(cur.toString());
                cur.setLength(0);
            } else {
                cur.append(ch);
            }
        }
        out.add(cur.toString());
        return out;
    }

    private static double round4(double v) {
        return Math.round(v * 10000) / 10000.0;
    }

    static double median(List<Double> v) {
        List<Double> s = new ArrayList<>(v);
        s.sort(Double::compare);
        int n = s.size();
        return n % 2 == 1 ? s.get(n / 2) : (s.get(n / 2 - 1) + s.get(n / 2)) / 2.0;
    }

    static double relativeSpread(List<Double> v, double med) {
        if (v.size() < 2 || med == 0) return 0;
        List<Double> dev = new ArrayList<>();
        for (double x : v) dev.add(Math.abs(x - med));
        return 1.4826 * median(dev) / med;
    }
}
