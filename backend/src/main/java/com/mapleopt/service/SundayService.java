package com.mapleopt.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.mapleopt.nexon.NexonApiClient;
import com.mapleopt.repo.SettingsRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.DayOfWeek;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 썬데이 메이플 팝업 판단. 넥슨 오픈API 이벤트 공지에서 "썬데이" 공지를 찾아,
 * 이벤트 시작 이틀 전(금요일 공지)부터 종료까지 자동으로 팝업을 띄운다.
 * 관리자가 켜 두면 요일과 관계없이 끌 때까지 띄운다(금요일 공개 대응).
 */
@Service
public class SundayService {

    private static final Logger log = LoggerFactory.getLogger(SundayService.class);
    private static final ZoneId KST = ZoneId.of("Asia/Seoul");
    private static final long REFRESH_MS = 60 * 60 * 1000L;

    public record Notice(String title, String url, OffsetDateTime start, OffsetDateTime end) {
    }

    private final NexonApiClient nexon;
    private final SettingsRepository settings;
    private volatile List<Notice> cache = List.of();
    private volatile long fetchedAt = 0;
    private volatile String lastError = null;

    public SundayService(NexonApiClient nexon, SettingsRepository settings) {
        this.nexon = nexon;
        this.settings = settings;
    }

    private static OffsetDateTime time(JsonNode n, String field) {
        String s = n.path(field).asText("");
        if (s.isBlank() || "null".equals(s)) return null;
        try {
            return OffsetDateTime.parse(s);
        } catch (Exception e) {
            return null;
        }
    }

    public synchronized List<Notice> notices(boolean force) {
        if (!force && System.currentTimeMillis() - fetchedAt < REFRESH_MS) return cache;
        try {
            JsonNode body = nexon.noticeEvent();
            JsonNode arr = body.has("event_notice") ? body.path("event_notice") : body.path("notice");
            List<Notice> out = new ArrayList<>();
            for (JsonNode n : arr) {
                String title = n.path("title").asText("");
                if (!title.contains("썬데이")) continue;
                out.add(new Notice(title, n.path("url").asText(null), time(n, "date_event_start"), time(n, "date_event_end")));
            }
            cache = out;
            lastError = null;
        } catch (Exception e) {
            lastError = e.getMessage();
            log.warn("이벤트 공지 조회 실패: {}", e.getMessage());
        }
        fetchedAt = System.currentTimeMillis();
        return cache;
    }

    /** 지금 보여줄 썬데이 공지: 진행 중이거나 시작 2일 전 이내인 것. */
    private Notice active(List<Notice> list, ZonedDateTime now) {
        Notice best = null;
        for (Notice n : list) {
            if (n.start() == null || n.end() == null) continue;
            ZonedDateTime from = n.start().atZoneSameInstant(KST).toLocalDate().minusDays(2).atStartOfDay(KST);
            if (now.isBefore(from) || now.isAfter(n.end().atZoneSameInstant(KST))) continue;
            if (best == null || n.start().isAfter(best.start())) best = n;
        }
        return best;
    }

    public Map<String, Object> state(boolean force) {
        ZonedDateTime now = ZonedDateTime.now(KST);
        boolean sunday = now.getDayOfWeek() == DayOfWeek.SUNDAY;
        boolean manual = settings.getBool("sunday_popup_enabled");
        boolean auto = Boolean.parseBoolean(settings.get("sunday_popup_auto", "true"));
        List<Notice> list = notices(force);
        Notice n = active(list, now);
        Map<String, Object> m = new LinkedHashMap<>();
        boolean showAuto = auto && n != null;
        boolean showManual = manual;
        m.put("show", showAuto || showManual);
        m.put("source", showAuto ? "auto" : showManual ? "manual" : null);
        m.put("autoEnabled", auto);
        m.put("manualEnabled", manual);
        m.put("isSundayKst", sunday);
        if (n != null) {
            Map<String, Object> nm = new LinkedHashMap<>();
            nm.put("title", n.title());
            nm.put("url", n.url());
            nm.put("start", n.start().toString());
            nm.put("end", n.end().toString());
            nm.put("upcoming", now.toOffsetDateTime().isBefore(n.start()));
            m.put("notice", nm);
        }
        m.put("link", n != null && n.url() != null ? n.url()
                : settings.get("sunday_popup_link", "https://maplestory.nexon.com/News/Event"));
        m.put("found", list.stream().map(x -> Map.of("title", x.title(),
                "start", String.valueOf(x.start()), "end", String.valueOf(x.end()))).toList());
        if (lastError != null) m.put("error", lastError);
        return m;
    }
}
