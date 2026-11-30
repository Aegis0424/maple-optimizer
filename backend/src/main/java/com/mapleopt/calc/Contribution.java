package com.mapleopt.calc;

import java.util.ArrayList;
import java.util.List;

/** 장비 한 부위(또는 세트 효과)가 주는 능력치. 퍼센트 값은 % 단위(예: 9 = 9%). */
public class Contribution {
    public final double[] flat = new double[4];
    public final double[] pct = new double[4];
    public double allPct;
    public double atk;
    public double matk;
    public double atkPct;
    public double matkPct;
    public double boss;
    public double dmg;
    public double cd;
    public final List<Double> ied = new ArrayList<>();

    public void addAll(Contribution o) {
        for (int i = 0; i < 4; i++) {
            flat[i] += o.flat[i];
            pct[i] += o.pct[i];
        }
        allPct += o.allPct;
        atk += o.atk;
        matk += o.matk;
        atkPct += o.atkPct;
        matkPct += o.matkPct;
        boss += o.boss;
        dmg += o.dmg;
        cd += o.cd;
        ied.addAll(o.ied);
    }

    public void addAllStatFlat(double v) {
        for (int i = 0; i < 4; i++) {
            flat[i] += v;
        }
    }

    /** 곱연산 방무를 하나로 합친 값(0~1). */
    public double iedTotal() {
        double remain = 1.0;
        for (double v : ied) {
            remain *= (1 - v / 100.0);
        }
        return 1 - remain;
    }

    public double mainFlat(JobInfo job) {
        double s = 0;
        for (int i : job.mainStats()) s += flat[i];
        return s;
    }

    public double subFlat(JobInfo job) {
        double s = 0;
        for (int i : job.subStats()) s += flat[i];
        return s;
    }

    public double mainPct(JobInfo job) {
        if (job.mainStats().isEmpty()) return allPct;
        double s = 0;
        for (int i : job.mainStats()) s += pct[i];
        return s / job.mainStats().size() + allPct;
    }

    public double subPct(JobInfo job) {
        if (job.subStats().isEmpty()) return allPct;
        double s = 0;
        for (int i : job.subStats()) s += pct[i];
        return s / job.subStats().size() + allPct;
    }

    public double attack(JobInfo job) {
        return job.magic() ? matk : atk;
    }

    public double attackPct(JobInfo job) {
        return job.magic() ? matkPct : atkPct;
    }
}
