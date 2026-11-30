package com.mapleopt.service;

import com.mapleopt.calc.CharacterModel;
import com.mapleopt.calc.HwCurve;
import com.mapleopt.calc.RefSpec;
import com.mapleopt.repo.BossRepository.Boss;
import com.mapleopt.repo.SettingsRepository;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 보스 배율 곡선과 포스 보정.
 * 배율 = 파티원수 × G(사이트환산) / G(H100) = 파티원수 × (자체 데미지 × e^lnScale) / G(H100).
 * G는 헥환-데미지 변환표(HwCurve). 사이트환산 = G⁻¹(자체 데미지 × e^lnScale).
 * 어센틱: 요구치보다 10 높을 때마다 최종뎀 +5%(최대 +50에서 125%), 10 모자랄 때마다 −10%, 100 이상 모자라면 5%.
 * 아케인: 요구치 대비 비율 구간표(10%~150%).
 */
@Component
public class BossMath {

    private static final double[] ARC_RATIO = {0.1, 0.3, 0.5, 0.7, 1.0, 1.1, 1.3, 1.5};
    private static final double[] ARC_FACTOR = {0.1, 0.3, 0.6, 0.7, 0.8, 1.0, 1.1, 1.3, 1.5};

    private final SettingsRepository settings;
    private final HwCurve hw;

    public BossMath(SettingsRepository settings, HwCurve hw) {
        this.settings = settings;
        this.hw = hw;
    }

    public record Curve(double lnScale, double h100, HwCurve g) {
        public double siteX(double damage) {
            return damage <= 0 ? 0 : g.h(lnScale + Math.log(damage));
        }

        public double ratio(double damage, int party) {
            if (damage <= 0) return 0;
            return party * Math.exp(lnScale + Math.log(damage) - g.lnG(h100));
        }
    }

    /** type: AUT / ARC / NONE. toNext·toMax: 다음 구간·최대 보정까지 더 필요한 포스. */
    public record Force(String type, int mine, int required, double factor, Integer toNext, Double nextFactor,
                        Integer toMax, double maxFactor) {

        /** 스카우터 컷 기준값은 포스 최대(+50, 아케인 150%)를 전제로 하므로 계산에는 최대 대비 배수를 쓴다. */
        public double rel() {
            return maxFactor > 0 ? factor / maxFactor : 1.0;
        }

        public Double relNext() {
            return nextFactor == null || maxFactor <= 0 ? null : nextFactor / maxFactor;
        }

        public Map<String, Object> toMap() {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("type", type);
            m.put("mine", mine);
            m.put("required", required);
            m.put("factor", Math.round(factor * 1000) / 1000.0);
            m.put("toNext", toNext);
            m.put("nextFactor", nextFactor);
            m.put("toMax", toMax);
            m.put("maxFactor", maxFactor);
            m.put("relFactor", Math.round(rel() * 1000) / 1000.0);
            return m;
        }
    }

    public Curve curve(Boss b) {
        if (b.h100() == null || b.h100() <= 0) return null;
        double ln = b.lnScale() != null ? b.lnScale() : settings.getDouble("boss_ln_scale_default", globalLnScale());
        return new Curve(ln, b.h100(), hw);
    }

    public Force force(Boss b, CharacterModel.Window w) {
        if (b.reqAuthentic() > 0) return authentic((int) w.authenticForce(), b.reqAuthentic());
        if (b.reqArcane() > 0) return arcane((int) w.arcaneForce(), b.reqArcane());
        return new Force("NONE", 0, 0, 1.0, null, null, null, 1.0);
    }

    static Force authentic(int mine, int req) {
        int d = mine - req;
        double f = authFactor(d);
        Integer toNext = null;
        Double nextF = null;
        if (d < 50) {
            int target;
            if (d >= 0) {
                target = (d / 10 + 1) * 10;
            } else {
                int s = -d;
                target = s <= 10 ? 0 : -10 * ((s + 9) / 10 - 1);
                if (s >= 100) target = -90;
            }
            toNext = target - d;
            nextF = Math.round(authFactor(target) * 1000) / 1000.0;
        }
        return new Force("AUT", mine, req, f, toNext, nextF, d < 50 ? 50 - d : null, 1.25);
    }

    static double authFactor(int d) {
        if (d >= 0) return 1 + 0.05 * Math.min(5, d / 10);
        int s = -d;
        if (s >= 100) return 0.05;
        return Math.max(0.05, 1 - 0.1 * Math.ceil(s / 10.0));
    }

    static Force arcane(int mine, int req) {
        double r = (double) mine / req;
        int idx = 0;
        while (idx < ARC_RATIO.length && r >= ARC_RATIO[idx]) idx++;
        double f = ARC_FACTOR[idx];
        Integer toNext = null;
        Double nextF = null;
        if (idx < ARC_RATIO.length) {
            toNext = (int) Math.ceil(req * ARC_RATIO[idx]) - mine;
            nextF = ARC_FACTOR[idx + 1];
        }
        int toMax = (int) Math.ceil(req * 1.5) - mine;
        return new Force("ARC", mine, req, f, toNext, nextF, toMax > 0 ? toMax : null, 1.5);
    }

    /** 메이플스카우터 상태 이름. ratio는 솔플 배율(1.0 = 100%). */
    public Map<String, Object> status(Boss b, double ratio) {
        Map<String, Object> m = new LinkedHashMap<>();
        String s;
        Integer party = null;
        if (ratio >= b.safeLow()) s = "솔플 여유컷";
        else if (ratio >= b.minHigh()) s = "솔플 가능";
        else if (ratio >= b.minLow()) s = "솔플 최소컷";
        else {
            s = "불가능";
            for (int k = 2; k <= b.maxParty(); k++) {
                if (k * ratio >= b.minHigh()) {
                    s = "파티격 가능";
                    party = k;
                    break;
                }
            }
            if (party == null) {
                for (int k = 2; k <= b.maxParty(); k++) {
                    if (k * ratio >= b.minLow()) {
                        s = "파티 최소컷";
                        party = k;
                        break;
                    }
                }
            }
        }
        m.put("status", s);
        m.put("partyNeeded", party);
        return m;
    }

    /** 보정 전 기본값: 예전 기본 배율(자체 환산 15만 = 사이트 6만)과 같은 자리에서 시작한다. */
    public double globalLnScale() {
        String v = settings.get("ln_damage_scale", "");
        if (!v.isBlank()) return Double.parseDouble(v);
        RefSpec ref = settings.refSpec();
        return -Math.log((4 * 150000 + ref.sub()) * ref.k());
    }

    /** 상단 헥환: 기준 방어율·포스 미반영 데미지로 계산. */
    public double headline(double damageRef) {
        return damageRef <= 0 ? 0 : hw.h(globalLnScale() + Math.log(damageRef));
    }

    public HwCurve hw() {
        return hw;
    }
}
