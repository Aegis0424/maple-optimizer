package com.mapleopt.calc;

import com.fasterxml.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 하이퍼스탯·어빌리티·유니온 공격대 프리셋의 효과 문장을 능력치로 바꾼다.
 * 하이퍼스탯·유니온의 STR/DEX/INT/LUK 수치는 %가 적용되지 않으므로 nonPct로, 나머지는 Contribution으로 모은다.
 */
public final class PresetEffects {

    public record Effect(Contribution c, double[] nonPct) {
        static Effect empty() {
            return new Effect(new Contribution(), new double[4]);
        }
    }

    private static final Pattern LINE = Pattern.compile("^(.+?)\\s*:?\\s*\\+?([\\d.]+)\\s*(%)?\\s*(증가)?$");
    private static final Pattern NUMBER = Pattern.compile("([\\d.]+)");

    private PresetEffects() {
    }

    public static Effect hyper(JsonNode hyper, int preset) {
        Effect e = Effect.empty();
        for (JsonNode h : hyper.path("hyper_stat_preset_" + preset)) {
            String type = h.path("stat_type").asText("");
            Matcher m = NUMBER.matcher(h.path("stat_increase").asText(""));
            if (!m.find()) continue;
            double v = Double.parseDouble(m.group(1));
            switch (type) {
                case "STR" -> e.nonPct()[JobInfo.STR] += v;
                case "DEX" -> e.nonPct()[JobInfo.DEX] += v;
                case "INT" -> e.nonPct()[JobInfo.INT] += v;
                case "LUK" -> e.nonPct()[JobInfo.LUK] += v;
                case "크리티컬 데미지" -> e.c().cd += v;
                case "방어율 무시" -> e.c().ied.add(v);
                case "데미지" -> e.c().dmg += v;
                case "보스 몬스터 공격 시 데미지 증가" -> e.c().boss += v;
                case "공격력/마력" -> {
                    e.c().atk += v;
                    e.c().matk += v;
                }
                default -> apply(e, h.path("stat_increase").asText(""), true);
            }
        }
        return e;
    }

    public static boolean hasHyper(JsonNode hyper, int preset) {
        return hyper.path("hyper_stat_preset_" + preset).isArray() && !hyper.path("hyper_stat_preset_" + preset).isEmpty();
    }

    public static Effect ability(JsonNode ability, int preset) {
        Effect e = Effect.empty();
        for (JsonNode a : ability.path("ability_preset_" + preset).path("ability_info")) {
            apply(e, a.path("ability_value").asText(""), false);
        }
        return e;
    }

    public static boolean hasAbility(JsonNode ability, int preset) {
        return !ability.path("ability_preset_" + preset).path("ability_info").isEmpty();
    }

    public static Effect union(JsonNode raider, int preset) {
        Effect e = Effect.empty();
        JsonNode p = raider.path("union_raider_preset_" + preset);
        for (String key : List.of("union_raider_stat", "union_occupied_stat")) {
            for (JsonNode s : p.path(key)) apply(e, s.asText(""), true);
        }
        return e;
    }

    public static boolean hasUnion(JsonNode raider, int preset) {
        return !raider.path("union_raider_preset_" + preset).path("union_raider_stat").isEmpty();
    }

    /** statsNonPct: STR/DEX/INT/LUK 수치를 %미적용으로 처리할지. */
    static void apply(Effect e, String text, boolean statsNonPct) {
        String line = text.trim();
        if (line.isEmpty() || line.contains("만큼") || line.contains("당 ")) return;
        Matcher m = LINE.matcher(line);
        if (!m.matches()) return;
        double v = Double.parseDouble(m.group(2));
        boolean pct = m.group(3) != null;
        List<String> names = new ArrayList<>();
        for (String part : m.group(1).split(",|과 |와 ")) {
            String n = part.trim();
            if (!n.isEmpty()) names.add(n);
        }
        for (String n : names) {
            Contribution c = e.c();
            switch (n) {
                case "STR", "DEX", "INT", "LUK", "힘", "덱스", "인트", "럭" -> {
                    int idx = switch (n) {
                        case "STR", "힘" -> JobInfo.STR;
                        case "DEX", "덱스" -> JobInfo.DEX;
                        case "INT", "인트" -> JobInfo.INT;
                        default -> JobInfo.LUK;
                    };
                    if (pct) c.pct[idx] += v;
                    else if (statsNonPct) e.nonPct()[idx] += v;
                    else c.flat[idx] += v;
                }
                case "모든 능력치", "올스탯" -> {
                    if (pct) c.allPct += v;
                    else if (statsNonPct) for (int i = 0; i < 4; i++) e.nonPct()[i] += v;
                    else c.addAllStatFlat(v);
                }
                case "공격력" -> {
                    if (pct) c.atkPct += v; else c.atk += v;
                }
                case "마력" -> {
                    if (pct) c.matkPct += v; else c.matk += v;
                }
                case "보스 몬스터 공격 시 데미지" -> c.boss += v;
                case "데미지" -> c.dmg += v;
                case "크리티컬 데미지" -> c.cd += v;
                case "방어율 무시", "몬스터 방어율 무시" -> c.ied.add(v);
                default -> {
                }
            }
        }
    }

    /** a − b. 방무는 곱연산이라 b를 되돌리는 값을 넣는다. */
    public static Effect minus(Effect a, Effect b) {
        Contribution c = new Contribution();
        c.addAll(a.c());
        Contribution nb = new Contribution();
        for (int i = 0; i < 4; i++) {
            nb.flat[i] = -b.c().flat[i];
            nb.pct[i] = -b.c().pct[i];
        }
        nb.allPct = -b.c().allPct;
        nb.atk = -b.c().atk;
        nb.matk = -b.c().matk;
        nb.atkPct = -b.c().atkPct;
        nb.matkPct = -b.c().matkPct;
        nb.boss = -b.c().boss;
        nb.dmg = -b.c().dmg;
        nb.cd = -b.c().cd;
        for (double v : b.c().ied) {
            if (v < 100) nb.ied.add(100 * (1 - 1 / (1 - v / 100.0)));
        }
        c.addAll(nb);
        double[] np = new double[4];
        for (int i = 0; i < 4; i++) np[i] = a.nonPct()[i] - b.nonPct()[i];
        return new Effect(c, np);
    }

    public static Effect plus(Effect a, Effect b) {
        Contribution c = new Contribution();
        c.addAll(a.c());
        c.addAll(b.c());
        double[] np = new double[4];
        for (int i = 0; i < 4; i++) np[i] = a.nonPct()[i] + b.nonPct()[i];
        return new Effect(c, np);
    }
}
