package com.mapleopt.calc;

import org.springframework.stereotype.Component;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * 메이플스카우터 헥환 h와 데미지 상대값 G(h)의 변환표.
 * 데미지가 x배가 되면 헥환은 G⁻¹(G(h)·x). 국소 지수 k = dlnG/dlnh 는 9만 이하 약 2.4, 12만 이상 약 4.2.
 */
@Component
public class HwCurve {

    private final double[] h;
    private final double[] g;

    public HwCurve() {
        this(load("/hexa/hw_curve.csv"));
    }

    HwCurve(double[][] table) {
        this.h = table[0];
        this.g = table[1];
    }

    public double lnG(double x) {
        if (x <= 0) return Double.NEGATIVE_INFINITY;
        int n = h.length;
        if (x <= h[0]) return g[0] + slope(0) * Math.log(x / h[0]);
        if (x >= h[n - 1]) return g[n - 1] + slope(n - 2) * Math.log(x / h[n - 1]);
        int i = upper(x);
        double t = (x - h[i - 1]) / (h[i] - h[i - 1]);
        return g[i - 1] + t * (g[i] - g[i - 1]);
    }

    /** lnG의 역함수. */
    public double h(double lnG) {
        int n = h.length;
        if (lnG <= g[0]) return h[0] * Math.exp((lnG - g[0]) / slope(0));
        if (lnG >= g[n - 1]) return h[n - 1] * Math.exp((lnG - g[n - 1]) / slope(n - 2));
        int lo = 0;
        int hi = n - 1;
        while (hi - lo > 1) {
            int mid = (lo + hi) >>> 1;
            if (g[mid] < lnG) lo = mid;
            else hi = mid;
        }
        double t = (lnG - g[lo]) / (g[hi] - g[lo]);
        return h[lo] + t * (h[hi] - h[lo]);
    }

    /** 헥환 x에서 국소 지수(데미지 1%당 헥환 몇 %의 역수). */
    public double exponentAt(double x) {
        double e = 1.0005;
        return (lnG(x * e) - lnG(x / e)) / Math.log(e * e);
    }

    private double slope(int i) {
        return (g[i + 1] - g[i]) / Math.log(h[i + 1] / h[i]);
    }

    private int upper(double x) {
        int lo = 0;
        int hi = h.length - 1;
        while (hi - lo > 1) {
            int mid = (lo + hi) >>> 1;
            if (h[mid] < x) lo = mid;
            else hi = mid;
        }
        return hi;
    }

    private static double[][] load(String path) {
        try (InputStream in = HwCurve.class.getResourceAsStream(path)) {
            if (in == null) throw new IllegalStateException(path + " 없음");
            BufferedReader br = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
            List<double[]> rows = new ArrayList<>();
            String line;
            while ((line = br.readLine()) != null) {
                if (line.isBlank() || line.startsWith("#") || line.startsWith("h,")) continue;
                String[] p = line.split(",");
                rows.add(new double[]{Double.parseDouble(p[0]), Double.parseDouble(p[1])});
            }
            double[][] t = new double[2][rows.size()];
            for (int i = 0; i < rows.size(); i++) {
                t[0][i] = rows.get(i)[0];
                t[1][i] = rows.get(i)[1];
            }
            return t;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
