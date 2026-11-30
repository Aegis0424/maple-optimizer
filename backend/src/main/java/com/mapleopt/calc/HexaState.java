package com.mapleopt.calc;

import com.fasterxml.jackson.databind.JsonNode;
import com.mapleopt.repo.HexaRepository.Step;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 넥슨 API hexamatrix 코어 레벨을 직업별 단계표에 맞춰 현재 헥사 최종뎀 배수와 남은 강화 순서를 구한다.
 * 단계표 코어 이름은 연결 스킬을 '/'로 이은 형태라 API 코어 이름과 조각 단위로 맞춘다.
 */
public record HexaState(boolean supported, double mult, Map<String, Integer> levels, List<Step> remaining,
                        List<String> unmatched) {

    public static HexaState none() {
        return new HexaState(false, 1.0, Map.of(), List.of(), List.of());
    }

    public static HexaState of(List<Step> steps, JsonNode hexamatrix) {
        if (steps.isEmpty()) return none();
        Map<String, Integer> api = new LinkedHashMap<>();
        if (hexamatrix != null) {
            for (JsonNode c : hexamatrix.path("character_hexa_core_equipment")) {
                String name = c.path("hexa_core_name").asText("");
                if (!name.isBlank()) api.merge(norm(name), c.path("hexa_core_level").asInt(0), Math::max);
            }
        }
        Set<String> cores = new LinkedHashSet<>();
        for (Step s : steps) cores.add(s.core());
        Map<String, Integer> levels = new LinkedHashMap<>();
        Set<String> used = new LinkedHashSet<>();
        for (String core : cores) {
            Integer lv = null;
            for (Map.Entry<String, Integer> e : api.entrySet()) {
                if (matches(core, e.getKey())) {
                    lv = e.getValue();
                    used.add(e.getKey());
                    break;
                }
            }
            levels.put(core, lv == null ? 0 : lv);
        }
        List<String> unmatched = new ArrayList<>();
        for (String k : api.keySet()) if (!used.contains(k)) unmatched.add(k);

        double mult = 1.0;
        List<Step> remaining = new ArrayList<>();
        for (Step s : steps) {
            int lv = levels.get(s.core());
            double f = 1 + s.fdPct() / 100.0;
            if (lv >= s.to()) {
                mult *= f;
            } else if (lv <= s.from()) {
                remaining.add(s);
            } else {
                double done = (double) (lv - s.from()) / (s.to() - s.from());
                mult *= Math.pow(f, done);
                double left = 1 - done;
                remaining.add(new Step(s.order(), s.core(), lv, s.to(), (int) Math.ceil(s.erda() * left),
                        (int) Math.ceil(s.pieces() * left), (Math.pow(f, left) - 1) * 100, s.estimated()));
            }
        }
        return new HexaState(true, mult, levels, remaining, unmatched);
    }

    static boolean matches(String core, String apiNorm) {
        for (String seg : core.split("/")) {
            if (norm(seg).equals(apiNorm)) return true;
        }
        String c = norm(core);
        return apiNorm.length() >= 3 && c.contains(apiNorm);
    }

    static String norm(String s) {
        return s.replaceAll("\\s+", "");
    }

    /** 다음 n단계 요약(화면용). */
    public List<Map<String, Object>> next(int n, double piecePrice) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (int i = 0; i < Math.min(n, remaining.size()); i++) {
            Step s = remaining.get(i);
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("core", s.core().split("/")[0]);
            m.put("from", s.from());
            m.put("to", s.to());
            m.put("pieces", s.pieces());
            m.put("erda", s.erda());
            m.put("fdPct", Math.round(s.fdPct() * 1000) / 1000.0);
            m.put("cost", Math.round(s.pieces() * piecePrice));
            out.add(m);
        }
        return out;
    }
}
