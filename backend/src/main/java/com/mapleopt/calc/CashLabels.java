package com.mapleopt.calc;

import java.util.List;
import java.util.Set;

/** 마스터라벨 부위 옵션 + 세트 효과 + 마스터라벨 플러스(전투). 수치는 메이플스토리 공식 가이드 기준. */
public final class CashLabels {

    public static final String PSEUDO_SLOT = "캐시:마스터라벨";
    public static final List<String> TARGET_SLOTS = List.of("무기", "모자", "망토", "장갑", "상의");

    private static final int[][] PLUS = {
            {0, 0}, {10, 15}, {20, 40}, {30, 65}, {40, 90}, {60, 140}
    };

    private CashLabels() {
    }

    public static Contribution contribution(Set<String> labelSlots, boolean plusActive) {
        Contribution c = new Contribution();
        for (String slot : labelSlots) {
            switch (slot) {
                case "무기" -> {
                    c.atk += 30;
                    c.matk += 30;
                }
                case "모자", "망토", "장갑" -> c.addAllStatFlat(30);
                default -> {
                }
            }
        }
        int n = Math.min(labelSlots.size(), 5);
        if (n >= 3) {
            c.addAllStatFlat(5);
            c.atk += 3;
            c.matk += 3;
        }
        if (n >= 5) {
            c.addAllStatFlat(5);
            c.atk += 4;
            c.matk += 4;
        }
        if (plusActive && n > 0) {
            c.atk += PLUS[n][0];
            c.matk += PLUS[n][0];
            c.addAllStatFlat(PLUS[n][1]);
        }
        return c;
    }

    public static EquippedItem pseudoItem(Set<String> labelSlots, boolean plusActive) {
        return EquippedItem.current(PSEUDO_SLOT, "마스터라벨 " + labelSlots.size() + "부위" + (plusActive ? " + 플러스" : ""),
                null, false, contribution(labelSlots, plusActive));
    }
}
