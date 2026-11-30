package com.mapleopt.calc;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 스탯창 최종값에서 장비 기여분을 빼 내실 베이스라인을 고정하고, 장비 조합을 바꿨을 때의 데미지·환산을 계산한다.
 * 주스탯 = (내실 순스탯 + 장비 순스탯) × (1 + 장비% + 내실%) + %미적용 스탯
 */
public class CharacterModel {

    public record Window(double main, double sub, double atk, double dmg, double boss, double cd,
                         double ied, double fd, double statAttackMax, double combatPower,
                         double arcaneForce, double authenticForce) {
    }

    public record Eval(double main, double sub, double atk, double dmg, double boss, double cd,
                       double ied, double fd, double damage) {
    }

    private final JobInfo job;
    private final int level;
    private final Window window;
    private final double nonPctMain;
    private final double nonPctSub;
    private final double statPctInner;
    private final double atkPctInner;
    private final SetCatalog sets;
    private Map<String, EquippedItem> baseItems;

    private final double innerMainFlat;
    private final double innerSubFlat;
    private final double innerAtkFlat;
    private final double innerDmg;
    private final double innerBoss;
    private final double innerCd;
    private final double innerIedRemain;
    private double hexaMult = 1.0;
    private double anchorMult = 1.0;
    private double nonPctDeltaMain = 0;
    private double nonPctDeltaSub = 0;

    public CharacterModel(JobInfo job, int level, Window window, double nonPctMain, double nonPctSub,
                          double statPctInner, double atkPctInner, SetCatalog sets, Map<String, EquippedItem> items) {
        this.job = job;
        this.level = level;
        this.window = window;
        this.nonPctMain = nonPctMain;
        this.nonPctSub = nonPctSub;
        this.statPctInner = statPctInner;
        this.atkPctInner = atkPctInner;
        this.sets = sets;
        this.baseItems = new LinkedHashMap<>(items);

        Contribution e = equipmentTotal(baseItems);
        double mainPct = 1 + (e.mainPct(job) + statPctInner) / 100.0;
        double subPct = 1 + (e.subPct(job) + statPctInner) / 100.0;
        double atkPct = 1 + (e.attackPct(job) + atkPctInner) / 100.0;
        this.innerMainFlat = (window.main() - nonPctMain) / mainPct - e.mainFlat(job);
        this.innerSubFlat = job.subStats().isEmpty() ? 0 : (window.sub() - nonPctSub) / subPct - e.subFlat(job);
        this.innerAtkFlat = window.atk() / atkPct - e.attack(job);
        this.innerDmg = window.dmg() - e.dmg;
        this.innerBoss = window.boss() - e.boss;
        this.innerCd = window.cd() - e.cd;
        double equipRemain = 1 - e.iedTotal();
        this.innerIedRemain = equipRemain <= 0 ? 1 : (1 - window.ied() / 100.0) / equipRemain;
    }

    public Contribution equipmentTotal(Map<String, EquippedItem> items) {
        Contribution total = new Contribution();
        List<EquippedItem> list = new ArrayList<>(items.values());
        for (EquippedItem it : list) {
            total.addAll(it.contribution());
        }
        total.addAll(sets.effectsFor(list));
        return total;
    }

    public Eval evaluate(Map<String, EquippedItem> items, double extraFdPct, int pdr) {
        Contribution e = equipmentTotal(items);
        double main = (innerMainFlat + e.mainFlat(job)) * (1 + (e.mainPct(job) + statPctInner) / 100.0)
                + nonPctMain + nonPctDeltaMain;
        double sub = job.subStats().isEmpty() ? 0
                : (innerSubFlat + e.subFlat(job)) * (1 + (e.subPct(job) + statPctInner) / 100.0) + nonPctSub + nonPctDeltaSub;
        double atk = Math.floor((innerAtkFlat + e.attack(job)) * (1 + (e.attackPct(job) + atkPctInner) / 100.0));
        double dmg = innerDmg + e.dmg;
        double boss = innerBoss + e.boss;
        double cd = innerCd + e.cd;
        double ied = 1 - innerIedRemain * (1 - e.iedTotal());
        double fd = window.fd() + extraFdPct;
        double iedAdj = Math.max(0, 1 - pdr / 100.0 * (1 - ied));
        double damage = (4 * main + sub) * atk * (1 + (dmg + boss) / 100.0) * (1.35 + cd / 100.0)
                * iedAdj * (1 + fd / 100.0);
        return new Eval(main, sub, atk, dmg, boss, cd, ied * 100, fd, damage);
    }

    /** 보스 데미지 상대값. damageMult: 포스 보정·추가 헥사 강화처럼 최종 데미지에 곱해지는 배수. 현재 헥사 배수는 항상 곱한다. */
    public double damage(Map<String, EquippedItem> items, double extraFdPct, int pdr, double damageMult) {
        return evaluate(items, extraFdPct, pdr).damage() * damageMult * hexaMult * anchorMult;
    }

    /** 사용자가 입력한 스카우터 헥환 기준점으로 맞추는 배수(입력이 없으면 1). */
    public void setAnchorMult(double anchorMult) {
        this.anchorMult = anchorMult;
    }

    public double anchorMult() {
        return anchorMult;
    }

    /**
     * 내실 기준선은 접속 중이던 세팅으로 고정한 채, 계산에 쓸 장비·프리셋 세팅을 바꾼다.
     * items에는 다른 프리셋 효과를 담은 가상 아이템을 넣을 수 있고, %미적용 스탯 차이는 따로 받는다.
     */
    public void rebase(Map<String, EquippedItem> items, double nonPctMainDelta, double nonPctSubDelta) {
        this.baseItems = new LinkedHashMap<>(items);
        this.nonPctDeltaMain = nonPctMainDelta;
        this.nonPctDeltaSub = nonPctSubDelta;
    }

    /** 현재 헥사 스킬 강화 상태의 최종뎀 배수(스탯창에 안 잡히는 부분). */
    public void setHexaMult(double hexaMult) {
        this.hexaMult = hexaMult;
    }

    public double hexaMult() {
        return hexaMult;
    }

    /** 자체 환산(스케일 적용 전). */
    public double hwansan(Map<String, EquippedItem> items, double extraFdPct, int pdr, RefSpec ref) {
        return hwansan(items, extraFdPct, pdr, ref, 1.0);
    }

    /** damageMult: 포스 보정처럼 최종 데미지에 곱해지는 배수. */
    public double hwansan(Map<String, EquippedItem> items, double extraFdPct, int pdr, RefSpec ref, double damageMult) {
        double damage = evaluate(items, extraFdPct, pdr).damage() * damageMult;
        return Math.max(0, (damage / ref.k() - ref.sub()) / 4.0);
    }

    public JobInfo job() {
        return job;
    }

    public int level() {
        return level;
    }

    public Window window() {
        return window;
    }

    public Map<String, EquippedItem> baseItems() {
        return new LinkedHashMap<>(baseItems);
    }

    public Map<String, Integer> setCounts(Map<String, EquippedItem> items) {
        return sets.countSets(new ArrayList<>(items.values()));
    }

    public double statPctInner() {
        return statPctInner;
    }
}
