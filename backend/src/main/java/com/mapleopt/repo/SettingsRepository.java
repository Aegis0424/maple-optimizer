package com.mapleopt.repo;

import com.mapleopt.calc.RefSpec;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Repository
public class SettingsRepository {

    public record Setting(String key, String value, String description) {
    }

    private final JdbcTemplate jdbc;

    public SettingsRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<Setting> all() {
        return jdbc.query("SELECT setting_key, setting_value, description FROM app_setting ORDER BY setting_key",
                (rs, i) -> new Setting(rs.getString(1), rs.getString(2), rs.getString(3)));
    }

    public Map<String, String> asMap() {
        Map<String, String> m = new LinkedHashMap<>();
        all().forEach(s -> m.put(s.key(), s.value()));
        return m;
    }

    public String get(String key, String def) {
        List<String> v = jdbc.queryForList("SELECT setting_value FROM app_setting WHERE setting_key = ?", String.class, key);
        return v.isEmpty() ? def : v.get(0);
    }

    public double getDouble(String key, double def) {
        try {
            return Double.parseDouble(get(key, String.valueOf(def)));
        } catch (NumberFormatException e) {
            return def;
        }
    }

    public boolean getBool(String key) {
        return Boolean.parseBoolean(get(key, "false"));
    }

    public void put(String key, String value) {
        jdbc.update("""
                INSERT INTO app_setting (setting_key, setting_value, updated_at) VALUES (?, ?, now())
                ON CONFLICT (setting_key) DO UPDATE SET setting_value = EXCLUDED.setting_value, updated_at = now()
                """, key, value);
    }

    public RefSpec refSpec() {
        return new RefSpec(getDouble("ref_atk", 2500), getDouble("ref_dmg_boss", 300), getDouble("ref_cd", 85),
                getDouble("ref_ied", 93), getDouble("ref_pdr", 300), getDouble("ref_sub", 4000));
    }
}
