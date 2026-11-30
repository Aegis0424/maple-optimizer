package com.mapleopt.repo;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public class HexaRepository {

    /** fdPct: 이 단계 강화 시 최종 데미지 증가율(%). */
    public record Step(int order, String core, int from, int to, int erda, int pieces, double fdPct, boolean estimated) {
    }

    private final JdbcTemplate jdbc;

    public HexaRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<Step> steps(String job) {
        return jdbc.query("""
                SELECT step_order, core, lv_from, lv_to, erda, pieces, fd_pct, estimated
                FROM hexa_step WHERE job = ? ORDER BY step_order""",
                (rs, i) -> new Step(rs.getInt("step_order"), rs.getString("core"), rs.getInt("lv_from"),
                        rs.getInt("lv_to"), rs.getInt("erda"), rs.getInt("pieces"), rs.getDouble("fd_pct"),
                        rs.getBoolean("estimated")), job);
    }

    public List<String> jobs() {
        return jdbc.queryForList("SELECT DISTINCT job FROM hexa_step ORDER BY job", String.class);
    }
}
