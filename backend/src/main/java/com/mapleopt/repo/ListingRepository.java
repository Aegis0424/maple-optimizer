package com.mapleopt.repo;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import java.sql.Date;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

@Repository
public class ListingRepository {

    public record Listing(long id, String itemName, String slot, String setName, String jobGroup, int starforce,
                          boolean nostar, int strFlat, int dexFlat, int intFlat, int lukFlat,
                          double strPct, double dexPct, double intPct, double lukPct, double allPct,
                          int atk, int matk, double atkPct, double matkPct, double boss, double ied, double dmg,
                          double cd, long price, String world, int scissors, LocalDate collectedWeek, boolean demo) {
    }

    private static final String COLS = """
            id, item_name, slot, set_name, job_group, starforce, nostar, str_flat, dex_flat, int_flat, luk_flat,
            str_pct, dex_pct, int_pct, luk_pct, all_pct, atk, matk, atk_pct, matk_pct, boss, ied, dmg, cd,
            price, world, scissors, collected_week, demo""";

    private static final RowMapper<Listing> MAPPER = (rs, i) -> new Listing(
            rs.getLong("id"), rs.getString("item_name"), rs.getString("slot"), rs.getString("set_name"),
            rs.getString("job_group"), rs.getInt("starforce"), rs.getBoolean("nostar"),
            rs.getInt("str_flat"), rs.getInt("dex_flat"), rs.getInt("int_flat"), rs.getInt("luk_flat"),
            rs.getDouble("str_pct"), rs.getDouble("dex_pct"), rs.getDouble("int_pct"), rs.getDouble("luk_pct"),
            rs.getDouble("all_pct"), rs.getInt("atk"), rs.getInt("matk"), rs.getDouble("atk_pct"),
            rs.getDouble("matk_pct"), rs.getDouble("boss"), rs.getDouble("ied"), rs.getDouble("dmg"),
            rs.getDouble("cd"), rs.getLong("price"), rs.getString("world"), rs.getInt("scissors"),
            rs.getDate("collected_week").toLocalDate(), rs.getBoolean("demo"));

    private final JdbcTemplate jdbc;

    public ListingRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<LocalDate> latestWeek() {
        List<Date> d = jdbc.queryForList("SELECT max(collected_week) FROM listing", Date.class);
        return d.isEmpty() || d.get(0) == null ? Optional.empty() : Optional.of(d.get(0).toLocalDate());
    }

    public List<Listing> byWeek(LocalDate week) {
        return jdbc.query("SELECT " + COLS + " FROM listing WHERE collected_week = ? ORDER BY slot, price",
                MAPPER, Date.valueOf(week));
    }

    public List<Listing> latest() {
        return latestWeek().map(this::byWeek).orElse(List.of());
    }

    public List<Listing> search(String slot, String setName) {
        Optional<LocalDate> week = latestWeek();
        if (week.isEmpty()) return List.of();
        StringBuilder sql = new StringBuilder("SELECT " + COLS + " FROM listing WHERE collected_week = ?");
        List<Object> args = new ArrayList<>();
        args.add(Date.valueOf(week.get()));
        if (slot != null && !slot.isBlank()) {
            sql.append(" AND slot = ?");
            args.add(slot);
        }
        if (setName != null && !setName.isBlank()) {
            sql.append(" AND set_name = ?");
            args.add(setName);
        }
        sql.append(" ORDER BY price LIMIT 500");
        return jdbc.query(sql.toString(), MAPPER, args.toArray());
    }

    public int insert(Listing l) {
        return jdbc.update("""
                        INSERT INTO listing (item_name, slot, set_name, job_group, starforce, nostar, str_flat, dex_flat,
                          int_flat, luk_flat, str_pct, dex_pct, int_pct, luk_pct, all_pct, atk, matk, atk_pct, matk_pct,
                          boss, ied, dmg, cd, price, world, scissors, collected_week, demo)
                        VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,FALSE)""",
                l.itemName(), l.slot(), l.setName(), l.jobGroup(), l.starforce(), l.nostar(), l.strFlat(),
                l.dexFlat(), l.intFlat(), l.lukFlat(), l.strPct(), l.dexPct(), l.intPct(), l.lukPct(), l.allPct(),
                l.atk(), l.matk(), l.atkPct(), l.matkPct(), l.boss(), l.ied(), l.dmg(), l.cd(), l.price(),
                l.world(), l.scissors(), Date.valueOf(l.collectedWeek()));
    }

    public int delete(long id) {
        return jdbc.update("DELETE FROM listing WHERE id = ?", id);
    }

    public int deleteDemo() {
        int n = jdbc.update("DELETE FROM listing WHERE demo");
        n += jdbc.update("DELETE FROM material_price WHERE demo");
        return n;
    }

    public Optional<Long> materialPrice(String itemName) {
        List<Long> v = jdbc.queryForList(
                "SELECT unit_price FROM material_price WHERE item_name = ? ORDER BY collected_week DESC LIMIT 1",
                Long.class, itemName);
        return v.isEmpty() ? Optional.empty() : Optional.of(v.get(0));
    }

    public void upsertMaterial(String itemName, LocalDate week, long unitPrice) {
        jdbc.update("""
                INSERT INTO material_price (item_name, collected_week, unit_price, demo) VALUES (?, ?, ?, FALSE)
                ON CONFLICT (item_name, collected_week) DO UPDATE SET unit_price = EXCLUDED.unit_price, demo = FALSE
                """, itemName, Date.valueOf(week), unitPrice);
    }

    public boolean hasDemo() {
        Integer n = jdbc.queryForObject("SELECT count(*) FROM listing WHERE demo", Integer.class);
        return n != null && n > 0;
    }

    /** 툴팁용 장비 JSON(매물 생성 스크립트가 만든 것). 없으면 빠진다. */
    public java.util.Map<Long, String> details(java.util.Collection<Long> ids) {
        java.util.Map<Long, String> m = new java.util.HashMap<>();
        if (ids.isEmpty()) return m;
        String in = String.join(",", java.util.Collections.nCopies(ids.size(), "?"));
        jdbc.query("SELECT id, detail FROM listing WHERE detail IS NOT NULL AND id IN (" + in + ")",
                rs -> { m.put(rs.getLong("id"), rs.getString("detail")); }, ids.toArray());
        return m;
    }
}
