package com.mapleopt.calc;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Component
public class SetCatalog {

    public record Keyword(String keyword, String setName, boolean lucky) {
    }

    public record Tier(String setName, int pieces, int mainSub, int allStat, int atk,
                       double boss, double ied, double dmg, double cd) {
    }

    private final JdbcTemplate jdbc;
    private volatile List<Keyword> keywords = List.of();
    private volatile Map<String, List<Tier>> tiers = Map.of();

    public SetCatalog(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public synchronized void reload() {
        keywords = jdbc.query("SELECT keyword, set_name, lucky FROM set_keyword ORDER BY length(keyword) DESC",
                (rs, i) -> new Keyword(rs.getString(1), rs.getString(2), rs.getBoolean(3)));
        Map<String, List<Tier>> map = new HashMap<>();
        jdbc.query("SELECT set_name, piece_count, main_sub_stat, all_stat, atk, boss, ied, dmg, cd FROM set_effect ORDER BY set_name, piece_count",
                rs -> {
                    Tier t = new Tier(rs.getString(1), rs.getInt(2), rs.getInt(3), rs.getInt(4), rs.getInt(5),
                            rs.getDouble(6), rs.getDouble(7), rs.getDouble(8), rs.getDouble(9));
                    map.computeIfAbsent(t.setName(), k -> new ArrayList<>()).add(t);
                });
        tiers = map;
    }

    private void ensureLoaded() {
        if (tiers.isEmpty()) {
            reload();
        }
    }

    public Keyword match(String itemName) {
        ensureLoaded();
        if (itemName == null) return null;
        for (Keyword k : keywords) {
            if (itemName.contains(k.keyword())) {
                return k;
            }
        }
        return null;
    }

    public int maxPieces(String setName) {
        ensureLoaded();
        List<Tier> list = tiers.get(setName);
        if (list == null || list.isEmpty()) return 0;
        return list.get(list.size() - 1).pieces();
    }

    /** 세트별 적용 부위 수. 럭키 아이템은 자기 세트에 포함되고, 3부위 이상인 다른 세트에 1부위로 더해진다. */
    public Map<String, Integer> countSets(List<EquippedItem> items) {
        ensureLoaded();
        Map<String, Integer> counts = new LinkedHashMap<>();
        List<String> luckyOwnSets = new ArrayList<>();
        for (EquippedItem it : items) {
            if (it.setName() != null) {
                counts.merge(it.setName(), 1, Integer::sum);
            }
            if (it.lucky()) {
                luckyOwnSets.add(it.setName());
            }
        }
        if (!luckyOwnSets.isEmpty()) {
            for (Map.Entry<String, Integer> e : counts.entrySet()) {
                if (luckyOwnSets.contains(e.getKey())) continue;
                if (e.getValue() >= 3) {
                    e.setValue(Math.min(e.getValue() + luckyOwnSets.size(), maxPieces(e.getKey())));
                }
            }
        }
        return counts;
    }

    public Contribution effects(String setName, int count) {
        ensureLoaded();
        Contribution c = new Contribution();
        List<Tier> list = tiers.get(setName);
        if (list == null) return c;
        for (Tier t : list) {
            if (t.pieces() > count) break;
            c.addAllStatFlat(t.allStat());
            if (t.mainSub() > 0) {
                c.addAllStatFlat(t.mainSub());
            }
            c.atk += t.atk();
            c.matk += t.atk();
            c.boss += t.boss();
            c.dmg += t.dmg();
            c.cd += t.cd();
            if (t.ied() > 0) c.ied.add(t.ied());
        }
        return c;
    }

    public Contribution effectsFor(List<EquippedItem> items) {
        Contribution total = new Contribution();
        countSets(items).forEach((set, n) -> total.addAll(effects(set, n)));
        return total;
    }
}
