package com.mapleopt.calc;

import com.fasterxml.jackson.databind.JsonNode;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 넥슨 API 장비 JSON(item_total_option, 잠재 문자열)을 Contribution으로 바꾼다. */
public final class OptionParser {

    /** 넥슨 API는 "STR +13%"처럼 콜론 없이 준다. 예전 형식("STR : +13%")도 같이 받는다. */
    private static final Pattern LINE = Pattern.compile("^(.+?)\\s*:?\\s*\\+(\\d+(?:\\.\\d+)?)(%)?\\s*$");
    private static final Pattern PER_LEVEL = Pattern.compile("^캐릭터 기준 (\\d+)레벨 당 (STR|DEX|INT|LUK)\\s*:?\\s*\\+(\\d+)\\s*$");

    private OptionParser() {
    }

    public static Contribution fromApiItem(JsonNode item, int characterLevel) {
        Contribution c = new Contribution();
        JsonNode t = item.path("item_total_option");
        c.flat[JobInfo.STR] += num(t, "str");
        c.flat[JobInfo.DEX] += num(t, "dex");
        c.flat[JobInfo.INT] += num(t, "int");
        c.flat[JobInfo.LUK] += num(t, "luk");
        c.atk += num(t, "attack_power");
        c.matk += num(t, "magic_power");
        c.boss += num(t, "boss_damage");
        c.dmg += num(t, "damage");
        c.allPct += num(t, "all_stat");
        double ied = num(t, "ignore_monster_armor");
        if (ied > 0) c.ied.add(ied);

        for (String f : new String[]{"potential_option_1", "potential_option_2", "potential_option_3",
                "additional_potential_option_1", "additional_potential_option_2", "additional_potential_option_3"}) {
            String line = item.path(f).asText(null);
            if (line != null && !line.isBlank() && !"null".equals(line)) {
                applyLine(c, line.trim(), characterLevel);
            }
        }
        return c;
    }

    public static void applyLine(Contribution c, String line, int level) {
        Matcher pl = PER_LEVEL.matcher(line);
        if (pl.matches()) {
            int per = Integer.parseInt(pl.group(1));
            int idx = statIndex(pl.group(2));
            c.flat[idx] += Math.floor((double) level / per) * Integer.parseInt(pl.group(3));
            return;
        }
        Matcher m = LINE.matcher(line);
        if (!m.matches()) return;
        String name = m.group(1).trim();
        double v = Double.parseDouble(m.group(2));
        boolean pct = m.group(3) != null;
        switch (name) {
            case "STR", "DEX", "INT", "LUK" -> {
                int idx = statIndex(name);
                if (pct) c.pct[idx] += v; else c.flat[idx] += v;
            }
            case "올스탯" -> {
                if (pct) c.allPct += v; else c.addAllStatFlat(v);
            }
            case "공격력" -> {
                if (pct) c.atkPct += v; else c.atk += v;
            }
            case "마력" -> {
                if (pct) c.matkPct += v; else c.matk += v;
            }
            case "보스 몬스터 데미지", "보스 몬스터 공격 시 데미지" -> c.boss += v;
            case "몬스터 방어율 무시" -> c.ied.add(v);
            case "데미지" -> c.dmg += v;
            case "크리티컬 데미지" -> c.cd += v;
            default -> {
            }
        }
    }

    private static int statIndex(String s) {
        return switch (s) {
            case "STR" -> JobInfo.STR;
            case "DEX" -> JobInfo.DEX;
            case "INT" -> JobInfo.INT;
            default -> JobInfo.LUK;
        };
    }

    public static double num(JsonNode node, String field) {
        JsonNode v = node.path(field);
        if (v.isMissingNode() || v.isNull()) return 0;
        if (v.isNumber()) return v.asDouble();
        String s = v.asText("").replace(",", "").replace("%", "").trim();
        if (s.isEmpty()) return 0;
        try {
            return Double.parseDouble(s);
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
