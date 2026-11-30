package com.mapleopt.nexon;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.mapleopt.config.AppProperties;
import com.mapleopt.web.ApiException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.UriComponentsBuilder;

import java.net.URI;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;

@Component
public class NexonApiClient {

    private static final Logger log = LoggerFactory.getLogger(NexonApiClient.class);

    public static final List<String> CHARACTER_ENDPOINTS = List.of(
            "character/basic", "character/popularity", "character/stat", "character/hyper-stat",
            "character/propensity", "character/ability", "character/item-equipment",
            "character/cashitem-equipment", "character/symbol-equipment", "character/set-effect",
            "character/beauty-equipment", "character/android-equipment", "character/pet-equipment",
            "character/skill", "character/link-skill", "character/vmatrix", "character/hexamatrix",
            "character/hexamatrix-stat", "character/dojang", "character/other-stat",
            "character/ring-exchange-skill-equipment");

    public static final List<String> UNION_ENDPOINTS = List.of(
            "user/union", "user/union-raider", "user/union-artifact", "user/union-champion");

    private final RestClient restClient;
    private final JdbcTemplate jdbc;
    private final ObjectMapper mapper;
    private final AppProperties props;

    public NexonApiClient(AppProperties props, JdbcTemplate jdbc, ObjectMapper mapper) {
        this.props = props;
        this.jdbc = jdbc;
        this.mapper = mapper;
        this.restClient = RestClient.builder().baseUrl(props.nexonBaseUrl()).build();
    }

    public String findOcid(String characterName) {
        JsonNode node = get("/maplestory/v1/id", Map.of("character_name", characterName), true);
        String ocid = node.path("ocid").asText(null);
        if (ocid == null || ocid.isBlank()) {
            throw new ApiException(HttpStatus.NOT_FOUND, "캐릭터를 찾을 수 없습니다: " + characterName);
        }
        return ocid;
    }

    public JsonNode character(String endpoint, String ocid, boolean useCache) {
        return character(endpoint, ocid, useCache, null);
    }

    /** date: 조회 기준일 YYYY-MM-DD (KST). null이면 최신. */
    public JsonNode character(String endpoint, String ocid, boolean useCache, String date) {
        if (!CHARACTER_ENDPOINTS.contains(endpoint)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "지원하지 않는 엔드포인트: " + endpoint);
        }
        Map<String, String> params = new java.util.LinkedHashMap<>();
        params.put("ocid", ocid);
        if (date != null && !date.isBlank()) params.put("date", date);
        return get("/maplestory/v1/" + endpoint, params, useCache || (date != null && !date.isBlank()));
    }

    public JsonNode union(String endpoint, String ocid, boolean useCache) {
        return union(endpoint, ocid, useCache, null);
    }

    public JsonNode union(String endpoint, String ocid, boolean useCache, String date) {
        if (!UNION_ENDPOINTS.contains(endpoint)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "지원하지 않는 엔드포인트: " + endpoint);
        }
        Map<String, String> params = new java.util.LinkedHashMap<>();
        params.put("ocid", ocid);
        if (date != null && !date.isBlank()) params.put("date", date);
        return get("/maplestory/v1/" + endpoint, params, useCache || (date != null && !date.isBlank()));
    }

    public JsonNode characterList(String userApiKey) {
        return callWithKey("/maplestory/v1/character/list", Map.of(), userApiKey);
    }

    /** 메이플스토리 이벤트 공지 목록(캐시 없이). */
    public JsonNode noticeEvent() {
        return callWithKey("/maplestory/v1/notice-event", Map.of(), props.nexonApiKey());
    }

    private JsonNode get(String path, Map<String, String> params, boolean useCache) {
        String cacheKey = buildUri(path, params);
        if (useCache) {
            JsonNode cached = readCache(cacheKey);
            if (cached != null) {
                return cached;
            }
        }
        JsonNode body = callWithKey(path, params, props.nexonApiKey());
        writeCache(cacheKey, body);
        return body;
    }

    /** 연속 호출 간격(ms). 넥슨 API 초당 한도에 걸리지 않도록 호출 사이를 띄운다. */
    private static final long MIN_INTERVAL_MS = 260;
    private static final long RETRY_WAIT_MS = 3000;
    private final Object paceLock = new Object();
    private long lastCall = 0;

    /** 호출 간격을 지키고, 호출 한도(429)에 걸리면 3초 쉬고 한 번 더 시도한다. */
    private JsonNode callWithKey(String path, Map<String, String> params, String apiKey) {
        for (int attempt = 0; ; attempt++) {
            pace();
            try {
                return callOnce(path, params, apiKey);
            } catch (ApiException e) {
                if (e.getStatus().value() != 429 || attempt >= 1) throw e;
                try {
                    Thread.sleep(RETRY_WAIT_MS);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    throw e;
                }
            }
        }
    }

    private void pace() {
        synchronized (paceLock) {
            long wait = lastCall + MIN_INTERVAL_MS - System.currentTimeMillis();
            if (wait > 0) {
                try {
                    Thread.sleep(wait);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                }
            }
            lastCall = System.currentTimeMillis();
        }
    }

    private JsonNode callOnce(String path, Map<String, String> params, String apiKey) {
        if (apiKey == null || apiKey.isBlank()) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "NEXON_API_KEY가 설정되지 않았습니다.");
        }
        try {
            String body = restClient.get()
                    .uri(URI.create(props.nexonBaseUrl() + buildUri(path, params)))
                    .header("x-nxopen-api-key", apiKey)
                    .retrieve()
                    .body(String.class);
            return mapper.readTree(body == null ? "{}" : body);
        } catch (HttpStatusCodeException e) {
            String raw = e.getResponseBodyAsString();
            log.warn("nexon api {} -> {} {}", path, e.getStatusCode(), raw);
            String code = "";
            try {
                code = mapper.readTree(raw).path("error").path("name").asText("");
            } catch (Exception ignored) {
            }
            throw switch (code) {
                case "OPENAPI00003", "OPENAPI00004" ->
                        new ApiException(HttpStatus.NOT_FOUND, "캐릭터를 찾을 수 없습니다. 닉네임을 확인해 주세요.");
                case "OPENAPI00005" ->
                        new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "넥슨 API 키가 유효하지 않습니다. .env의 NEXON_API_KEY를 확인해 주세요.");
                case "OPENAPI00007" ->
                        new ApiException(HttpStatus.TOO_MANY_REQUESTS, "넥슨 API 호출 한도를 넘었습니다. 잠시 후 다시 시도해 주세요.");
                case "OPENAPI00009" ->
                        new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "넥슨 API 데이터가 아직 준비 중입니다. 잠시 후 다시 시도해 주세요.");
                case "OPENAPI00010", "OPENAPI00011" ->
                        new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "게임 또는 넥슨 API 점검 중입니다.");
                default -> e.getStatusCode().value() == 429
                        ? new ApiException(HttpStatus.TOO_MANY_REQUESTS, "넥슨 API 호출 한도를 넘었습니다. 잠시 후 다시 시도해 주세요.")
                        : new ApiException(HttpStatus.BAD_GATEWAY, "넥슨 API 오류: " + e.getStatusCode().value() + " " + code);
            };
        } catch (ApiException e) {
            throw e;
        } catch (Exception e) {
            log.error("nexon api call failed", e);
            throw new ApiException(HttpStatus.BAD_GATEWAY, "넥슨 API 호출에 실패했습니다.");
        }
    }

    private String buildUri(String path, Map<String, String> params) {
        UriComponentsBuilder b = UriComponentsBuilder.fromPath(path);
        params.forEach(b::queryParam);
        return b.encode().build().toUriString();
    }

    private JsonNode readCache(String key) {
        // 날짜를 지정한 과거 데이터는 바뀌지 않으므로 만료 없이 재사용한다(보정 재실행 시 API를 다시 부르지 않음).
        Instant limit = key.contains("date=") ? Instant.EPOCH : Instant.now().minus(props.cacheMinutes(), ChronoUnit.MINUTES);
        List<String> rows = jdbc.queryForList(
                "SELECT body::text FROM api_cache WHERE cache_key = ? AND fetched_at > ?",
                String.class, key, Timestamp.from(limit));
        if (rows.isEmpty()) {
            return null;
        }
        try {
            return mapper.readTree(rows.get(0));
        } catch (Exception e) {
            return null;
        }
    }

    private void writeCache(String key, JsonNode body) {
        jdbc.update("""
                INSERT INTO api_cache (cache_key, body, fetched_at) VALUES (?, ?::jsonb, now())
                ON CONFLICT (cache_key) DO UPDATE SET body = EXCLUDED.body, fetched_at = now()
                """, key, body.toString());
    }

    @Scheduled(cron = "0 30 4 * * *", zone = "Asia/Seoul")
    public void purgeOldCache() {
        int n = jdbc.update("DELETE FROM api_cache WHERE fetched_at < now() - make_interval(days => ?)",
                props.cacheRetentionDays());
        log.info("api_cache purge: {} rows", n);
    }
}
