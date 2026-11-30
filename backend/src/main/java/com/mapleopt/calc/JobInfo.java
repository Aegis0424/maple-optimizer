package com.mapleopt.calc;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

public record JobInfo(String name, String group, List<Integer> mainStats, List<Integer> subStats, boolean magic, boolean supported) {

    public static final int STR = 0, DEX = 1, INT = 2, LUK = 3;
    public static final String[] STAT_NAMES = {"STR", "DEX", "INT", "LUK"};

    private static final Map<String, JobInfo> JOBS = new HashMap<>();

    private static void put(String group, int main, int sub, boolean magic, String... names) {
        for (String n : names) {
            JOBS.put(n, new JobInfo(n, group, List.of(main), List.of(sub), magic, true));
        }
    }

    static {
        put("전사", STR, DEX, false, "히어로", "팔라딘", "다크나이트", "소울마스터", "미하일", "블래스터",
                "데몬슬레이어", "아란", "카이저", "아델", "제로", "렌");
        put("마법사", INT, LUK, true, "아크메이지(불,독)", "아크메이지(썬,콜)", "비숍", "플레임위자드", "배틀메이지",
                "에반", "루미너스", "일리움", "라라", "키네시스");
        put("궁수", DEX, STR, false, "보우마스터", "신궁", "패스파인더", "윈드브레이커", "와일드헌터", "메르세데스", "카인");
        put("도적", LUK, DEX, false, "나이트로드", "나이트워커", "팬텀", "칼리");
        put("해적", STR, DEX, false, "바이퍼", "캐논마스터", "캐논슈터", "스트라이커", "은월", "아크");
        put("해적", DEX, STR, false, "캡틴", "메카닉", "엔젤릭버스터");
        put("해적", LUK, DEX, false, "호영");
        for (String n : List.of("섀도어", "듀얼블레이드", "카데나")) {
            JOBS.put(n, new JobInfo(n, "도적", List.of(LUK), List.of(DEX, STR), false, true));
        }
        JOBS.put("제논", new JobInfo("제논", "해적", List.of(STR, DEX, LUK), List.of(), false, true));
        JOBS.put("데몬어벤져", new JobInfo("데몬어벤져", "전사", List.of(STR), List.of(), false, false));
    }

    public static JobInfo of(String className) {
        JobInfo info = JOBS.get(className);
        if (info != null) {
            return info;
        }
        return new JobInfo(className == null ? "알 수 없음" : className, "공용", List.of(STR), List.of(DEX), false, false);
    }
}
