package com.mapleopt.repo;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.time.OffsetDateTime;
import java.util.Optional;

@Repository
public class AnchorRepository {

    public record Anchor(String characterName, double siteHwansan, double damageRef, OffsetDateTime createdAt) {
    }

    private final JdbcTemplate jdbc;

    public AnchorRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<Anchor> find(String name) {
        return jdbc.query("SELECT * FROM character_anchor WHERE character_name = ?",
                (rs, i) -> new Anchor(rs.getString("character_name"), rs.getDouble("site_hwansan"),
                        rs.getDouble("damage_ref"), rs.getObject("created_at", OffsetDateTime.class)), name)
                .stream().findFirst();
    }

    public void save(String name, double siteHwansan, double damageRef) {
        jdbc.update("""
                INSERT INTO character_anchor (character_name, site_hwansan, damage_ref, created_at) VALUES (?, ?, ?, now())
                ON CONFLICT (character_name) DO UPDATE SET site_hwansan = EXCLUDED.site_hwansan,
                    damage_ref = EXCLUDED.damage_ref, created_at = now()""", name, siteHwansan, damageRef);
    }

    public int delete(String name) {
        return jdbc.update("DELETE FROM character_anchor WHERE character_name = ?", name);
    }
}
