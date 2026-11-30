package com.mapleopt.calc;

/** 환산 기준 스펙(방어율 300% 등). 사이트 헥환과의 차이는 HwCurve 변환표와 ln_damage_scale 보정값으로 맞춘다. */
public record RefSpec(double atk, double dmgBossPct, double cdPct, double iedPct, double pdrPct, double sub) {

    public double k() {
        double iedAdj = Math.max(0, 1 - pdrPct / 100.0 * (1 - iedPct / 100.0));
        return atk * (1 + dmgBossPct / 100.0) * (1.35 + cdPct / 100.0) * iedAdj;
    }
}
