package com.mapleopt.calc;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/**
 * 2026-03-19 이후 규칙: 실패 시 유지, 15~22성 파괴 시 흔적 복구(복구 메소 + 동일 장비 n개)로 같은 성에서 재시도.
 * 한 단계 기대 비용 = (1회 비용 + 파괴 확률 × 복구 비용) ÷ 성공 확률.
 * 복구 정보가 없는 23성 이상은 동일 장비 1개 + 12성부터 다시 올리는 비용으로 본다.
 */
public final class StarforceCalculator {

    public record Rate(int star, double success, double destroy, long costLv200, long costLv250,
                       Long recoveryMesoLv200, Integer spares) {
    }

    public record Event(double costMult, double destroyMult, int destroyMaxStar, double recoveryMult,
                        Set<Integer> guaranteed) {
        public static final Event NONE = new Event(1, 1, -1, 1, Set.of());
    }

    private static final double LV250_SCALE = 1.953;

    private StarforceCalculator() {
    }

    /** 확률표에 빠진 구간이 있으면 null. 확률 값은 0~1. sparePrice: 복구에 쓰는 동일 장비 가격. */
    public static Double expectedCost(Map<Integer, Rate> rates, int from, int to, int itemLevel, double sparePrice,
                                      Event ev) {
        Map<Integer, Double> memo = new HashMap<>();
        double total = 0;
        for (int k = from; k < to; k++) {
            Double s = step(rates, k, itemLevel, sparePrice, ev, memo);
            if (s == null) return null;
            total += s;
        }
        return total;
    }

    public static Double expectedCost(Map<Integer, Rate> rates, int from, int to, int itemLevel, double sparePrice) {
        return expectedCost(rates, from, to, itemLevel, sparePrice, Event.NONE);
    }

    private static Double step(Map<Integer, Rate> rates, int k, int level, double spare, Event ev,
                               Map<Integer, Double> memo) {
        if (memo.containsKey(k)) return memo.get(k);
        Rate r = rates.get(k);
        if (r == null || r.success() <= 0) return null;
        boolean sure = ev.guaranteed().contains(k);
        double p = sure ? 1 : r.success();
        double d = sure ? 0 : r.destroy() * (k <= ev.destroyMaxStar() ? ev.destroyMult() : 1);
        double scale = level >= 250 ? LV250_SCALE : 1;
        double c = (level >= 250 ? r.costLv250() : r.costLv200()) * ev.costMult();
        double restore = 0;
        if (d > 0) {
            if (r.recoveryMesoLv200() != null) {
                restore = r.recoveryMesoLv200() * scale * ev.recoveryMult()
                        + (r.spares() == null ? 1 : r.spares()) * spare;
            } else {
                double climb = 0;
                for (int j = 12; j < k; j++) {
                    Double s = step(rates, j, level, spare, ev, memo);
                    if (s == null) return null;
                    climb += s;
                }
                restore = spare + climb;
            }
        }
        double v = (c + d * restore) / p;
        memo.put(k, v);
        return v;
    }
}
