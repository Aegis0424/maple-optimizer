package com.mapleopt.service;

import com.mapleopt.calc.CharacterModel;
import com.mapleopt.calc.RefSpec;
import com.mapleopt.repo.BossRepository;
import com.mapleopt.repo.MiscRepository;
import com.mapleopt.repo.MiscRepository.CalibrationSample;
import com.mapleopt.repo.SettingsRepository;
import com.mapleopt.web.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 환산주스탯 사이트 배율로 보스별 배율 100% 환산(H100)과 환산 스케일을 맞춘다. */
@Service
public class CalibrationService {

    private final CharacterService characters;
    private final BossRepository bosses;
    private final MiscRepository misc;
    private final SettingsRepository settings;
    private final BossMath bossMath;

    public CalibrationService(CharacterService characters, BossRepository bosses, MiscRepository misc,
                              SettingsRepository settings, BossMath bossMath) {
        this.characters = characters;
        this.bosses = bosses;
        this.misc = misc;
        this.settings = settings;
        this.bossMath = bossMath;
    }

    /** sitePercent: 사이트에 표시된 배율(%) 예: 115.3 */
    public Map<String, Object> addSample(String name, int bossId, double sitePercent, Double siteHwansan) {
        if (sitePercent <= 0) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "배율은 0보다 커야 합니다.");
        }
        BossRepository.Boss boss = bosses.find(bossId)
                .orElseThrow(() -> new ApiException(HttpStatus.BAD_REQUEST, "보스를 찾을 수 없습니다."));
        CharacterService.Core core = characters.load(name, null, true, false);
        CharacterModel m = core.model();
        RefSpec ref = settings.refSpec();
        double ourX = m.damage(m.baseItems(), 0, boss.pdr(), bossMath.force(boss, m.window()).rel());
        double ourXRef = m.damage(m.baseItems(), 0, (int) ref.pdrPct(), 1.0);
        misc.addSample(core.name(), core.job().name(), bossId, sitePercent, siteHwansan, ourX, ourXRef);
        return Map.of("characterName", core.name(), "job", core.job().name(),
                "ourHwansan", Math.round(bossMath.headline(ourXRef)));
    }

    /** 수동 표본(사이트 헥환·배율)으로 공통 보정값과 보스별 H100을 맞춘다. ourX·ourXRef에는 자체 데미지가 저장돼 있다. */
    public Map<String, Object> apply() {
        var hw = bossMath.hw();
        List<CalibrationSample> all = misc.samples(null);
        List<Double> lns = new ArrayList<>();
        for (CalibrationSample s : all) {
            if (s.siteHwansan() != null && s.ourXRef() > 0) lns.add(hw.lnG(s.siteHwansan()) - Math.log(s.ourXRef()));
        }
        double ln = bossMath.globalLnScale();
        if (!lns.isEmpty()) {
            ln = median(lns);
            settings.put("ln_damage_scale", String.valueOf(ln));
        }
        List<Map<String, Object>> rows = new ArrayList<>();
        for (BossRepository.Boss b : bosses.all()) {
            List<Double> h = new ArrayList<>();
            for (CalibrationSample s : all) {
                if (s.bossId() == b.id() && s.siteRatio() > 0 && s.ourX() > 0) {
                    h.add(hw.h(ln + Math.log(s.ourX()) - Math.log(s.siteRatio() / 100.0)));
                }
            }
            Map<String, Object> r = new LinkedHashMap<>();
            r.put("bossId", b.id());
            r.put("boss", b.label());
            r.put("samples", h.size());
            if (!h.isEmpty()) {
                double med = median(h);
                double relSd = relativeSpread(h, med);
                double ci = h.size() > 1 ? 1.96 * 1.2533 * relSd / Math.sqrt(h.size()) : Double.NaN;
                bosses.updateH100(b.id(), med);
                r.put("h100", Math.round(med));
                r.put("relativeSpreadPct", Math.round(relSd * 1000) / 10.0);
                r.put("ci95Pct", Double.isNaN(ci) ? null : Math.round(ci * 1000) / 10.0);
                r.put("enough", !Double.isNaN(ci) && ci <= 0.03);
            }
            rows.add(r);
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("lnScale", Math.round(ln * 10000) / 10000.0);
        out.put("scaleSamples", lns.size());
        out.put("bosses", rows);
        return out;
    }

    private static double median(List<Double> v) {
        List<Double> s = new ArrayList<>(v);
        s.sort(Double::compare);
        int n = s.size();
        return n % 2 == 1 ? s.get(n / 2) : (s.get(n / 2 - 1) + s.get(n / 2)) / 2.0;
    }

    /** MAD 기반 상대 표준편차 추정. */
    private static double relativeSpread(List<Double> v, double med) {
        if (v.size() < 2 || med == 0) return 0;
        List<Double> dev = new ArrayList<>();
        for (double x : v) dev.add(Math.abs(x - med));
        return 1.4826 * median(dev) / med;
    }
}
