package com.mapleopt.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.mapleopt.calc.CashLabels;
import com.mapleopt.calc.CharacterModel;
import com.mapleopt.calc.Contribution;
import com.mapleopt.calc.EquippedItem;
import com.mapleopt.calc.HexaState;
import com.mapleopt.calc.JobInfo;
import com.mapleopt.calc.OptionParser;
import com.mapleopt.calc.PresetEffects;
import com.mapleopt.calc.RefSpec;
import com.mapleopt.calc.SetCatalog;
import com.mapleopt.nexon.NexonApiClient;
import com.mapleopt.repo.BossRepository;
import com.mapleopt.repo.AnchorRepository;
import com.mapleopt.repo.HexaRepository;
import com.mapleopt.repo.IconRepository;
import com.mapleopt.repo.ListingRepository;
import com.mapleopt.repo.SettingsRepository;
import com.mapleopt.web.ApiException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class CharacterService {

    public record Core(String ocid, String name, String className, String world, int level, JobInfo job,
                       JsonNode basic, JsonNode stat, JsonNode equipment, JsonNode setEffect, JsonNode cash,
                       int presetNo, Set<String> labelSlots, CharacterModel model, HexaState hexa,
                       Map<String, Integer> bossPresets, Map<String, Integer> activePresets) {
    }

    private static final Pattern FIRST_NUMBER = Pattern.compile("(\\d+)");

    private final NexonApiClient api;
    private static final Logger log = LoggerFactory.getLogger(CharacterService.class);
    private final SetCatalog sets;
    private final SettingsRepository settings;
    private final BossRepository bosses;
    private final ListingRepository listings;
    private final IconRepository icons;
    private final BossMath bossMath;
    private final HexaRepository hexaSteps;
    private final AnchorRepository anchors;

    public CharacterService(NexonApiClient api, SetCatalog sets, SettingsRepository settings,
                            BossRepository bosses, ListingRepository listings, IconRepository icons, BossMath bossMath,
                            HexaRepository hexaSteps, AnchorRepository anchors) {
        this.api = api;
        this.sets = sets;
        this.settings = settings;
        this.bosses = bosses;
        this.listings = listings;
        this.icons = icons;
        this.bossMath = bossMath;
        this.hexaSteps = hexaSteps;
        this.anchors = anchors;
    }

    public Core load(String characterName, Integer presetNo, boolean refresh, boolean plusActive) {
        return load(characterName, presetNo, refresh, plusActive, null);
    }

    public Core load(String characterName, Integer presetNo, boolean refresh, boolean plusActive, String date) {
        String ocid = api.findOcid(characterName);
        boolean cache = !refresh;
        JsonNode basic = api.character("character/basic", ocid, cache, date);
        JsonNode stat = api.character("character/stat", ocid, cache, date);
        JsonNode equipment = api.character("character/item-equipment", ocid, cache, date);
        JsonNode setEffect = api.character("character/set-effect", ocid, cache, date);
        JsonNode symbol = api.character("character/symbol-equipment", ocid, cache, date);
        JsonNode hyper = api.character("character/hyper-stat", ocid, cache, date);
        JsonNode cash = api.character("character/cashitem-equipment", ocid, cache, date);
        rememberIcons(equipment);

        String className = basic.path("character_class").asText("");
        String world = basic.path("world_name").asText("");
        int level = basic.path("character_level").asInt(0);
        JobInfo job = JobInfo.of(className);

        Map<String, EquippedItem> items = parseItems(equipment.path("item_equipment"), level);
        Set<String> labelSlots = masterLabelSlots(cash);
        if (!labelSlots.isEmpty()) {
            items.put(CashLabels.PSEUDO_SLOT, CashLabels.pseudoItem(labelSlots, plusActive));
        }

        CharacterModel.Window window = window(stat, job);
        double[] nonPct = nonPctStats(symbol, hyper);
        double nonPctMain = 0;
        for (int i : job.mainStats()) nonPctMain += nonPct[i];
        double nonPctSub = 0;
        for (int i : job.subStats()) nonPctSub += nonPct[i];

        CharacterModel model = new CharacterModel(job, level, window, nonPctMain, nonPctSub,
                settings.getDouble("stat_pct_inner", 15), settings.getDouble("atk_pct_inner", 0), sets, items);

        JsonNode ability = optional(() -> api.character("character/ability", ocid, cache, date));
        JsonNode raider = optional(() -> api.union("user/union-raider", ocid, cache, date));
        BossSetup setup = chooseBossSetup(model, job, level, equipment, hyper, ability, raider, presetNo, labelSlots,
                plusActive, true);
        model.rebase(setup.items(), setup.nonPctMain(), setup.nonPctSub());
        int usedPreset = setup.presets().getOrDefault("equipment", 0);

        HexaState hexa = HexaState.none();
        List<HexaRepository.Step> steps = hexaSteps.steps(className);
        if (!steps.isEmpty()) {
            JsonNode hm = null;
            try {
                hm = api.character("character/hexamatrix", ocid, cache, date);
            } catch (ApiException e) {
                if (e.getStatus().value() == 429) throw e;
                log.warn("hexamatrix {} 조회 실패: {}", characterName, e.getMessage());
            }
            hexa = HexaState.of(steps, hm);
            model.setHexaMult(hexa.mult());
        }

        String realName = basic.path("character_name").asText(characterName);
        AnchorRepository.Anchor anchor = date == null ? anchors.find(realName).orElse(null) : null;
        if (anchor != null && anchor.damageRef() > 0 && anchor.siteHwansan() > 0) {
            // 헥환 = G⁻¹(G(입력 헥환) × 지금 데미지 / 입력 시점 데미지) 가 되도록 데미지 배수를 맞춘다.
            double lnTarget = bossMath.hw().lnG(anchor.siteHwansan()) - Math.log(anchor.damageRef());
            model.setAnchorMult(Math.exp(lnTarget - bossMath.globalLnScale()));
        }

        return new Core(ocid, realName, className, world, level, job,
                basic, stat, equipment, setEffect, cash, usedPreset, labelSlots, model, hexa, setup.presets(), setup.active());
    }

    public Map<String, Object> summary(String characterName, Integer presetNo, boolean refresh) {
        Core core = load(characterName, presetNo, refresh, false);
        RefSpec ref = settings.refSpec();
        CharacterModel m = core.model();
        Map<String, EquippedItem> items = m.baseItems();

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("ocid", core.ocid());
        out.put("basic", core.basic());
        out.put("job", Map.of("name", core.job().name(), "group", core.job().group(),
                "supported", core.job().supported(), "magic", core.job().magic()));
        out.put("presetNo", core.presetNo());
        out.put("bossPresets", core.bossPresets());
        out.put("activePresets", core.activePresets());
        out.put("window", m.window());
        out.put("hwansan", Math.round(bossMath.headline(m.damage(items, 0, (int) ref.pdrPct(), 1.0))));
        out.put("hwansanScale", Math.round(bossMath.globalLnScale() * 10000) / 10000.0);
        out.put("hwansanCalibrated", !settings.get("hwansan_calibrated_at", "").isBlank());
        anchors.find(core.name()).ifPresentOrElse(a -> out.put("anchor", Map.of("siteHwansan", Math.round(a.siteHwansan()),
                "createdAt", a.createdAt().toString())), () -> out.put("anchor", null));
        Map<String, Object> hexaOut = new LinkedHashMap<>();
        hexaOut.put("supported", core.hexa().supported());
        hexaOut.put("fdPct", Math.round((core.hexa().mult() - 1) * 1000) / 10.0);
        hexaOut.put("levels", core.hexa().levels());
        hexaOut.put("next", core.hexa().next(5, settings.getDouble("sol_erda_piece_price", 6450000)));
        hexaOut.put("unmatched", core.hexa().unmatched());
        out.put("hexa", hexaOut);
        out.put("hexaPiecePrice", settings.getDouble("sol_erda_piece_price", 6450000));
        out.put("statPctInnerAssumption", m.statPctInner());

        List<Map<String, Object>> equipList = new ArrayList<>();
        for (JsonNode it : presetList(core)) {
            String slot = it.path("item_equipment_slot").asText("");
            EquippedItem e = items.get(slot);
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("slot", slot);
            row.put("name", it.path("item_name").asText(""));
            row.put("icon", it.path("item_icon").asText(null));
            row.put("starforce", it.path("starforce").asText("0"));
            row.put("setName", e == null ? null : e.setName());
            row.put("lucky", e != null && e.lucky());
            row.put("potentialGrade", it.path("potential_option_grade").asText(null));
            row.put("potentials", List.of(it.path("potential_option_1").asText(""), it.path("potential_option_2").asText(""),
                    it.path("potential_option_3").asText("")));
            row.put("additionalPotentials", List.of(it.path("additional_potential_option_1").asText(""),
                    it.path("additional_potential_option_2").asText(""), it.path("additional_potential_option_3").asText("")));
            String cut = it.path("cuttable_count").asText("");
            row.put("cuttable", cut.isBlank() || "255".equals(cut) ? null : cut);
            row.put("raw", it);
            equipList.add(row);
        }
        out.put("equipment", equipList);
        out.put("title", core.equipment().path("title"));
        out.put("ourSetCounts", m.setCounts(items));
        out.put("apiSetEffect", core.setEffect().path("set_effect"));
        out.put("masterLabelSlots", core.labelSlots());

        List<Map<String, Object>> bossRows = new ArrayList<>();
        Map<String, Map<String, Object>> byCode = new LinkedHashMap<>();
        for (BossRepository.Boss b : bosses.all()) {
            Map<String, Object> row = bossRow(b, m, items, ref, core.level());
            bossRows.add(row);
            if (b.bossCode() != null) byCode.put(b.bossCode(), row);
        }
        out.put("bosses", bossRows);

        List<Map<String, Object>> modes = new ArrayList<>();
        for (BossRepository.Mode md : bosses.modes()) {
            Map<String, Object> mm = new LinkedHashMap<>();
            mm.put("id", md.id());
            mm.put("name", md.name());
            mm.put("description", md.description());
            mm.put("partyOptions", md.partyOptions());
            List<Map<String, Object>> list = new ArrayList<>();
            for (String code : md.bossCodes()) {
                Map<String, Object> r = byCode.get(code);
                if (r != null) list.add(r);
            }
            mm.put("bosses", list);
            modes.add(mm);
        }
        out.put("modes", modes);
        out.put("forces", Map.of("arcane", Math.round(m.window().arcaneForce()),
                "authentic", Math.round(m.window().authenticForce())));
        out.put("demoData", listings.hasDemo());
        return out;
    }

    /** 보스 카드 한 장: 포스 보정 포함 솔플 배율, 상태, 포스 안내. */
    public Map<String, Object> bossRow(BossRepository.Boss b, CharacterModel m, Map<String, EquippedItem> items,
                                       RefSpec ref, int charLevel) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("id", b.id());
        row.put("code", b.bossCode());
        row.put("name", b.label());
        row.put("difficulty", b.difficulty());
        row.put("icon", b.iconUrl());
        row.put("destiny", b.destiny());
        row.put("demo", b.demo());
        row.put("bossLevel", b.bossLevel());
        row.put("maxParty", b.maxParty());
        row.put("minLow", b.minLow() * 100);
        row.put("minHigh", b.minHigh() * 100);
        row.put("safeLow", b.safeLow() * 100);
        row.put("levelGap", b.bossLevel() != null && charLevel < b.bossLevel() ? b.bossLevel() - charLevel : 0);
        BossMath.Force force = bossMath.force(b, m.window());
        row.put("force", force.toMap());
        row.put("forceVerified", b.forceVerified());
        BossMath.Curve curve = bossMath.curve(b);
        if (curve == null) {
            row.put("status", "컷 데이터 없음");
            return row;
        }
        double dmg = m.damage(items, 0, b.pdr(), force.rel());
        double ratio = curve.ratio(dmg, 1);
        row.put("ratio", Math.round(ratio * 1000) / 10.0);
        row.put("siteHwansan", Math.round(curve.siteX(dmg)));
        row.putAll(bossMath.status(b, ratio));
        if (force.toMax() != null && force.factor() < force.maxFactor()) {
            double xMax = m.damage(items, 0, b.pdr(), 1.0);
            row.put("ratioAtMaxForce", Math.round(curve.ratio(xMax, 1) * 1000) / 10.0);
        }
        if (force.toNext() != null && force.relNext() != null) {
            double xNext = m.damage(items, 0, b.pdr(), force.relNext());
            row.put("ratioAtNextForce", Math.round(curve.ratio(xNext, 1) * 1000) / 10.0);
        }
        return row;
    }

    public JsonNode raw(String characterName, String endpoint) {
        String ocid = api.findOcid(characterName);
        if (NexonApiClient.UNION_ENDPOINTS.contains(endpoint)) {
            return api.union(endpoint, ocid, true);
        }
        return api.character(endpoint, ocid, true);
    }

    /** 계산에 쓴 프리셋의 부위별 원본 장비 JSON(툴팁용). */
    public Map<String, JsonNode> rawItems(Core core) {
        Map<String, JsonNode> m = new LinkedHashMap<>();
        for (JsonNode it : presetList(core)) m.put(it.path("item_equipment_slot").asText(""), it);
        return m;
    }

    private JsonNode presetList(Core core) {
        int p = core.presetNo();
        JsonNode list = p >= 1 && p <= 3 ? core.equipment().path("item_equipment_preset_" + p) : core.equipment().path("item_equipment");
        if (!list.isArray() || list.isEmpty()) list = core.equipment().path("item_equipment");
        return list;
    }

    private CharacterModel.Window window(JsonNode stat, JobInfo job) {
        Map<String, Double> m = new LinkedHashMap<>();
        for (JsonNode s : stat.path("final_stat")) {
            String v = s.path("stat_value").asText("0").replace(",", "");
            try {
                m.put(s.path("stat_name").asText(""), Double.parseDouble(v));
            } catch (NumberFormatException ignored) {
                // 문자열 값은 건너뛴다
            }
        }
        double main = 0;
        for (int i : job.mainStats()) main += m.getOrDefault(JobInfo.STAT_NAMES[i], 0.0);
        double sub = 0;
        for (int i : job.subStats()) sub += m.getOrDefault(JobInfo.STAT_NAMES[i], 0.0);
        double atk = m.getOrDefault(job.magic() ? "마력" : "공격력", 0.0);
        return new CharacterModel.Window(main, sub, atk, m.getOrDefault("데미지", 0.0),
                m.getOrDefault("보스 몬스터 데미지", 0.0), m.getOrDefault("크리티컬 데미지", 0.0),
                m.getOrDefault("방어율 무시", 0.0), m.getOrDefault("최종 데미지", 0.0),
                m.getOrDefault("최대 스탯공격력", 0.0), m.getOrDefault("전투력", 0.0),
                m.getOrDefault("아케인포스", 0.0), m.getOrDefault("어센틱포스", 0.0));
    }

    /** 스카우터 헥환 기준점 저장. 기준점 없이 계산한 지금 보스 세팅의 데미지를 함께 남긴다. */
    public Map<String, Object> saveAnchor(String characterName, double siteHwansan) {
        if (siteHwansan < 1000 || siteHwansan > 500000) {
            throw new ApiException(org.springframework.http.HttpStatus.BAD_REQUEST, "헥사환산은 1,000 ~ 500,000 사이로 입력해 주세요.");
        }
        Core core = load(characterName, null, true, false);
        double raw = core.model().damage(core.model().baseItems(), 0, (int) settings.refSpec().pdrPct(), 1.0)
                / core.model().anchorMult();
        anchors.save(core.name(), siteHwansan, raw);
        return Map.of("characterName", core.name(), "siteHwansan", Math.round(siteHwansan));
    }

    /** 넥슨 API 호출 없이 입력해 둔 헥사환산만 본다. */
    public Map<String, Object> anchorInfo(String characterName) {
        Map<String, Object> m = new java.util.LinkedHashMap<>();
        anchors.find(characterName.trim()).ifPresentOrElse(a -> {
            m.put("siteHwansan", Math.round(a.siteHwansan()));
            m.put("createdAt", a.createdAt().toString());
        }, () -> m.put("siteHwansan", null));
        return m;
    }

    public boolean hasAnchor(String characterName) {
        return anchors.find(characterName).isPresent();
    }

    public int deleteAnchor(String characterName) {
        return anchors.delete(characterName);
    }

    /** items: 계산용 장비(+가상 아이템), presets: 고른 프리셋, active: 접속 중이던 프리셋. 0 = 프리셋 정보 없음. */
    record BossSetup(Map<String, EquippedItem> items, double nonPctMain, double nonPctSub,
                     Map<String, Integer> presets, Map<String, Integer> active) {
    }

    static final String PRESET_SLOT = "보스 프리셋 차이";

    /**
     * 장비·하이퍼스탯·어빌리티·유니온 공격대 프리셋 조합 중 보스 데미지(기준 방어율)가 가장 큰 조합을 고른다.
     * 내실 기준선은 접속 중이던 세팅이므로 다른 프리셋은 그 차이만 더한다. auto=false면 접속 세팅을 그대로 쓴다.
     */
    BossSetup chooseBossSetup(CharacterModel model, JobInfo job, int level, JsonNode equipment, JsonNode hyper,
                              JsonNode ability, JsonNode raider, Integer equipOverride, Set<String> labelSlots,
                              boolean plusActive, boolean auto) {
        int actEquip = equipment.path("preset_no").asInt(0);
        int actHyper = hyper.path("use_preset_no").asInt(0);
        int actAbility = ability == null ? 0 : ability.path("preset_no").asInt(0);
        int actUnion = raider == null ? 0 : raider.path("use_preset_no").asInt(0);
        Map<String, Integer> active = new LinkedHashMap<>();
        active.put("equipment", actEquip);
        active.put("hyper", actHyper);
        active.put("ability", actAbility);
        active.put("union", actUnion);

        List<Integer> equipOpts = new ArrayList<>();
        if (equipOverride != null && equipOverride >= 1 && equipOverride <= 3) {
            equipOpts.add(equipOverride);
        } else if (auto) {
            for (int p = 1; p <= 3; p++) {
                if (!equipment.path("item_equipment_preset_" + p).isEmpty()) equipOpts.add(p);
            }
        }
        if (equipOpts.isEmpty()) equipOpts.add(actEquip);
        List<Integer> hyperOpts = options(auto && actHyper > 0, 3, p -> PresetEffects.hasHyper(hyper, p), actHyper);
        List<Integer> abilityOpts = options(auto && actAbility > 0, 3, p -> PresetEffects.hasAbility(ability, p), actAbility);
        List<Integer> unionOpts = options(auto && actUnion > 0, 5, p -> PresetEffects.hasUnion(raider, p), actUnion);

        Map<Integer, Map<String, EquippedItem>> equipItems = new LinkedHashMap<>();
        for (int p : equipOpts) {
            JsonNode list = p >= 1 && p <= 3 ? equipment.path("item_equipment_preset_" + p) : equipment.path("item_equipment");
            if (list.isEmpty()) list = equipment.path("item_equipment");
            Map<String, EquippedItem> m = parseItems(list, level);
            if (!labelSlots.isEmpty()) m.put(CashLabels.PSEUDO_SLOT, CashLabels.pseudoItem(labelSlots, plusActive));
            equipItems.put(p, m);
        }
        // 시드링(리스트레인트·컨티뉴어스)을 낀 장비 프리셋이 있으면 그 프리셋만 보스 세팅 후보로 본다.
        List<Integer> withSeed = new ArrayList<>();
        for (Map.Entry<Integer, Map<String, EquippedItem>> en : equipItems.entrySet()) {
            boolean seed = en.getValue().values().stream().anyMatch(it -> it.name() != null
                    && OptimizerService.LOCKED_RINGS.stream().anyMatch(it.name()::contains));
            if (seed) withSeed.add(en.getKey());
        }
        if (!withSeed.isEmpty() && withSeed.size() < equipOpts.size()) {
            equipOpts = withSeed;
        }
        PresetEffects.Effect hyAct = actHyper > 0 ? PresetEffects.hyper(hyper, actHyper) : null;
        PresetEffects.Effect abAct = actAbility > 0 ? PresetEffects.ability(ability, actAbility) : null;
        PresetEffects.Effect unAct = actUnion > 0 ? PresetEffects.union(raider, actUnion) : null;
        int pdr = (int) settings.refSpec().pdrPct();

        BossSetup best = null;
        double bestDmg = -1;
        for (int e : equipOpts) {
            for (int h : hyperOpts) {
                for (int a : abilityOpts) {
                    for (int u : unionOpts) {
                        PresetEffects.Effect d = new PresetEffects.Effect(new Contribution(), new double[4]);
                        if (hyAct != null && h != actHyper) d = PresetEffects.plus(d, PresetEffects.minus(PresetEffects.hyper(hyper, h), hyAct));
                        if (abAct != null && a != actAbility) d = PresetEffects.plus(d, PresetEffects.minus(PresetEffects.ability(ability, a), abAct));
                        if (unAct != null && u != actUnion) d = PresetEffects.plus(d, PresetEffects.minus(PresetEffects.union(raider, u), unAct));
                        Map<String, EquippedItem> items = new LinkedHashMap<>(equipItems.get(e));
                        items.put(PRESET_SLOT, EquippedItem.current(PRESET_SLOT, PRESET_SLOT, null, false, d.c()));
                        double dm = 0;
                        for (int i : job.mainStats()) dm += d.nonPct()[i];
                        double ds = 0;
                        for (int i : job.subStats()) ds += d.nonPct()[i];
                        model.rebase(items, dm, ds);
                        double dmg = model.damage(items, 0, pdr, 1.0);
                        boolean isActive = e == actEquip && h == actHyper && a == actAbility && u == actUnion;
                        if (best == null || dmg > bestDmg * (1 + 1e-9) || (isActive && dmg >= bestDmg * (1 - 1e-9))) {
                            Map<String, Integer> chosen = new LinkedHashMap<>();
                            chosen.put("equipment", e);
                            chosen.put("hyper", h);
                            chosen.put("ability", a);
                            chosen.put("union", u);
                            best = new BossSetup(items, dm, ds, chosen, active);
                            bestDmg = Math.max(bestDmg, dmg);
                        }
                    }
                }
            }
        }
        return best;
    }

    private static List<Integer> options(boolean auto, int max, java.util.function.IntPredicate has, int active) {
        List<Integer> out = new ArrayList<>();
        if (auto) {
            for (int p = 1; p <= max; p++) if (has.test(p)) out.add(p);
        }
        if (!out.contains(active)) out.add(active);
        return out;
    }

    private Map<String, EquippedItem> parseItems(JsonNode list, int level) {
        Map<String, EquippedItem> items = new LinkedHashMap<>();
        for (JsonNode it : list) {
            String slot = it.path("item_equipment_slot").asText("");
            String itemName = it.path("item_name").asText("");
            SetCatalog.Keyword k = sets.match(itemName);
            Contribution c = OptionParser.fromApiItem(it, level);
            items.put(slot, EquippedItem.current(slot, itemName, k == null ? null : k.setName(),
                    k != null && k.lucky(), c));
        }
        return items;
    }

    /** 없을 수도 있는 정보(어빌리티·유니온)는 실패해도 넘어가되, 호출 한도 초과는 잘못된 계산을 막기 위해 그대로 올린다. */
    private static JsonNode optional(java.util.function.Supplier<JsonNode> call) {
        try {
            return call.get();
        } catch (ApiException e) {
            if (e.getStatus().value() == 429) throw e;
            return null;
        }
    }

    private double[] nonPctStats(JsonNode symbol, JsonNode hyper) {
        double[] v = new double[4];
        for (JsonNode s : symbol.path("symbol")) {
            v[JobInfo.STR] += OptionParser.num(s, "symbol_str");
            v[JobInfo.DEX] += OptionParser.num(s, "symbol_dex");
            v[JobInfo.INT] += OptionParser.num(s, "symbol_int");
            v[JobInfo.LUK] += OptionParser.num(s, "symbol_luk");
        }
        String preset = hyper.path("use_preset_no").asText("1");
        for (JsonNode h : hyper.path("hyper_stat_preset_" + preset)) {
            String type = h.path("stat_type").asText("");
            int idx = switch (type) {
                case "STR" -> JobInfo.STR;
                case "DEX" -> JobInfo.DEX;
                case "INT" -> JobInfo.INT;
                case "LUK" -> JobInfo.LUK;
                default -> -1;
            };
            if (idx < 0) continue;
            Matcher mt = FIRST_NUMBER.matcher(h.path("stat_increase").asText(""));
            if (mt.find()) v[idx] += Double.parseDouble(mt.group(1));
        }
        return v;
    }

    private void rememberIcons(JsonNode equipment) {
        Map<String, String> m = new LinkedHashMap<>();
        for (String key : List.of("item_equipment", "item_equipment_preset_1", "item_equipment_preset_2",
                "item_equipment_preset_3")) {
            for (JsonNode it : equipment.path(key)) {
                String n = it.path("item_name").asText("");
                String icon = it.path("item_icon").asText("");
                if (!n.isBlank() && !icon.isBlank()) m.put(n, icon);
            }
        }
        try {
            icons.upsertAll(m);
        } catch (RuntimeException ignored) {
            // 아이콘 저장 실패는 조회에 영향 주지 않는다
        }
    }

    private Set<String> masterLabelSlots(JsonNode cash) {
        Set<String> slots = new LinkedHashSet<>();
        for (JsonNode it : cash.path("cash_item_equipment_base")) {
            String label = it.path("cash_item_label").asText("");
            if (label.contains("마스터")) {
                slots.add(it.path("cash_item_equipment_slot").asText(""));
            }
        }
        return slots;
    }
}
