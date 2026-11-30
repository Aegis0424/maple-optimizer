package com.mapleopt.repo;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public class BossRepository {

    public record Boss(int id, String bossCode, String name, String difficulty, int pdr, Double h100, Double curveK,
                       Double lnScale, int sampleCount, String iconUrl, double minLow, double minHigh,
                       double safeLow, double safeHigh, String note, boolean demo, int sortOrder,
                       Integer bossLevel, int reqArcane, int reqAuthentic, int maxParty, boolean forceVerified) {

        public String label() {
            return difficulty + " " + name;
        }

        public boolean destiny() {
            return "데스티니".equals(difficulty);
        }
    }

    public record Mode(int id, String name, String description, List<String> bossCodes, List<Integer> partyOptions,
                       int sortOrder) {
    }

    private static final RowMapper<Boss> MAPPER = (rs, i) -> new Boss(
            rs.getInt("id"), rs.getString("boss_code"), rs.getString("name"), rs.getString("difficulty"),
            rs.getInt("pdr"),
            rs.getObject("h100") == null ? null : rs.getDouble("h100"),
            rs.getObject("curve_k") == null ? null : rs.getDouble("curve_k"),
            rs.getObject("x_scale") == null ? null : rs.getDouble("x_scale"),
            rs.getInt("sample_count"), rs.getString("icon_url"),
            rs.getDouble("min_low"), rs.getDouble("min_high"), rs.getDouble("safe_low"), rs.getDouble("safe_high"),
            rs.getString("note"), rs.getBoolean("demo"), rs.getInt("sort_order"),
            rs.getObject("boss_level") == null ? null : rs.getInt("boss_level"),
            rs.getInt("req_arcane"), rs.getInt("req_authentic"), rs.getInt("max_party"), rs.getBoolean("force_verified"));

    private final JdbcTemplate jdbc;

    public BossRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<Boss> all() {
        return jdbc.query("SELECT * FROM boss ORDER BY sort_order, id", MAPPER);
    }

    public Optional<Boss> find(int id) {
        return jdbc.query("SELECT * FROM boss WHERE id = ?", MAPPER, id).stream().findFirst();
    }

    public Optional<Boss> findByCode(String code) {
        return jdbc.query("SELECT * FROM boss WHERE boss_code = ?", MAPPER, code).stream().findFirst();
    }

    public int create(Boss b) {
        return jdbc.update("""
                        INSERT INTO boss (boss_code, name, difficulty, pdr, h100, curve_k, icon_url, min_low, min_high,
                          safe_low, safe_high, note, demo, sort_order, boss_level, req_arcane, req_authentic, max_party)
                        VALUES (?,?,?,?,?,?,?,?,?,?,?,?,FALSE,?,?,?,?,?)""",
                blankToNull(b.bossCode()), b.name(), b.difficulty(), b.pdr(), b.h100(), b.curveK(), blankToNull(b.iconUrl()),
                b.minLow(), b.minHigh(), b.safeLow(), b.safeHigh(), b.note(), b.sortOrder(), b.bossLevel(),
                b.reqArcane(), b.reqAuthentic(), b.maxParty() <= 0 ? 6 : b.maxParty());
    }

    public int update(int id, Boss b) {
        return jdbc.update("""
                        UPDATE boss SET name=?, difficulty=?, pdr=?, h100=?, curve_k=?, icon_url=?, min_low=?, min_high=?,
                          safe_low=?, safe_high=?, note=?, sort_order=?, boss_level=?, req_arcane=?, req_authentic=?,
                          max_party=?, force_verified=? WHERE id=?""",
                b.name(), b.difficulty(), b.pdr(), b.h100(), b.curveK(), blankToNull(b.iconUrl()), b.minLow(), b.minHigh(),
                b.safeLow(), b.safeHigh(), b.note(), b.sortOrder(), b.bossLevel(), b.reqArcane(), b.reqAuthentic(),
                b.maxParty() <= 0 ? 6 : b.maxParty(), b.forceVerified(), id);
    }

    public void insertFromCode(String code, String name, String difficulty, int pdr, String iconUrl, int sortOrder) {
        jdbc.update("""
                INSERT INTO boss (boss_code, name, difficulty, pdr, icon_url, sort_order, note)
                VALUES (?,?,?,?,?,?, '보스컷 업로드로 자동 추가. 이름·방어율 확인 필요')
                ON CONFLICT DO NOTHING""", code, name, difficulty, pdr, iconUrl, sortOrder);
    }

    public void updateCurve(int id, double h100, int sampleCount) {
        jdbc.update("UPDATE boss SET h100 = ?, sample_count = ?, demo = FALSE WHERE id = ?", h100, sampleCount, id);
    }

    public void updateH100(int id, double h100) {
        jdbc.update("UPDATE boss SET h100 = ?, demo = FALSE WHERE id = ?", h100, id);
    }

    /** x_scale 열에 ln(사이트 G / 자체 데미지) 보정값을 저장한다. */
    public void updateLnScale(int id, Double lnScale) {
        jdbc.update("UPDATE boss SET x_scale = ? WHERE id = ?", lnScale, id);
    }

    public void resortByH100() {
        jdbc.update("""
                UPDATE boss b SET sort_order = s.rn * 10
                FROM (SELECT id, row_number() OVER (ORDER BY h100 NULLS LAST, id) AS rn FROM boss) s
                WHERE b.id = s.id""");
    }

    public List<Mode> modes() {
        return jdbc.query("SELECT * FROM boss_mode ORDER BY sort_order, id", (rs, i) -> new Mode(
                rs.getInt("id"), rs.getString("name"), rs.getString("description"),
                List.of((String[]) rs.getArray("boss_codes").getArray()),
                java.util.Arrays.stream((Integer[]) rs.getArray("party_options").getArray()).toList(),
                rs.getInt("sort_order")));
    }

    public Optional<Mode> mode(int id) {
        return modes().stream().filter(m -> m.id() == id).findFirst();
    }

    public int delete(int id) {
        return jdbc.update("DELETE FROM boss WHERE id = ?", id);
    }

    public int clearDemo() {
        return jdbc.update("UPDATE boss SET h100 = NULL, demo = FALSE WHERE demo");
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s;
    }
}
