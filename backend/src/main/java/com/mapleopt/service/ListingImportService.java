package com.mapleopt.service;

import com.mapleopt.repo.IconRepository;
import com.mapleopt.repo.ListingRepository;
import com.mapleopt.repo.ListingRepository.Listing;
import org.springframework.stereotype.Service;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** OCR 결과를 정리한 CSV를 매물 테이블에 넣는다. 가위 0회 매물과 형식 오류 행은 건너뛴다. */
@Service
public class ListingImportService {

    public static final List<String> HEADER = List.of(
            "item_name", "slot", "set_name", "job_group", "starforce", "nostar",
            "str", "dex", "int", "luk", "str_pct", "dex_pct", "int_pct", "luk_pct", "all_pct",
            "atk", "matk", "atk_pct", "matk_pct", "boss", "ied", "dmg", "cd",
            "price", "world", "scissors", "collected_week", "icon_url");

    private final ListingRepository repo;
    private final IconRepository icons;

    public ListingImportService(ListingRepository repo, IconRepository icons) {
        this.repo = repo;
        this.icons = icons;
    }

    public Map<String, Object> importCsv(InputStream in) throws IOException {
        BufferedReader br = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
        String headerLine = br.readLine();
        if (headerLine == null) {
            return Map.of("inserted", 0, "errors", List.of("빈 파일입니다."));
        }
        headerLine = headerLine.replace("﻿", "");
        List<String> header = split(headerLine);
        Map<String, Integer> idx = new HashMap<>();
        for (int i = 0; i < header.size(); i++) idx.put(header.get(i).trim(), i);
        List<String> missing = new ArrayList<>();
        for (String h : List.of("item_name", "slot", "price", "collected_week")) {
            if (!idx.containsKey(h)) missing.add(h);
        }
        if (!missing.isEmpty()) {
            return Map.of("inserted", 0, "errors", List.of("필수 컬럼 없음: " + missing));
        }

        int inserted = 0;
        int skippedScissors = 0;
        Map<String, String> iconMap = new LinkedHashMap<>();
        List<String> errors = new ArrayList<>();
        String line;
        int lineNo = 1;
        while ((line = br.readLine()) != null) {
            lineNo++;
            if (line.isBlank()) continue;
            List<String> cols = split(line);
            try {
                int scissors = (int) d(cols, idx, "scissors", 1);
                if (scissors < 1) {
                    skippedScissors++;
                    continue;
                }
                String setName = s(cols, idx, "set_name");
                Listing l = new Listing(0, req(cols, idx, "item_name"), req(cols, idx, "slot"),
                        setName.isBlank() ? null : setName,
                        s(cols, idx, "job_group").isBlank() ? "공용" : s(cols, idx, "job_group"),
                        (int) d(cols, idx, "starforce", 0),
                        Boolean.parseBoolean(s(cols, idx, "nostar")) || "1".equals(s(cols, idx, "nostar")),
                        (int) d(cols, idx, "str", 0), (int) d(cols, idx, "dex", 0),
                        (int) d(cols, idx, "int", 0), (int) d(cols, idx, "luk", 0),
                        d(cols, idx, "str_pct", 0), d(cols, idx, "dex_pct", 0), d(cols, idx, "int_pct", 0),
                        d(cols, idx, "luk_pct", 0), d(cols, idx, "all_pct", 0),
                        (int) d(cols, idx, "atk", 0), (int) d(cols, idx, "matk", 0),
                        d(cols, idx, "atk_pct", 0), d(cols, idx, "matk_pct", 0),
                        d(cols, idx, "boss", 0), d(cols, idx, "ied", 0), d(cols, idx, "dmg", 0), d(cols, idx, "cd", 0),
                        (long) d(cols, idx, "price", -1),
                        s(cols, idx, "world").isBlank() ? "스카니아" : s(cols, idx, "world"),
                        scissors, LocalDate.parse(req(cols, idx, "collected_week")), false);
                if (l.price() <= 0) throw new IllegalArgumentException("가격이 비어 있음");
                repo.insert(l);
                inserted++;
                String icon = s(cols, idx, "icon_url");
                if (!icon.isBlank()) iconMap.put(l.itemName(), icon);
            } catch (Exception e) {
                errors.add(lineNo + "행: " + e.getMessage());
            }
        }
        icons.upsertAll(iconMap);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("inserted", inserted);
        out.put("icons", iconMap.size());
        out.put("skippedScissorsZero", skippedScissors);
        out.put("errors", errors.size() > 50 ? errors.subList(0, 50) : errors);
        return out;
    }

    private static String s(List<String> cols, Map<String, Integer> idx, String key) {
        Integer i = idx.get(key);
        if (i == null || i >= cols.size()) return "";
        return cols.get(i).trim();
    }

    private static String req(List<String> cols, Map<String, Integer> idx, String key) {
        String v = s(cols, idx, key);
        if (v.isBlank()) throw new IllegalArgumentException(key + " 값이 비어 있음");
        return v;
    }

    private static double d(List<String> cols, Map<String, Integer> idx, String key, double def) {
        String v = s(cols, idx, key).replace(",", "").replace("%", "");
        if (v.isBlank()) return def;
        return Double.parseDouble(v);
    }

    static List<String> split(String line) {
        List<String> out = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        boolean quoted = false;
        for (int i = 0; i < line.length(); i++) {
            char ch = line.charAt(i);
            if (ch == '"') {
                if (quoted && i + 1 < line.length() && line.charAt(i + 1) == '"') {
                    cur.append('"');
                    i++;
                } else {
                    quoted = !quoted;
                }
            } else if (ch == ',' && !quoted) {
                out.add(cur.toString());
                cur.setLength(0);
            } else {
                cur.append(ch);
            }
        }
        out.add(cur.toString());
        return out;
    }
}
