package com.mapleopt.repo;

import com.mapleopt.calc.StarforceCalculator.Rate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Repository
public class MiscRepository {

    public record CalibrationSample(long id, String characterName, String job, int bossId, double siteRatio,
                                    Double siteHwansan, double ourX, double ourXRef, OffsetDateTime createdAt) {
    }

    public record HexaCoef(String job, double fdPerFragment, String source) {
    }

    public record RadianceWatch(long id, String email, String slot, int minStar, String potential, Long maxPrice,
                                OffsetDateTime createdAt) {
    }

    public record PopupImage(String contentType, byte[] data) {
    }

    private final JdbcTemplate jdbc;

    public MiscRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void addSample(String name, String job, int bossId, double siteRatio, Double siteHwansan, double ourX, double ourXRef) {
        addSample(name, job, bossId, siteRatio, siteHwansan, ourX, ourXRef, "manual");
    }

    public void addSample(String name, String job, int bossId, double siteRatio, Double siteHwansan, double ourX,
                          double ourXRef, String source) {
        jdbc.update("""
                INSERT INTO calibration_sample (character_name, job, boss_id, site_ratio, site_hwansan, our_x, our_x_ref, source)
                VALUES (?,?,?,?,?,?,?,?)""", name, job, bossId, siteRatio, siteHwansan, ourX, ourXRef, source);
    }

    public List<CalibrationSample> samples(Integer bossId) {
        String sql = "SELECT * FROM calibration_sample" + (bossId == null ? "" : " WHERE boss_id = ?") + " ORDER BY id DESC";
        Object[] args = bossId == null ? new Object[]{} : new Object[]{bossId};
        return jdbc.query(sql, (rs, i) -> new CalibrationSample(
                rs.getLong("id"), rs.getString("character_name"), rs.getString("job"), rs.getInt("boss_id"),
                rs.getDouble("site_ratio"), rs.getObject("site_hwansan") == null ? null : rs.getDouble("site_hwansan"),
                rs.getDouble("our_x"), rs.getDouble("our_x_ref"),
                rs.getObject("created_at", OffsetDateTime.class)), args);
    }

    public int deleteSample(long id) {
        return jdbc.update("DELETE FROM calibration_sample WHERE id = ?", id);
    }

    public Map<Integer, Rate> starforceRates() {
        Map<Integer, Rate> m = new java.util.TreeMap<>();
        jdbc.query("SELECT * FROM starforce_rate ORDER BY star", rs -> {
            m.put(rs.getInt("star"), new Rate(rs.getInt("star"), rs.getDouble("success"), rs.getDouble("destroy"),
                    rs.getLong("cost_lv200"), rs.getLong("cost_lv250"),
                    rs.getObject("recovery_meso_lv200") == null ? null : rs.getLong("recovery_meso_lv200"),
                    rs.getObject("spares") == null ? null : rs.getInt("spares")));
        });
        return m;
    }

    public void replaceStarforce(List<Rate> rates) {
        jdbc.update("DELETE FROM starforce_rate");
        for (Rate r : rates) {
            jdbc.update("""
                    INSERT INTO starforce_rate (star, success, destroy, cost_lv200, cost_lv250, recovery_meso_lv200, spares)
                    VALUES (?,?,?,?,?,?,?)""", r.star(), r.success(), r.destroy(), r.costLv200(), r.costLv250(),
                    r.recoveryMesoLv200(), r.spares());
        }
    }

    public List<HexaCoef> hexaCoefs() {
        return jdbc.query("SELECT job, fd_per_fragment, source FROM hexa_coef ORDER BY job",
                (rs, i) -> new HexaCoef(rs.getString(1), rs.getDouble(2), rs.getString(3)));
    }

    public Optional<HexaCoef> hexaCoef(String job) {
        return hexaCoefs().stream().filter(h -> h.job().equals(job)).findFirst();
    }

    public void upsertHexa(HexaCoef h) {
        jdbc.update("""
                INSERT INTO hexa_coef (job, fd_per_fragment, source) VALUES (?,?,?)
                ON CONFLICT (job) DO UPDATE SET fd_per_fragment = EXCLUDED.fd_per_fragment, source = EXCLUDED.source
                """, h.job(), h.fdPerFragment(), h.source());
    }

    public int deleteHexa(String job) {
        return jdbc.update("DELETE FROM hexa_coef WHERE job = ?", job);
    }

    public void addWatch(String email, String slot, int minStar, String potential, Long maxPrice) {
        jdbc.update("INSERT INTO radiance_watch (email, slot, min_star, potential, max_price) VALUES (?,?,?,?,?)",
                email, slot, minStar, potential, maxPrice);
    }

    public List<RadianceWatch> watches(String email) {
        return jdbc.query("SELECT * FROM radiance_watch WHERE email = ? ORDER BY id DESC",
                (rs, i) -> new RadianceWatch(rs.getLong("id"), rs.getString("email"), rs.getString("slot"),
                        rs.getInt("min_star"), rs.getString("potential"),
                        rs.getObject("max_price") == null ? null : rs.getLong("max_price"),
                        rs.getObject("created_at", OffsetDateTime.class)), email);
    }

    public void savePopup(String contentType, byte[] data) {
        jdbc.update("""
                INSERT INTO popup_image (id, content_type, data, updated_at) VALUES (1, ?, ?, now())
                ON CONFLICT (id) DO UPDATE SET content_type = EXCLUDED.content_type, data = EXCLUDED.data, updated_at = now()
                """, contentType, data);
    }

    /** 팝업 이미지 갱신 시각(캐시 무효화용). 없으면 0. */
    public long popupVersion() {
        List<Long> v = jdbc.query("SELECT extract(epoch FROM updated_at)::bigint FROM popup_image WHERE id = 1",
                (rs, i) -> rs.getLong(1));
        return v.isEmpty() ? 0 : v.get(0);
    }

    public Optional<PopupImage> popup() {
        List<PopupImage> l = jdbc.query("SELECT content_type, data FROM popup_image WHERE id = 1",
                (rs, i) -> new PopupImage(rs.getString(1), rs.getBytes(2)));
        return l.stream().findFirst();
    }
}
