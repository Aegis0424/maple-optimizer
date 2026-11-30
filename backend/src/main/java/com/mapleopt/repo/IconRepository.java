package com.mapleopt.repo;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** 아이템명 → 아이콘 URL. 넥슨 API 장비 응답과 매물 CSV의 icon_url 컬럼으로 채운다. */
@Repository
public class IconRepository {

    private final JdbcTemplate jdbc;

    public IconRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void upsertAll(Map<String, String> icons) {
        if (icons.isEmpty()) return;
        List<Object[]> rows = new ArrayList<>();
        icons.forEach((k, v) -> {
            if (k != null && !k.isBlank() && v != null && !v.isBlank()) rows.add(new Object[]{k, v});
        });
        jdbc.batchUpdate("""
                INSERT INTO item_icon (item_name, icon_url, updated_at) VALUES (?, ?, now())
                ON CONFLICT (item_name) DO UPDATE SET icon_url = EXCLUDED.icon_url, updated_at = now()""", rows);
    }

    public Map<String, String> lookup(Collection<String> names) {
        Map<String, String> out = new HashMap<>();
        if (names.isEmpty()) return out;
        String in = String.join(",", java.util.Collections.nCopies(names.size(), "?"));
        jdbc.query("SELECT item_name, icon_url FROM item_icon WHERE item_name IN (" + in + ")",
                rs -> {
                    out.put(rs.getString(1), rs.getString(2));
                }, names.toArray());
        return out;
    }
}
