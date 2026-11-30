package com.mapleopt.service;

import com.mapleopt.repo.ListingRepository;
import com.mapleopt.web.ApiException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.sql.Date;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 광휘의 보스 세트 매물 알림. 조건(직업·부위·스타포스·주스탯%·가격 상한)에 맞는 매물이
 * 주간 시세에 들어오면 알림 기록을 남기고, SMTP가 설정돼 있으면 메일도 보낸다.
 */
@Service
public class RadianceService {

    private static final Logger log = LoggerFactory.getLogger(RadianceService.class);
    public static final String SET_LIKE = "%광휘%";
    public static final List<String> JOBS = List.of("전사", "궁수", "법사", "도적", "해적");

    public record Watch(long id, String token, String email, String jobGroup, String slot, int minStar,
                        Double minPct, Long maxPrice, boolean active, OffsetDateTime createdAt) {
    }

    private final JdbcTemplate jdbc;
    private final ListingRepository listings;
    private final MailService mail;

    public RadianceService(JdbcTemplate jdbc, ListingRepository listings, MailService mail) {
        this.jdbc = jdbc;
        this.listings = listings;
        this.mail = mail;
    }

    private static Watch map(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new Watch(rs.getLong("id"), rs.getString("token"), rs.getString("email"), rs.getString("job_group"),
                rs.getString("slot"), rs.getInt("min_star"),
                rs.getObject("min_pct") == null ? null : rs.getDouble("min_pct"),
                rs.getObject("max_price") == null ? null : rs.getLong("max_price"),
                rs.getBoolean("active"), rs.getObject("created_at", OffsetDateTime.class));
    }

    private Watch byToken(String token) {
        List<Watch> l = jdbc.query("SELECT * FROM radiance_watch WHERE token = ?", (rs, i) -> map(rs), token);
        if (l.isEmpty()) throw new ApiException(HttpStatus.NOT_FOUND, "알림을 찾을 수 없습니다. 링크를 다시 확인해 주세요.");
        return l.get(0);
    }

    /** 직업별 주스탯 % (주스탯 % + 올스탯 %). 해적은 STR·DEX 중 큰 쪽. */
    private static double mainPct(String job, double str, double dex, double in, double luk, double all) {
        double m = switch (job == null ? "" : job) {
            case "전사" -> str;
            case "궁수" -> dex;
            case "법사" -> in;
            case "도적" -> luk;
            case "해적" -> Math.max(str, dex);
            default -> Math.max(Math.max(str, dex), Math.max(in, luk));
        };
        return m + all;
    }

    /** 이번 주 광휘 매물 중 조건에 맞는 것. */
    public List<Map<String, Object>> matches(Watch w) {
        LocalDate week = listings.latestWeek().orElse(null);
        if (week == null) return List.of();
        List<Object> args = new ArrayList<>(List.of(Date.valueOf(week), SET_LIKE, w.slot(), w.minStar()));
        StringBuilder sql = new StringBuilder("""
                SELECT id, item_name, slot, job_group, starforce, str_pct, dex_pct, int_pct, luk_pct, all_pct, price, world
                FROM listing WHERE collected_week = ? AND set_name LIKE ? AND slot = ? AND starforce >= ?""");
        if (w.maxPrice() != null) {
            sql.append(" AND price <= ?");
            args.add(w.maxPrice());
        }
        if (w.jobGroup() != null && !w.jobGroup().isBlank()) {
            sql.append(" AND (job_group = ? OR job_group IS NULL OR job_group IN ('공용', '전체', ''))");
            args.add(w.jobGroup());
        }
        sql.append(" ORDER BY price");
        List<Map<String, Object>> out = new ArrayList<>();
        jdbc.query(sql.toString(), rs -> {
            double pct = mainPct(w.jobGroup(), rs.getDouble("str_pct"), rs.getDouble("dex_pct"),
                    rs.getDouble("int_pct"), rs.getDouble("luk_pct"), rs.getDouble("all_pct"));
            if (w.minPct() != null && pct + 1e-9 < w.minPct()) return;
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("listingId", rs.getLong("id"));
            m.put("itemName", rs.getString("item_name"));
            m.put("slot", rs.getString("slot"));
            m.put("jobGroup", rs.getString("job_group"));
            m.put("starforce", rs.getInt("starforce"));
            m.put("mainPct", Math.round(pct * 10) / 10.0);
            m.put("price", rs.getLong("price"));
            m.put("world", rs.getString("world"));
            m.put("collectedWeek", week.toString());
            out.add(m);
        }, args.toArray());
        return out;
    }

    private void validate(String jobGroup, String slot, int minStar, Double minPct, Long maxPrice) {
        if (jobGroup != null && !jobGroup.isBlank() && !JOBS.contains(jobGroup)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "직업군을 다시 선택해 주세요.");
        }
        if (slot == null || slot.isBlank()) throw new ApiException(HttpStatus.BAD_REQUEST, "부위를 선택해 주세요.");
        if (minStar < 0 || minStar > 30) throw new ApiException(HttpStatus.BAD_REQUEST, "스타포스는 0~30 사이로 입력해 주세요.");
        if (minPct != null && (minPct < 0 || minPct > 100)) throw new ApiException(HttpStatus.BAD_REQUEST, "주스탯 %는 0~100 사이로 입력해 주세요.");
        if (maxPrice != null && maxPrice <= 0) throw new ApiException(HttpStatus.BAD_REQUEST, "가격 상한은 0보다 커야 합니다.");
    }

    public Map<String, Object> register(String email, String jobGroup, String slot, int minStar, Double minPct, Long maxPrice) {
        validate(jobGroup, slot, minStar, minPct, maxPrice);
        Integer count = jdbc.queryForObject("SELECT count(*) FROM radiance_watch WHERE email = ? AND active",
                Integer.class, email == null ? "" : email);
        if (email != null && !email.isBlank() && count != null && count >= 20) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "한 이메일에 알림은 20개까지 등록할 수 있습니다.");
        }
        String token = UUID.randomUUID().toString().replace("-", "");
        jdbc.update("""
                INSERT INTO radiance_watch (email, slot, min_star, potential, max_price, token, job_group, min_pct, active)
                VALUES (?, ?, ?, NULL, ?, ?, ?, ?, TRUE)""",
                email == null || email.isBlank() ? null : email.trim(), slot, minStar, maxPrice, token,
                jobGroup == null || jobGroup.isBlank() ? null : jobGroup, minPct);
        Watch w = byToken(token);
        recordHits(w, false);
        Map<String, Object> out = view(token);
        out.put("message", mail.enabled() && w.email() != null
                ? "알림을 등록했습니다. 조건에 맞는 매물이 새로 들어오면 메일로 알려드립니다."
                : "알림을 등록했습니다. 아래 관리 링크에서 새로 들어온 매물을 확인할 수 있습니다.");
        return out;
    }

    /** 새로 맞은 매물을 기록한다. 반환: 새 기록 목록. */
    private List<Map<String, Object>> recordHits(Watch w, boolean markEmailed) {
        List<Map<String, Object>> fresh = new ArrayList<>();
        for (Map<String, Object> m : matches(w)) {
            int n = jdbc.update("""
                    INSERT INTO radiance_hit (watch_id, listing_id, item_name, slot, starforce, main_pct, price, world, collected_week, emailed)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?) ON CONFLICT (watch_id, listing_id) DO NOTHING""",
                    w.id(), m.get("listingId"), m.get("itemName"), m.get("slot"), m.get("starforce"), m.get("mainPct"),
                    m.get("price"), m.get("world"), Date.valueOf(String.valueOf(m.get("collectedWeek"))), markEmailed);
            if (n > 0) fresh.add(m);
        }
        return fresh;
    }

    public Map<String, Object> view(String token) {
        Watch w = byToken(token);
        Map<String, Object> out = new LinkedHashMap<>();
        Map<String, Object> wm = new LinkedHashMap<>();
        wm.put("token", w.token());
        wm.put("email", maskEmail(w.email()));
        wm.put("jobGroup", w.jobGroup());
        wm.put("slot", w.slot());
        wm.put("minStar", w.minStar());
        wm.put("minPct", w.minPct());
        wm.put("maxPrice", w.maxPrice());
        wm.put("active", w.active());
        wm.put("createdAt", w.createdAt() == null ? null : w.createdAt().toString());
        out.put("watch", wm);
        out.put("matches", matches(w));
        out.put("hits", jdbc.query("""
                SELECT item_name, slot, starforce, main_pct, price, world, collected_week, found_at, emailed
                FROM radiance_hit WHERE watch_id = ? ORDER BY found_at DESC LIMIT 100""", (rs, i) -> {
            Map<String, Object> h = new LinkedHashMap<>();
            h.put("itemName", rs.getString("item_name"));
            h.put("slot", rs.getString("slot"));
            h.put("starforce", rs.getInt("starforce"));
            h.put("mainPct", rs.getObject("main_pct") == null ? null : rs.getDouble("main_pct"));
            h.put("price", rs.getLong("price"));
            h.put("world", rs.getString("world"));
            h.put("collectedWeek", String.valueOf(rs.getDate("collected_week")));
            h.put("foundAt", rs.getObject("found_at", OffsetDateTime.class).toString());
            h.put("emailed", rs.getBoolean("emailed"));
            return h;
        }, w.id()));
        out.put("mailEnabled", mail.enabled());
        out.put("manageUrl", mail.baseUrl() + "/radiance?w=" + w.token());
        return out;
    }

    public Map<String, Object> setActive(String token, boolean active) {
        Watch w = byToken(token);
        jdbc.update("UPDATE radiance_watch SET active = ? WHERE id = ?", active, w.id());
        return view(token);
    }

    public void delete(String token) {
        Watch w = byToken(token);
        jdbc.update("DELETE FROM radiance_watch WHERE id = ?", w.id());
    }

    private static String maskEmail(String e) {
        if (e == null || !e.contains("@")) return null;
        String[] p = e.split("@", 2);
        String id = p[0].length() <= 2 ? p[0].charAt(0) + "*" : p[0].substring(0, 2) + "*".repeat(Math.min(6, p[0].length() - 2));
        return id + "@" + p[1];
    }

    /** 이번 주 광휘 매물 목록(공개). */
    public Map<String, Object> market() {
        LocalDate week = listings.latestWeek().orElse(null);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("latestWeek", week == null ? null : week.toString());
        out.put("mailEnabled", mail.enabled());
        if (week == null) {
            out.put("listings", List.of());
            return out;
        }
        out.put("listings", jdbc.query("""
                SELECT id, item_name, slot, job_group, starforce, str_pct, dex_pct, int_pct, luk_pct, all_pct, price, world
                FROM listing WHERE collected_week = ? AND set_name LIKE ? ORDER BY slot, price LIMIT 300""", (rs, i) -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", rs.getLong("id"));
            m.put("itemName", rs.getString("item_name"));
            m.put("slot", rs.getString("slot"));
            m.put("jobGroup", rs.getString("job_group"));
            m.put("starforce", rs.getInt("starforce"));
            m.put("mainPct", Math.round(mainPct(rs.getString("job_group"), rs.getDouble("str_pct"), rs.getDouble("dex_pct"),
                    rs.getDouble("int_pct"), rs.getDouble("luk_pct"), rs.getDouble("all_pct")) * 10) / 10.0);
            m.put("price", rs.getLong("price"));
            m.put("world", rs.getString("world"));
            return m;
        }, Date.valueOf(week), SET_LIKE));
        return out;
    }

    /** 모든 활성 알림을 이번 주 매물과 맞춰 보고, 새 매물이 있으면 메일을 보낸다. */
    @Scheduled(cron = "0 10 * * * *", zone = "Asia/Seoul")
    public synchronized Map<String, Object> runAll() {
        List<Watch> all = jdbc.query("SELECT * FROM radiance_watch WHERE active", (rs, i) -> map(rs));
        int newHits = 0, mailed = 0;
        for (Watch w : all) {
            try {
                List<Map<String, Object>> fresh = recordHits(w, false);
                newHits += fresh.size();
                if (!fresh.isEmpty() && mail.enabled() && w.email() != null) {
                    if (mail.send(w.email(), "[스펙로드] 광휘 매물 알림 · " + w.slot() + " " + fresh.size() + "건",
                            mailBody(w, fresh))) {
                        mailed++;
                        jdbc.update("UPDATE radiance_hit SET emailed = TRUE WHERE watch_id = ? AND NOT emailed", w.id());
                    }
                }
            } catch (Exception e) {
                log.warn("광휘 알림 처리 실패 (watch {}): {}", w.id(), e.getMessage());
            }
        }
        return Map.of("watches", all.size(), "newHits", newHits, "mailed", mailed, "mailEnabled", mail.enabled());
    }

    private String mailBody(Watch w, List<Map<String, Object>> fresh) {
        StringBuilder sb = new StringBuilder();
        sb.append("등록하신 조건에 맞는 광휘 매물이 이번 주 시세에 들어왔습니다.\n\n");
        sb.append("조건: ").append(w.jobGroup() == null ? "전 직업" : w.jobGroup()).append(" · ").append(w.slot())
                .append(" · ").append(w.minStar()).append("성 이상");
        if (w.minPct() != null) sb.append(" · 주스탯 ").append(w.minPct()).append("% 이상");
        if (w.maxPrice() != null) sb.append(" · ").append(eok(w.maxPrice())).append(" 이하");
        sb.append("\n\n");
        for (Map<String, Object> m : fresh) {
            sb.append("- ").append(m.get("itemName")).append(" ★").append(m.get("starforce"))
                    .append(" · 주스탯 ").append(m.get("mainPct")).append("% · ")
                    .append(eok(((Number) m.get("price")).longValue())).append(" · ").append(m.get("world")).append("\n");
        }
        sb.append("\n알림 관리(끄기·삭제): ").append(mail.baseUrl()).append("/radiance?w=").append(w.token()).append("\n");
        sb.append("\n시세는 운영자가 주간으로 수집한 경매장 최저가 기준이며, 실시간 매물과 다를 수 있습니다.\n");
        return sb.toString();
    }

    private static String eok(long meso) {
        double e = meso / 1e8;
        return (e >= 10 ? String.valueOf(Math.round(e)) : String.valueOf(Math.round(e * 10) / 10.0)) + "억";
    }

    /** 관리자용 목록. */
    public List<Map<String, Object>> adminList() {
        return jdbc.query("""
                SELECT w.id, w.email, w.job_group, w.slot, w.min_star, w.min_pct, w.max_price, w.active, w.created_at,
                       (SELECT count(*) FROM radiance_hit h WHERE h.watch_id = w.id) AS hits
                FROM radiance_watch w ORDER BY w.id DESC LIMIT 500""", (rs, i) -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", rs.getLong("id"));
            m.put("email", maskEmail(rs.getString("email")));
            m.put("jobGroup", rs.getString("job_group"));
            m.put("slot", rs.getString("slot"));
            m.put("minStar", rs.getInt("min_star"));
            m.put("minPct", rs.getObject("min_pct") == null ? null : rs.getDouble("min_pct"));
            m.put("maxPrice", rs.getObject("max_price") == null ? null : rs.getLong("max_price"));
            m.put("active", rs.getBoolean("active"));
            m.put("createdAt", rs.getObject("created_at", OffsetDateTime.class).toString());
            m.put("hits", rs.getLong("hits"));
            return m;
        });
    }
}
