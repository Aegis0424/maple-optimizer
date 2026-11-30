package com.mapleopt.service;

import com.mapleopt.calc.CashLabels;
import com.mapleopt.calc.CharacterModel;
import com.mapleopt.calc.HexaState;
import com.mapleopt.calc.Contribution;
import com.mapleopt.calc.EquippedItem;
import com.mapleopt.calc.JobInfo;
import com.mapleopt.calc.RefSpec;
import com.mapleopt.calc.SetCatalog;
import com.mapleopt.calc.StarforceCalculator;
import com.mapleopt.repo.BossRepository;
import com.mapleopt.repo.IconRepository;
import com.mapleopt.repo.HexaRepository;
import com.mapleopt.repo.ListingRepository;
import com.mapleopt.repo.ListingRepository.Listing;
import com.mapleopt.repo.MiscRepository;
import com.mapleopt.repo.SettingsRepository;
import com.mapleopt.web.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

@Service
public class OptimizerService {

    public record Request(String characterName, Integer presetNo, Integer bossId, String cutType, Integer partySize,
                          boolean includeCash, boolean plusActive, boolean nostar, boolean includeHexa,
                          Integer maxPlans, Integer modeId, Boolean sundayEvent, List<String> partyMembers,
                          Integer hexaPieceCap, List<Selection> selection, Integer selectionHexaSteps) {
    }

    /** 구매 on/off 재계산용: 켠 교체만 (부위, 매물 id). */
    public record Selection(String slot, Long listingId) {
    }

    private record Target(BossRepository.Boss boss, BossMath.Curve curve, double forceFactor, int party,
                          double target, double memberRatio, List<Map<String, Object>> members) {
    }

    private record Candidate(String key, Listing listing, EquippedItem item, List<String> slots, long cost,
                             long extraCost, boolean hexa, long extraNormal) {
    }

    private record Change(String slot, String fromName, Candidate cand) {
    }

    private static final Map<String, Map<String, String>> PATTERNS = new LinkedHashMap<>();
    private static final List<String> TOP3 = List.of("모자", "상의", "하의");
    private static final List<String> BOTTOM4 = List.of("장갑", "망토", "신발", "어깨장식");

    static {
        PATTERNS.put("자유 조합", Map.of());
        PATTERNS.put("3루타 + 4앱솔", pattern("루타비스", "앱솔랩스"));
        PATTERNS.put("3루타 + 4아케인", pattern("루타비스", "아케인셰이드"));
        PATTERNS.put("3루타 + 4에테", pattern("루타비스", "에테르넬"));
        PATTERNS.put("3에테 + 4앱솔", pattern("에테르넬", "앱솔랩스"));
        PATTERNS.put("3에테 + 4아케인", pattern("에테르넬", "아케인셰이드"));
        PATTERNS.put("풀에테", pattern("에테르넬", "에테르넬"));
        PATTERNS.put("하단 4아케인", only(BOTTOM4, "아케인셰이드"));
        PATTERNS.put("하단 4에테", only(BOTTOM4, "에테르넬"));
        PATTERNS.put("상단 3에테", only(TOP3, "에테르넬"));
    }

    static final String DAWN = "여명의 보스";

    /** 장신구 세트 패턴: (이름 키워드, 부위). 2여명이면 귀고리·얼굴장식은 칠흑(커포·루컨)으로 채운다. */
    private record AccSeed(String keyword, String slot) {
    }

    private static final Map<String, List<AccSeed>> ACC_PATTERNS = new LinkedHashMap<>();

    static {
        ACC_PATTERNS.put("", List.of());
        ACC_PATTERNS.put("2여명", List.of(new AccSeed("가디언 엔젤 링", "반지"), new AccSeed("데이브레이크 펜던트", "펜던트"),
                new AccSeed("커맨더 포스 이어링", "귀고리"), new AccSeed("루즈 컨트롤 머신 마크", "얼굴장식")));
        ACC_PATTERNS.put("4여명", List.of(new AccSeed("가디언 엔젤 링", "반지"), new AccSeed("데이브레이크 펜던트", "펜던트"),
                new AccSeed("에스텔라 이어링", "귀고리"), new AccSeed("트와일라이트 마크", "얼굴장식")));
    }

    private static final List<String> RING_SLOTS = List.of("반지1", "반지2", "반지3", "반지4");
    private static final List<String> PENDANT_SLOTS = List.of("펜던트", "펜던트2");

    static int dawnCount(Map<String, EquippedItem> state) {
        int n = 0;
        for (EquippedItem it : state.values()) if (it != null && DAWN.equals(it.setName())) n++;
        return n;
    }

    private static String uniqueKey(EquippedItem it) {
        return it.name().replace("여명의 ", "").trim();
    }

    /** 여명은 2세트 또는 4세트(0도 허용)만, 반지·펜던트는 같은 아이템 중복 장착 불가. */
    static boolean valid(Map<String, EquippedItem> state) {
        int d = dawnCount(state);
        if (d == 1 || d == 3) return false;
        for (List<String> group : List.of(RING_SLOTS, PENDANT_SLOTS)) {
            Set<String> names = new HashSet<>();
            for (String sl : group) {
                EquippedItem it = state.get(sl);
                if (it == null || it.name() == null) continue;
                if (!names.add(uniqueKey(it))) return false;
            }
        }
        return true;
    }

    private static Map<String, String> only(List<String> slots, String set) {
        Map<String, String> m = new LinkedHashMap<>();
        slots.forEach(sl -> m.put(sl, set));
        return m;
    }

    /** 세트 패턴을 채울 매물 고르는 방식: 최저가 / 22성 이상 최저가 / 부위별 최고 성능. */
    private enum Seed { CHEAPEST, STAR22, BEST }

    private static Map<String, String> pattern(String top, String bottom) {
        Map<String, String> m = new LinkedHashMap<>();
        TOP3.forEach(s -> m.put(s, top));
        BOTTOM4.forEach(s -> m.put(s, bottom));
        return m;
    }

    private final CharacterService characters;
    private final BossRepository bosses;
    private final ListingRepository listings;
    private final MiscRepository misc;
    private final SettingsRepository settings;
    private final SetCatalog sets;
    private final BossMath bossMath;
    private final IconRepository icons;

    public OptimizerService(CharacterService characters, BossRepository bosses, ListingRepository listings,
                            MiscRepository misc, SettingsRepository settings, SetCatalog sets, BossMath bossMath,
                            IconRepository icons) {
        this.bossMath = bossMath;
        this.icons = icons;
        this.characters = characters;
        this.bosses = bosses;
        this.listings = listings;
        this.misc = misc;
        this.settings = settings;
        this.sets = sets;
    }

    @SuppressWarnings("unchecked")
    public Map<String, Object> recommend(Request req) {
        if (req.characterName() == null || req.characterName().isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "캐릭터 닉네임을 입력해 주세요.");
        }
        String cut = req.cutType() == null ? "MIN" : req.cutType().trim().toUpperCase();
        Double cutPct = null;
        if (cut.matches("\\d{1,3}")) {
            cutPct = (double) Math.max(10, Math.min(200, Integer.parseInt(cut)));
            cut = String.valueOf(cutPct.intValue());
        }
        // 보스 컷 값은 배율 비율(0.9 = 90%)로 저장돼 있으므로 % 단위 입력을 비율로 바꾼다.
        final Double fixedCut = cutPct == null ? null : cutPct / 100.0;
        BossRepository.Mode mode = null;
        List<BossRepository.Boss> targetBosses = new ArrayList<>();
        int party;
        if (req.modeId() != null) {
            mode = bosses.mode(req.modeId())
                    .orElseThrow(() -> new ApiException(HttpStatus.BAD_REQUEST, "모드를 찾을 수 없습니다."));
            for (String code : mode.bossCodes()) bosses.findByCode(code).ifPresent(targetBosses::add);
            int wanted = req.partySize() == null ? mode.partyOptions().get(0) : req.partySize();
            party = mode.partyOptions().contains(wanted) ? wanted : mode.partyOptions().get(0);
        } else {
            targetBosses.add(bosses.find(req.bossId() == null ? -1 : req.bossId())
                    .orElseThrow(() -> new ApiException(HttpStatus.BAD_REQUEST, "보스를 선택해 주세요.")));
            party = req.partySize() == null ? 1 : Math.max(1, Math.min(6, req.partySize()));
        }
        if (targetBosses.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "모드에 연결된 보스가 없습니다.");
        }
        for (BossRepository.Boss b : targetBosses) {
            if (b.h100() == null || b.h100() <= 0) {
                throw new ApiException(HttpStatus.BAD_REQUEST, b.label() + "은(는) 아직 컷 데이터(배율 100% 환산)가 없습니다.");
            }
        }
        BossRepository.Boss boss = targetBosses.get(0);

        CharacterService.Core core = characters.load(req.characterName(), req.presetNo(), false, req.plusActive());
        CharacterModel model = core.model();
        JobInfo job = core.job();
        RefSpec ref = settings.refSpec();
        int maxPlans = req.maxPlans() == null ? 3 : Math.max(1, Math.min(6, req.maxPlans()));
        List<String> warnings = new ArrayList<>();

        List<String> memberNames = req.partyMembers() == null ? List.of()
                : req.partyMembers().stream().map(String::trim).filter(x -> !x.isBlank()).distinct().limit(5).toList();
        List<CharacterService.Core> members = new ArrayList<>();
        for (String mn : memberNames) {
            try {
                members.add(characters.load(mn, null, false, false));
            } catch (ApiException ex) {
                warnings.add("파티원 " + mn + "을(를) 불러오지 못했습니다: " + ex.getMessage());
            }
        }
        if (!members.isEmpty()) {
            party = 1 + members.size();
            if (mode != null && !mode.partyOptions().contains(party)) {
                warnings.add("이 모드의 기준 인원(" + mode.partyOptions() + "인)과 실제 파티 인원(" + party + "인)이 다릅니다.");
            }
        }

        List<Target> targets = new ArrayList<>();
        for (BossRepository.Boss b : targetBosses) {
            int p = Math.min(party, b.maxParty());
            if (p < party) warnings.add(b.label() + "은(는) 최대 " + b.maxParty() + "인이라 " + p + "인 기준으로 계산했습니다.");
            double memberRatio = 0;
            List<Map<String, Object>> memberInfo = new ArrayList<>();
            BossMath.Curve curve0 = bossMath.curve(b);
            for (int mi = 0; mi < members.size() && mi < p - 1; mi++) {
                CharacterService.Core mc = members.get(mi);
                CharacterModel mm = mc.model();
                double mf = bossMath.force(b, mm.window()).rel();
                double mr = curve0.ratio(mm.damage(mm.baseItems(), 0, b.pdr(), mf), 1);
                memberRatio += mr;
                memberInfo.add(Map.of("name", mc.name(), "job", mc.job().name(), "ratio", pct(mr)));
            }
            double t = fixedCut != null ? fixedCut : switch (cut) {
                case "SAFE" -> b.safeLow();
                case "POSSIBLE" -> b.minHigh();
                default -> b.minLow();
            };
            BossMath.Force f = bossMath.force(b, model.window());
            if (f.factor() < 1) {
                warnings.add(b.label() + ": " + (f.type().equals("ARC") ? "아케인" : "어센틱") + "포스가 부족해 데미지가 "
                        + Math.round(f.factor() * 100) + "%로 줄어듭니다. 포스부터 올리는 것이 먼저입니다.");
            } else if (f.rel() < 1 && f.toMax() != null) {
                warnings.add(b.label() + ": 컷 기준은 포스 최대(×" + f.maxFactor() + ")를 전제로 합니다. 지금은 ×"
                        + Math.round(f.factor() * 100) / 100.0 + "라 최대 대비 " + Math.round(f.rel() * 1000) / 10.0
                        + "%로 계산했습니다. 포스 +" + f.toMax() + "이면 장비 교체 없이 올라갑니다.");
            }
            targets.add(new Target(b, curve0, f.rel(), p, t, memberRatio, memberInfo));
        }
        double targetRatio = targets.get(0).target();
        double targetHigh = fixedCut != null ? fixedCut : switch (cut) {
            case "SAFE" -> boss.safeLow();
            case "POSSIBLE" -> boss.safeLow();
            default -> boss.minHigh();
        };

        if (!job.supported()) {
            warnings.add(job.name() + "은(는) 아직 계산식이 검증되지 않은 직업입니다. 결과는 참고만 해 주세요.");
        }
        if (listings.hasDemo()) {
            warnings.add("데모 시세가 포함되어 있습니다. 실제 시세가 아닙니다.");
        }

        Map<String, EquippedItem> original = model.baseItems();
        Map<String, EquippedItem> base = new LinkedHashMap<>(original);
        long cashKrw = 0;
        if (req.includeCash()) {
            Set<String> newSlots = new LinkedHashSet<>(CashLabels.TARGET_SLOTS);
            int added = 0;
            for (String s : newSlots) if (!core.labelSlots().contains(s)) added++;
            cashKrw = (long) (added * settings.getDouble("masterlabel_piece_cash", 0)
                    + (req.plusActive() ? 0 : settings.getDouble("masterlabel_plus_cash", 40000)));
            base.put(CashLabels.PSEUDO_SLOT, CashLabels.pseudoItem(newSlots, true));
            if (settings.getDouble("masterlabel_piece_cash", 0) <= 0) {
                warnings.add("마스터라벨 1부위 비용이 관리자 설정에 없어 캐시 비용에 플러스 가격만 포함했습니다.");
            }
        }

        Evaluator ev = new Evaluator(model, ref, targets);
        double ratioBefore = ev.primary(original, 1.0);
        double ratioWithCash = ev.primary(base, 1.0);

        List<Candidate> candidates = lockSeedRings(buildCandidates(req, job, core.hexa(), warnings), original);

        if (req.selection() != null) {
            return evaluateSelection(req, base, candidates, core, ev);
        }

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("character", Map.of("name", core.name(), "job", job.name(), "world", core.world(),
                "level", core.level(), "presetNo", core.presetNo()));
        Map<String, Object> bossOut = new LinkedHashMap<>();
        bossOut.put("id", boss.id());
        bossOut.put("name", boss.label());
        bossOut.put("pdr", boss.pdr());
        bossOut.put("demo", boss.demo());
        bossOut.put("icon", boss.iconUrl());
        out.put("boss", bossOut);
        if (mode != null) {
            out.put("mode", Map.of("id", mode.id(), "name", mode.name(), "partyOptions", mode.partyOptions()));
        }
        out.put("targetsBefore", ev.details(original, 1.0));
        out.put("achievementBefore", pct(ev.minNorm(original, 1.0)));
        out.put("hexaFdPct", Math.round((model.hexaMult() - 1) * 1000) / 10.0);
        out.put("hexaSupported", core.hexa().supported());
        out.put("cutType", cut);
        out.put("sundayEvent", Boolean.TRUE.equals(req.sundayEvent()));
        out.put("partyMembers", members.stream().map(CharacterService.Core::name).toList());
        out.put("partySize", party);
        out.put("targetRatio", pct(targetRatio));
        out.put("targetRatioHigh", pct(targetHigh));
        out.put("ratioBefore", pct(ratioBefore));
        out.put("anchored", characters.hasAnchor(core.name()));
        out.put("hwansanBefore", Math.round(bossMath.headline(model.damage(original, 0, (int) ref.pdrPct(), 1.0))));
        out.put("latestWeek", listings.latestWeek().map(Object::toString).orElse(null));
        if (req.includeCash()) {
            out.put("cash", Map.of("krw", cashKrw, "ratioWithCash", pct(ratioWithCash)));
        }

        if (ev.minNorm(base, 1.0) >= 1) {
            out.put("plans", List.of());
            out.put("message", "이미 목표 배율을 넘었습니다. 추가 구매가 필요하지 않습니다.");
            out.put("warnings", warnings);
            return out;
        }
        if (candidates.isEmpty()) {
            warnings.add("이 직업에 맞는 이번 주 매물이 없습니다.");
        }

        double piecePrice = settings.getDouble("sol_erda_piece_price", 6450000);
        List<Map<String, Object>> plans = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        List<Plan> raw = new ArrayList<>();
        int dawnNow = dawnCount(original);
        if (dawnNow == 1 || dawnNow == 3) {
            warnings.add("지금 여명 " + dawnNow + "세트라 세트 효과 단계가 애매합니다. 추천은 2여명 또는 4여명으로 맞춥니다.");
        }
        // 솔 에르다 조각 상한이 있으면: 그만큼 스카우터 추천 순서대로 먼저 투자하고, 나머지는 장비로 채운다.
        Candidate hexaCand = candidates.stream().filter(Candidate::hexa).findFirst().orElse(null);
        int preHexa = 0;
        if (hexaCand != null && req.hexaPieceCap() != null && req.hexaPieceCap() > 0) {
            int used = 0;
            for (HexaRepository.Step st : core.hexa().remaining()) {
                if (used + st.pieces() > req.hexaPieceCap()) break;
                used += st.pieces();
                preHexa++;
            }
            candidates = candidates.stream().filter(c -> !c.hexa()).toList();
            if (preHexa == 0) warnings.add("솔 에르다 조각 " + req.hexaPieceCap() + "개로는 다음 헥사 단계를 올릴 수 없어 장비만 계산했습니다.");
        }
        for (Map.Entry<String, Map<String, String>> p : PATTERNS.entrySet())
        for (Map.Entry<String, List<AccSeed>> a : ACC_PATTERNS.entrySet())
        for (Seed seed : p.getValue().isEmpty() && a.getValue().isEmpty() ? List.of(Seed.CHEAPEST) : List.of(Seed.values())) {
            String name = a.getKey().isEmpty() ? p.getKey()
                    : (p.getValue().isEmpty() ? a.getKey() : p.getKey() + " · " + a.getKey());
            Plan plan = seedPattern(name, p.getValue(), base, candidates, core.hexa().remaining(), piecePrice, seed, ev);
            if (plan == null) continue;
            for (int h = 0; h < preHexa; h++) plan.apply("HEXA", hexaCand);
            if (!seedAcc(plan, a.getValue(), candidates, seed, ev)) continue;
            greedy(plan, candidates, ev);
            prune(plan, ev);
            greedy(plan, candidates, ev);
            prune(plan, ev);
            String sig = plan.signature();
            if (plan.changes.isEmpty() && plan.hexaIdx == 0) continue;
            if (!valid(plan.state)) continue;
            if (!seen.add(sig)) continue;
            raw.add(plan);
        }

        // 상위 조합은 장신구 세트 구성(칠흑 n셋 × 여명 0/2/4셋 × 마이스터 등)을 전부 나열해 다시 고른다.
        raw.sort(planOrder(ev));
        seen.clear();
        for (int i = 0; i < raw.size(); i++) {
            Plan plan = raw.get(i);
            if (i < SET_REFINE_TOP) {
                if (optimizeSets(plan, candidates, ev)) {
                    prune(plan, ev);
                    greedy(plan, candidates, ev);
                    prune(plan, ev);
                }
            }
            if (plan.changes.isEmpty() && plan.hexaIdx == 0) continue;
            if (!valid(plan.state) || !seen.add(plan.signature())) continue;
            plans.add(plan.toMap(ev, model, ref, bossMath, core.world()));
        }

        plans.sort(Comparator
                .comparing((Map<String, Object> m) -> !(Boolean) m.get("reached"))
                .thenComparing(m -> (Boolean) m.get("reached") ? (Long) m.get("totalCost") : 0L)
                .thenComparing(m -> -(Double) m.get("achievement")));
        List<Map<String, Object>> shown = plans.size() > maxPlans ? plans.subList(0, maxPlans) : plans;
        attachIcons(shown);
        attachDetails(shown);
        out.put("plans", shown);
        List<Map<String, Object>> value = valueRanking(base, candidates, ev, model, core, req.includeHexa(), piecePrice);
        attachIcons(List.of(Map.of("changes", value.stream().flatMap(v -> ((List<Map<String, Object>>) v.get("changes")).stream()).toList())));
        out.put("valueCards", value);
        Map<String, com.fasterxml.jackson.databind.JsonNode> rawItems = characters.rawItems(core);
        Map<String, Object> currentItems = new LinkedHashMap<>();
        for (Map<String, Object> pm : shown) {
            for (Map<String, Object> ch : (List<Map<String, Object>>) pm.get("changes")) {
                String sl = String.valueOf(ch.get("slot"));
                EquippedItem o = original.get(sl);
                if (rawItems.containsKey(sl) && !currentItems.containsKey(sl)) {
                    Map<String, Object> it = new LinkedHashMap<>();
                    it.put("slot", sl);
                    it.put("setName", o == null ? null : o.setName());
                    it.put("lucky", o != null && o.lucky());
                    it.put("raw", rawItems.get(sl));
                    currentItems.put(sl, it);
                }
            }
        }
        out.put("currentItems", currentItems);
        if (plans.stream().noneMatch(m -> (Boolean) m.get("reached"))) {
            out.put("message", "현재 매물로는 목표 배율에 닿지 않습니다. 가장 가까운 조합을 보여줍니다.");
        }
        out.put("warnings", warnings);
        return out;
    }

    /** 켠 교체만 적용했을 때의 배율. 넥슨 API는 캐시만 쓴다. */
    private Map<String, Object> evaluateSelection(Request req, Map<String, EquippedItem> base, List<Candidate> cands,
                                                  CharacterService.Core core, Evaluator ev) {
        Map<String, EquippedItem> state = new LinkedHashMap<>(base);
        Map<String, Candidate> byKey = new HashMap<>();
        for (Candidate c : cands) byKey.put(c.key(), c);
        for (Selection sel : req.selection()) {
            if (sel == null || sel.listingId() == null || sel.slot() == null) continue;
            Candidate c = byKey.get("L" + sel.listingId());
            if (c != null) state.put(sel.slot(), c.item());
        }
        double fd = 1.0;
        int steps = req.selectionHexaSteps() == null ? 0 : Math.max(0, req.selectionHexaSteps());
        List<HexaRepository.Step> q = core.hexa().remaining();
        for (int i = 0; i < steps && i < q.size(); i++) fd *= 1 + q.get(i).fdPct() / 100.0;
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("ratio", pct(ev.primary(state, fd)));
        out.put("achievement", pct(ev.minNorm(state, fd)));
        out.put("reached", ev.minNorm(state, fd) >= 1);
        out.put("targets", ev.details(state, fd));
        out.put("valid", valid(state));
        return out;
    }

    private static final int VALUE_CARDS = 4;

    /** 가성비 순위: 지금 장비에서 한 번에 할 수 있는 교체 묶음(단일 교체, 세트 2부위, 헥사 묶음)의 1억당 배율 상승. */
    private List<Map<String, Object>> valueRanking(Map<String, EquippedItem> base, List<Candidate> cands, Evaluator ev,
                                                   CharacterModel model, CharacterService.Core core, boolean includeHexa,
                                                   double piecePrice) {
        record Opt(String kind, String title, String detail, long cost, double gain, List<String[]> changes,
                   List<Candidate> cs, int hexa, Set<String> slots) {
        }
        double before = ev.primary(base, 1.0);
        List<Opt> opts = new ArrayList<>();
        Map<String, List<Move>> perSlot = new HashMap<>();
        Map<String, Opt> bestSingle = new HashMap<>();
        for (Candidate c : cands) {
            if (c.hexa()) continue;
            for (String sl : c.slots()) {
                Map<String, EquippedItem> t = new LinkedHashMap<>(base);
                t.put(sl, c.item());
                double sc = ev.score(t, 1.0);
                if (isSetAcc(c) && SET_ACC_SLOTS.contains(sl)) perSlot.computeIfAbsent(sl, k -> new ArrayList<>()).add(new Move(sl, c, sc));
                if (!valid(t)) continue;
                double g = ev.primary(t, 1.0) - before;
                if (g <= 1e-6) continue;
                Opt o = new Opt("item", sl + " 교체", c.item().name() + (c.listing().starforce() > 0 ? " ★" + c.listing().starforce() : ""),
                        c.cost(), g, List.<String[]>of(new String[]{sl, String.valueOf(c.listing().id())}), List.of(c), 0, Set.of(sl));
                Opt cur = bestSingle.get(sl);
                if (cur == null || o.gain() / o.cost() > cur.gain() / cur.cost()) bestSingle.put(sl, o);
            }
        }
        opts.addAll(bestSingle.values());

        Map<String, Integer> setsBefore = model.setCounts(base);
        List<Move> moves = new ArrayList<>();
        for (List<Move> l : perSlot.values()) {
            l.sort((a, b) -> Double.compare(b.score(), a.score()));
            moves.addAll(l.subList(0, Math.min(PAIR_TOP_PER_SLOT, l.size())));
        }
        Opt bestPair = null;
        for (int i = 0; i < moves.size(); i++) {
            for (int j = i + 1; j < moves.size(); j++) {
                Move a = moves.get(i), b = moves.get(j);
                if (a.slot().equals(b.slot()) || a.cand().key().equals(b.cand().key())) continue;
                Map<String, EquippedItem> t = new LinkedHashMap<>(base);
                t.put(a.slot(), a.cand().item());
                t.put(b.slot(), b.cand().item());
                if (!valid(t)) continue;
                double g = ev.primary(t, 1.0) - before;
                long cost = a.cand().cost() + b.cand().cost();
                if (g <= 1e-6) continue;
                Map<String, Integer> after = model.setCounts(t);
                List<String> diff = new ArrayList<>();
                for (String set : List.of(DAWN, "칠흑의 보스")) {
                    int x = setsBefore.getOrDefault(set, 0), y = after.getOrDefault(set, 0);
                    if (x != y) diff.add((set.equals(DAWN) ? "여명 " : "칠흑 ") + x + " → " + y + "세트");
                }
                if (diff.isEmpty()) continue;
                Opt o = new Opt("set", String.join(" · ", diff), a.cand().item().name() + " + " + b.cand().item().name(), cost, g,
                        List.of(new String[]{a.slot(), String.valueOf(a.cand().listing().id())},
                                new String[]{b.slot(), String.valueOf(b.cand().listing().id())}),
                        List.of(a.cand(), b.cand()), 0, Set.of(a.slot(), b.slot()));
                if (bestPair == null || o.gain() / o.cost() > bestPair.gain() / bestPair.cost()) bestPair = o;
            }
        }
        if (bestPair != null) opts.add(bestPair);

        if (includeHexa && core.hexa().supported()) {
            List<HexaRepository.Step> q = core.hexa().remaining();
            for (int capPieces : new int[]{1500, 4000}) {
                double fd = 1;
                int pieces = 0, n = 0;
                for (HexaRepository.Step st : q) {
                    if (n > 0 && pieces + st.pieces() > capPieces) break;
                    pieces += st.pieces();
                    fd *= 1 + st.fdPct() / 100.0;
                    n++;
                }
                if (n == 0) continue;
                double g = ev.primary(base, fd) - before;
                long cost = Math.round(pieces * piecePrice);
                if (g > 1e-6) {
                    opts.add(new Opt("hexa", "헥사 " + n + "단계", "솔 에르다 조각 " + pieces + "개 · 최종뎀 +"
                            + Math.round((fd - 1) * 1000) / 10.0 + "%", cost, g, List.of(), List.of(), n, Set.of("HEXA")));
                }
            }
        }

        opts.sort((a, b) -> Double.compare(b.gain() / b.cost(), a.gain() / a.cost()));
        List<Map<String, Object>> out = new ArrayList<>();
        Set<String> usedSlots = new HashSet<>();
        for (Opt o : opts) {
            if (out.size() >= VALUE_CARDS) break;
            if (o.slots().stream().anyMatch(usedSlots::contains)) continue;
            usedSlots.addAll(o.slots());
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("kind", o.kind());
            m.put("title", o.title());
            m.put("detail", o.detail());
            m.put("cost", o.cost());
            m.put("gainPct", pct(o.gain()));
            m.put("perEok", Math.round(o.gain() * 100 / (o.cost() / 1e8) * 1000) / 1000.0);
            List<Map<String, Object>> ch = new ArrayList<>();
            for (int i = 0; i < o.changes().size(); i++) {
                Map<String, Object> r = new LinkedHashMap<>();
                r.put("slot", o.changes().get(i)[0]);
                r.put("listingId", Long.parseLong(o.changes().get(i)[1]));
                r.put("to", o.cs().get(i).item().name());
                EquippedItem from = base.get(o.changes().get(i)[0]);
                r.put("from", from == null ? "" : from.name());
                ch.add(r);
            }
            m.put("changes", ch);
            m.put("hexaSteps", o.hexa());
            out.add(m);
        }
        return out;
    }

    @SuppressWarnings("unchecked")
    private void attachDetails(List<Map<String, Object>> plans) {
        Set<Long> ids = new HashSet<>();
        for (Map<String, Object> p : plans) {
            for (Map<String, Object> ch : (List<Map<String, Object>>) p.get("changes")) {
                if (ch.get("listingId") instanceof Long id) ids.add(id);
            }
        }
        Map<Long, String> found = listings.details(ids);
        for (Map<String, Object> p : plans) {
            for (Map<String, Object> ch : (List<Map<String, Object>>) p.get("changes")) {
                String d = found.get(ch.get("listingId"));
                if (d != null) ch.put("detail", d);
            }
        }
    }

    @SuppressWarnings("unchecked")
    private void attachIcons(List<Map<String, Object>> plans) {
        Set<String> names = new HashSet<>();
        for (Map<String, Object> p : plans) {
            for (Map<String, Object> ch : (List<Map<String, Object>>) p.get("changes")) {
                names.add(String.valueOf(ch.get("from")));
                names.add(String.valueOf(ch.get("to")));
            }
        }
        Map<String, String> found = icons.lookup(names);
        for (Map<String, Object> p : plans) {
            for (Map<String, Object> ch : (List<Map<String, Object>>) p.get("changes")) {
                ch.put("fromIcon", found.get(String.valueOf(ch.get("from"))));
                ch.put("toIcon", found.get(String.valueOf(ch.get("to"))));
            }
        }
    }

    /** 특수 스킬 시드링은 보스 세팅의 기본으로 두고 절대 교체하지 않는다. */
    static final List<String> LOCKED_RINGS = List.of("리스트레인트 링", "컨티뉴어스 링");

    private static List<Candidate> lockSeedRings(List<Candidate> cands, Map<String, EquippedItem> items) {
        Set<String> locked = new HashSet<>();
        items.forEach((slot, it) -> {
            if (it != null && it.name() != null && LOCKED_RINGS.stream().anyMatch(it.name()::contains)) locked.add(slot);
        });
        if (locked.isEmpty()) return cands;
        List<Candidate> out = new ArrayList<>();
        for (Candidate c : cands) {
            if (c.hexa()) {
                out.add(c);
                continue;
            }
            List<String> slots = c.slots().stream().filter(sl -> !locked.contains(sl)).toList();
            if (slots.isEmpty()) continue;
            out.add(new Candidate(c.key(), c.listing(), c.item(), slots, c.cost(), c.extraCost(), c.hexa(), c.extraNormal()));
        }
        return out;
    }

    private List<Candidate> buildCandidates(Request req, JobInfo job, HexaState hexa, List<String> warnings) {
        List<Candidate> list = new ArrayList<>();
        Map<Integer, StarforceCalculator.Rate> rates = req.nostar() ? misc.starforceRates() : Map.of();
        int targetStar = (int) settings.getDouble("nostar_target_star", 22);
        boolean nostarWarned = false;
        boolean sunday = Boolean.TRUE.equals(req.sundayEvent());

        for (Listing l : listings.latest()) {
            if (l.setName() != null && l.setName().contains("광휘")) continue; // 광휘는 알림 전용, 추천에서 제외
            if (!"공용".equals(l.jobGroup()) && !job.group().equals(l.jobGroup())) continue;
            if (l.scissors() < 1) continue;
            long extra = 0;
            long extraNormal = 0;
            if (l.nostar()) {
                if (!req.nostar()) continue;
                if (!"아케인셰이드".equals(l.setName()) && !"에테르넬".equals(l.setName())) continue;
                int itemLevel = "에테르넬".equals(l.setName()) ? 250 : 200;
                Double sfNormal = StarforceCalculator.expectedCost(rates, l.starforce(), targetStar, itemLevel, l.price());
                Double sf = sunday ? StarforceCalculator.expectedCost(rates, l.starforce(), targetStar, itemLevel,
                        l.price(), sundayEvent()) : sfNormal;
                if (sf == null) {
                    if (!nostarWarned) {
                        warnings.add("스타포스 확률표가 관리자 화면에 입력되지 않아 노스타 매물을 제외했습니다.");
                        nostarWarned = true;
                    }
                    continue;
                }
                extra = Math.round(sf + settings.getDouble("nostar_extra_" + l.setName(), 0));
                extraNormal = Math.round(sfNormal + settings.getDouble("nostar_extra_" + l.setName(), 0));
            }
            SetCatalog.Keyword k = sets.match(l.itemName());
            String setName = l.setName() != null && !l.setName().isBlank() ? l.setName() : (k == null ? null : k.setName());
            boolean lucky = k != null && k.lucky();
            EquippedItem item = new EquippedItem(l.slot(), l.itemName(), setName, lucky, contribution(l), l.id());
            list.add(new Candidate("L" + l.id(), l, item, targetSlots(l.slot()), Math.max(1, l.price() + extra), extra,
                    false, extraNormal));
        }

        if (req.includeHexa()) {
            if (!hexa.supported()) {
                warnings.add(job.name() + "의 헥사 강화 단계표가 없어 헥사 투자를 제외했습니다.");
            } else if (hexa.remaining().isEmpty()) {
                warnings.add("헥사 스킬을 모두 강화해 추가 헥사 투자가 없습니다.");
            } else {
                list.add(new Candidate("HEXA", null, null, List.of("HEXA"), 1, 0, true, 0));
            }
        }
        return list;
    }

    private StarforceCalculator.Event sundayEvent() {
        java.util.Set<Integer> sure = new java.util.HashSet<>();
        for (String x : settings.get("sunday_guaranteed_stars", "").split(",")) {
            try {
                if (!x.isBlank()) sure.add(Integer.parseInt(x.trim()));
            } catch (NumberFormatException ignored) {
                // 잘못된 값은 무시
            }
        }
        return new StarforceCalculator.Event(settings.getDouble("sunday_cost_mult", 0.7),
                settings.getDouble("sunday_destroy_mult", 0.7), (int) settings.getDouble("sunday_destroy_max_star", 21),
                settings.getDouble("sunday_recovery_mult", 0.8), sure);
    }

    private static Contribution contribution(Listing l) {
        Contribution c = new Contribution();
        c.flat[JobInfo.STR] = l.strFlat();
        c.flat[JobInfo.DEX] = l.dexFlat();
        c.flat[JobInfo.INT] = l.intFlat();
        c.flat[JobInfo.LUK] = l.lukFlat();
        c.pct[JobInfo.STR] = l.strPct();
        c.pct[JobInfo.DEX] = l.dexPct();
        c.pct[JobInfo.INT] = l.intPct();
        c.pct[JobInfo.LUK] = l.lukPct();
        c.allPct = l.allPct();
        c.atk = l.atk();
        c.matk = l.matk();
        c.atkPct = l.atkPct();
        c.matkPct = l.matkPct();
        c.boss = l.boss();
        c.dmg = l.dmg();
        c.cd = l.cd();
        if (l.ied() > 0) c.ied.add(l.ied());
        return c;
    }

    private static List<String> targetSlots(String slot) {
        return switch (slot) {
            case "반지" -> List.of("반지1", "반지2", "반지3", "반지4");
            case "펜던트" -> List.of("펜던트", "펜던트2");
            default -> List.of(slot);
        };
    }

    private Plan seedPattern(String name, Map<String, String> pattern, Map<String, EquippedItem> base, List<Candidate> cands,
                             List<HexaRepository.Step> hexaQueue, double piecePrice, Seed seed, Evaluator ev) {
        String label = switch (seed) {
            case CHEAPEST -> name;
            case STAR22 -> name + " (22성)";
            case BEST -> name + " (최고 성능)";
        };
        Plan plan = new Plan(label, base, hexaQueue, piecePrice);
        for (Map.Entry<String, String> e : pattern.entrySet()) {
            String slot = e.getKey();
            String set = e.getValue();
            Candidate best = null;
            double bestScore = Double.NEGATIVE_INFINITY;
            for (Candidate c : cands) {
                if (c.hexa() || plan.used.contains(c.key())) continue;
                if (!set.equals(c.item().setName()) || !c.slots().contains(slot)) continue;
                if (seed == Seed.STAR22 && (c.listing() == null || c.listing().starforce() < 22)) continue;
                if (seed == Seed.BEST) {
                    Map<String, EquippedItem> trial = new LinkedHashMap<>(plan.state);
                    trial.put(slot, c.item());
                    double sc = ev.score(trial, plan.extraFd());
                    if (sc > bestScore) {
                        bestScore = sc;
                        best = c;
                    }
                } else if (best == null || c.cost() < best.cost()) {
                    best = c;
                }
            }
            EquippedItem cur = plan.state.get(slot);
            if (best == null) {
                if (cur != null && set.equals(cur.setName())) continue;
                return null;
            }
            plan.apply(slot, best);
        }
        return plan;
    }

    /** 장신구 세트 패턴 채우기. 이미 같은 아이템을 끼고 있으면 그 부위는 그대로 둔다. */
    private boolean seedAcc(Plan plan, List<AccSeed> specs, List<Candidate> cands, Seed seed, Evaluator ev) {
        if (specs.isEmpty()) return true;
        Set<String> taken = new HashSet<>();
        for (AccSeed spec : specs) {
            List<String> group = switch (spec.slot()) {
                case "반지" -> RING_SLOTS;
                case "펜던트" -> PENDANT_SLOTS;
                default -> List.of(spec.slot());
            };
            String have = null;
            for (String sl : group) {
                EquippedItem it = plan.state.get(sl);
                if (it != null && it.name() != null && it.name().contains(spec.keyword()) && !taken.contains(sl)) {
                    have = sl;
                    break;
                }
            }
            if (have != null) {
                taken.add(have);
                continue;
            }
            Candidate best = null;
            String bestSlot = null;
            double bestScore = Double.NEGATIVE_INFINITY;
            for (Candidate c : cands) {
                if (c.hexa() || plan.used.contains(c.key()) || !c.item().name().contains(spec.keyword())) continue;
                if (seed == Seed.STAR22 && c.listing().starforce() < 22) continue;
                for (String sl : c.slots()) {
                    if (!group.contains(sl) || taken.contains(sl)) continue;
                    Map<String, EquippedItem> trial = new LinkedHashMap<>(plan.state);
                    trial.put(sl, c.item());
                    double sc = ev.score(trial, plan.extraFd());
                    boolean better = switch (seed) {
                        case BEST -> sc > bestScore;
                        default -> best == null || c.cost() < best.cost() || (c.cost() == best.cost() && sc > bestScore);
                    };
                    if (better) {
                        best = c;
                        bestSlot = sl;
                        bestScore = sc;
                    }
                }
            }
            if (best == null) return false;
            taken.add(bestSlot);
            plan.apply(bestSlot, best);
        }
        return valid(plan.state);
    }

    /**
     * 되돌려도 점수가 떨어지지 않는 교체(다운그레이드·의미 없는 교체)를 뺀다.
     * 세트 패턴은 세트 매물을 먼저 끼워 보고 시작하므로, 지금 장비보다 약한 매물이 남지 않게 마지막에 거른다.
     */
    private void prune(Plan plan, Evaluator ev) {
        boolean changed = true;
        while (changed) {
            changed = false;
            double cur = ev.score(plan.state, plan.extraFd());
            double curMin = ev.minNorm(plan.state, plan.extraFd());
            for (Change ch : new ArrayList<>(plan.changes)) {
                Map<String, EquippedItem> trial = plan.reverted(ch);
                if (valid(plan.state) && !valid(trial)) continue;
                if (ev.score(trial, plan.extraFd()) >= cur - 1e-12 && ev.minNorm(trial, plan.extraFd()) >= curMin - 1e-12) {
                    plan.revert(ch);
                    changed = true;
                    break;
                }
            }
            if (changed) continue;
            // 세트 장신구는 두 부위를 같이 되돌려 본다 (예: 여명 2개 → 원래 칠흑 2개).
            List<Change> acc = plan.changes.stream().filter(ch -> SET_ACC_SLOTS.contains(ch.slot())).toList();
            outer:
            for (int i = 0; i < acc.size(); i++) {
                for (int j = i + 1; j < acc.size(); j++) {
                    Map<String, EquippedItem> trial = plan.reverted(acc.get(i));
                    EquippedItem o = plan.start.get(acc.get(j).slot());
                    if (o == null) trial.remove(acc.get(j).slot());
                    else trial.put(acc.get(j).slot(), o);
                    if (valid(plan.state) && !valid(trial)) continue;
                    if (ev.score(trial, plan.extraFd()) >= cur - 1e-12 && ev.minNorm(trial, plan.extraFd()) >= curMin - 1e-12) {
                        plan.revert(acc.get(i));
                        plan.revert(acc.get(j));
                        changed = true;
                        break outer;
                    }
                }
            }
        }
    }

    private static final int SET_REFINE_TOP = 5;
    private static final int SET_LEAF_CAP = 60_000;
    private static final int SET_SHORTLIST = 12;

    private long planCost(Plan p) {
        return p.changes.stream().mapToLong(ch -> ch.cand().cost()).sum() + p.hexaCost;
    }

    private Comparator<Plan> planOrder(Evaluator ev) {
        return Comparator
                .comparing((Plan p) -> ev.minNorm(p.state, p.extraFd()) < 1 - 1e-9)
                .thenComparing(p -> ev.minNorm(p.state, p.extraFd()) >= 1 - 1e-9 ? planCost(p) : 0L)
                .thenComparing(p -> -ev.score(p.state, p.extraFd()));
    }

    /** 세트 구성 평가 결과. picks: 부위별 선택(null = 원래 장비 유지). */
    private record SetConf(Candidate[] picks, double score, boolean reached, long cost) {
    }

    private static boolean better(SetConf a, SetConf b) {
        if (b == null) return true;
        if (a.reached() != b.reached()) return a.reached();
        if (a.reached()) return a.cost() < b.cost() || (a.cost() == b.cost() && a.score() > b.score() + 1e-12);
        if (Math.abs(a.score() - b.score()) > 1e-12) return a.score() > b.score();
        return a.cost() < b.cost();
    }

    /**
     * 장신구 세트 최적화. 부위마다 "원래 장비 유지 / 끼울 수 있는 장신구 종류"를 모두 나열해
     * 칠흑·여명(2/4셋)·마이스터 등 가능한 세트 구성을 전부 평가한다(구성별로 가장 싼 단계).
     * 상위 구성은 같은 템 안에서 단계(18성 → 22성 → 쌍레)를 올려 보고, 지금 조합보다 나으면 바꾼다.
     */
    private boolean optimizeSets(Plan plan, List<Candidate> cands, Evaluator ev) {
        List<String> slots = new ArrayList<>();
        Map<String, Map<String, List<Candidate>>> bySlot = new LinkedHashMap<>();
        for (Candidate c : cands) {
            if (c.hexa() || c.listing() == null) continue;
            for (String sl : c.slots()) {
                if (!SET_ACC_SLOTS.contains(sl)) continue;
                bySlot.computeIfAbsent(sl, k -> new LinkedHashMap<>())
                        .computeIfAbsent(uniqueKey(c.item()), k -> new ArrayList<>()).add(c);
            }
        }
        for (String sl : SET_ACC_SLOTS) if (bySlot.containsKey(sl)) slots.add(sl);
        if (slots.isEmpty()) return false;
        slots.sort(Comparator.comparing(sl -> List.of("귀고리", "얼굴장식", "눈장식", "반지1", "반지2", "반지3", "반지4",
                "펜던트", "펜던트2", "벨트", "기계 심장", "엠블렘", "포켓 아이템").indexOf(sl)));
        for (Map<String, List<Candidate>> m : bySlot.values()) {
            for (List<Candidate> l : m.values()) l.sort(Comparator.comparingLong(Candidate::cost));
        }

        // 부위 밖 상태: 지금 계획에서 장신구 부위만 원래 장비로 되돌린 것
        Map<String, EquippedItem> baseState = new LinkedHashMap<>(plan.state);
        for (String sl : slots) {
            EquippedItem o = plan.start.get(sl);
            if (o == null) baseState.remove(sl);
            else baseState.put(sl, o);
        }
        double fd = plan.extraFd();

        // 1) 구성 나열 (가장 싼 단계). 반지·펜던트는 묶음으로: 넣을 템 종류 조합을 고르고, 원래 장비 중 약한 칸부터 바꾼다.
        List<List<Candidate[]>> units = new ArrayList<>();
        Set<String> grouped = new HashSet<>();
        for (List<String> group : List.of(RING_SLOTS, PENDANT_SLOTS)) {
            List<String> gs = group.stream().filter(slots::contains).toList();
            if (gs.isEmpty()) continue;
            grouped.addAll(gs);
            List<String> weak = new ArrayList<>(gs);
            double full = ev.score(baseState, fd);
            Map<String, Double> drop = new HashMap<>();
            for (String sl : gs) {
                Map<String, EquippedItem> t = new LinkedHashMap<>(baseState);
                t.remove(sl);
                drop.put(sl, full - ev.score(t, fd));
            }
            weak.sort(Comparator.comparingDouble(drop::get));
            Map<String, Candidate> cheapest = new LinkedHashMap<>();
            for (String sl : gs) {
                bySlot.get(sl).forEach((k, l) -> cheapest.putIfAbsent(k, l.get(0)));
            }
            List<Candidate> kinds = new ArrayList<>(cheapest.values());
            List<Candidate[]> opts = new ArrayList<>();
            int n = kinds.size();
            for (int mask = 0; mask < (1 << n); mask++) {
                if (Integer.bitCount(mask) > weak.size()) continue;
                Candidate[] arr = new Candidate[slots.size()];
                int w = 0;
                for (int b = 0; b < n; b++) {
                    if ((mask & (1 << b)) == 0) continue;
                    arr[slots.indexOf(weak.get(w++))] = kinds.get(b);
                }
                opts.add(arr);
            }
            units.add(opts);
        }
        for (String sl : slots) {
            if (grouped.contains(sl)) continue;
            List<Candidate[]> opts = new ArrayList<>();
            opts.add(new Candidate[slots.size()]);
            EquippedItem keep = baseState.get(sl);
            for (Map.Entry<String, List<Candidate>> e : bySlot.get(sl).entrySet()) {
                if (keep != null && keep.name() != null && uniqueKey(keep).equals(e.getKey())) continue;
                Candidate[] arr = new Candidate[slots.size()];
                arr[slots.indexOf(sl)] = e.getValue().get(0);
                opts.add(arr);
            }
            units.add(opts);
        }
        List<SetConf> leaves = new ArrayList<>();
        Candidate[] cur = new Candidate[slots.size()];
        int[] count = {0};
        enumerate(0, units, slots, baseState, cur, leaves, ev, fd, count);
        if (leaves.isEmpty()) return false;

        // 2) 후보 추리기: 달성한 것 중 싼 순, 점수 순, 비용 대비 점수 순
        double baseScore = ev.score(baseState, fd);
        Set<SetConf> pick = new LinkedHashSet<>();
        leaves.stream().filter(SetConf::reached).sorted(Comparator.comparingLong(SetConf::cost))
                .limit(SET_SHORTLIST).forEach(pick::add);
        leaves.stream().sorted(Comparator.comparingDouble(c -> -c.score())).limit(SET_SHORTLIST).forEach(pick::add);
        leaves.stream().filter(c -> c.cost() > 0)
                .sorted(Comparator.comparingDouble(c -> -(c.score() - baseScore) / c.cost()))
                .limit(SET_SHORTLIST).forEach(pick::add);

        // 3) 같은 템 안에서 단계 올리기
        SetConf best = null;
        for (SetConf sc : pick) {
            SetConf up = tierUp(sc, slots, bySlot, baseState, ev, fd);
            if (better(up, best)) best = up;
        }

        // 지금 계획의 장신구 구성
        Candidate[] now = new Candidate[slots.size()];
        long nowCost = 0;
        for (int i = 0; i < slots.size(); i++) {
            for (Change ch : plan.changes) {
                if (ch.slot().equals(slots.get(i))) {
                    now[i] = ch.cand();
                    nowCost += ch.cand().cost();
                }
            }
        }
        SetConf current = new SetConf(now, ev.score(plan.state, fd), ev.minNorm(plan.state, fd) >= 1, nowCost);
        if (best == null || !better(best, current)) return false;

        for (int i = 0; i < slots.size(); i++) {
            String sl = slots.get(i);
            Candidate c = best.picks()[i];
            Change existing = plan.changes.stream().filter(ch -> ch.slot().equals(sl)).findFirst().orElse(null);
            if (c == null) {
                if (existing != null) plan.revert(existing);
            } else if (existing == null || existing.cand() != c) {
                if (existing != null) plan.revert(existing);
                plan.apply(sl, c);
            }
        }
        return true;
    }

    private void enumerate(int u, List<List<Candidate[]>> units, List<String> slots, Map<String, EquippedItem> base,
                           Candidate[] cur, List<SetConf> out, Evaluator ev, double fd, int[] count) {
        if (count[0] >= SET_LEAF_CAP) return;
        if (u == units.size()) {
            count[0]++;
            Map<String, EquippedItem> state = new LinkedHashMap<>(base);
            long cost = 0;
            for (int i = 0; i < cur.length; i++) {
                if (cur[i] == null) continue;
                state.put(slots.get(i), cur[i].item());
                cost += cur[i].cost();
            }
            if (!valid(state)) return;
            out.add(new SetConf(cur.clone(), ev.score(state, fd), ev.minNorm(state, fd) >= 1, cost));
            return;
        }
        for (Candidate[] opt : units.get(u)) {
            List<Integer> set = new ArrayList<>();
            for (int i = 0; i < opt.length; i++) {
                if (opt[i] != null) {
                    cur[i] = opt[i];
                    set.add(i);
                }
            }
            enumerate(u + 1, units, slots, base, cur, out, ev, fd, count);
            for (int i : set) cur[i] = null;
        }
    }

    /** 세트 구성은 그대로 두고, 같은 템의 더 높은 단계(원래 장비 유지 부위는 같은 템 상위 매물)로 올린다. */
    private SetConf tierUp(SetConf start, List<String> slots, Map<String, Map<String, List<Candidate>>> bySlot,
                           Map<String, EquippedItem> baseState, Evaluator ev, double fd) {
        Candidate[] picks = start.picks().clone();
        Map<String, EquippedItem> state = new LinkedHashMap<>(baseState);
        for (int i = 0; i < slots.size(); i++) if (picks[i] != null) state.put(slots.get(i), picks[i].item());
        long cost = start.cost();
        double score = start.score();
        for (int iter = 0; iter < 40 && ev.minNorm(state, fd) < 1; iter++) {
            int bi = -1;
            Candidate bc = null;
            double bestEff = 0;
            for (int i = 0; i < slots.size(); i++) {
                String sl = slots.get(i);
                EquippedItem now = state.get(sl);
                if (now == null || now.name() == null) continue;
                List<Candidate> same = bySlot.get(sl).get(uniqueKey(now));
                if (same == null) continue;
                long nowCost = picks[i] == null ? 0 : picks[i].cost();
                for (Candidate c : same) {
                    if (c == picks[i] || c.cost() <= nowCost) continue;
                    Map<String, EquippedItem> trial = new LinkedHashMap<>(state);
                    trial.put(sl, c.item());
                    double gain = ev.score(trial, fd) - score;
                    double eff = gain / (c.cost() - nowCost);
                    if (gain > 1e-9 && eff > bestEff) {
                        bestEff = eff;
                        bi = i;
                        bc = c;
                    }
                }
            }
            if (bc == null) break;
            cost += bc.cost() - (picks[bi] == null ? 0 : picks[bi].cost());
            picks[bi] = bc;
            state.put(slots.get(bi), bc.item());
            score = ev.score(state, fd);
        }
        return new SetConf(picks, score, ev.minNorm(state, fd) >= 1, cost);
    }

    /** 세트 효과가 걸린 장신구 부위: 두 부위 동시 교체 후보를 찾는 범위. */
    private static final Set<String> SET_ACC_SLOTS = Set.of("귀고리", "얼굴장식", "눈장식", "반지1", "반지2", "반지3", "반지4",
            "펜던트", "펜던트2", "벨트", "기계 심장", "엠블렘", "포켓 아이템");
    private static final int PAIR_TOP_PER_SLOT = 4;

    private record Move(String slot, Candidate cand, double score) {
    }

    private static boolean isSetAcc(Candidate c) {
        String set = c.listing() == null ? null : c.listing().setName();
        return set != null && (set.equals(DAWN) || set.startsWith("칠흑"));
    }

    private void greedy(Plan plan, List<Candidate> cands, Evaluator ev) {
        // 헥사 단계는 반복 횟수에서 뺀다(헥사만으로 80회를 다 쓰고 장비를 못 보는 문제).
        int itemSteps = 0;
        for (int guard = 0; guard < 2000 && itemSteps < 80; guard++) {
            if (ev.minNorm(plan.state, plan.extraFd()) >= 1) return;
            double cur = ev.score(plan.state, plan.extraFd());
            boolean curValid = valid(plan.state);
            Map<String, List<Move>> perSlot = new HashMap<>();
            Candidate bestC = null;
            String bestSlot = null;
            double bestEff = 0;
            for (Candidate c : cands) {
                if (c.hexa()) {
                    HexaRepository.Step next = plan.nextHexa();
                    if (next == null) continue;
                    double gain = ev.score(plan.state, plan.extraFd() * (1 + next.fdPct() / 100.0)) - cur;
                    double eff = gain / plan.hexaStepCost(next);
                    if (gain > 1e-9 && eff > bestEff) {
                        bestEff = eff;
                        bestC = c;
                        bestSlot = "HEXA";
                    }
                    continue;
                }
                if (plan.used.contains(c.key())) continue;
                boolean setAcc = isSetAcc(c);
                for (String slot : c.slots()) {
                    Map<String, EquippedItem> trial = new LinkedHashMap<>(plan.state);
                    trial.put(slot, c.item());
                    double sc = ev.score(trial, plan.extraFd());
                    if (setAcc && SET_ACC_SLOTS.contains(slot)) {
                        perSlot.computeIfAbsent(slot, k -> new ArrayList<>()).add(new Move(slot, c, sc));
                    }
                    if (curValid && !valid(trial)) continue;
                    double gain = sc - cur;
                    double eff = gain / c.cost();
                    if (gain > 1e-9 && eff > bestEff) {
                        bestEff = eff;
                        bestC = c;
                        bestSlot = slot;
                    }
                }
            }
            // 두 부위 동시 교체: 세트 단계(칠흑 n셋, 여명 2↔4셋)가 같이 바뀌는 경우까지 한 번에 본다.
            List<Move> moves = new ArrayList<>();
            for (List<Move> list : perSlot.values()) {
                list.sort((a, b) -> Double.compare(b.score(), a.score()));
                moves.addAll(list.subList(0, Math.min(PAIR_TOP_PER_SLOT, list.size())));
            }
            Move pairA = null, pairB = null;
            for (int i = 0; i < moves.size(); i++) {
                Move a = moves.get(i);
                for (int j = i + 1; j < moves.size(); j++) {
                    Move b = moves.get(j);
                    if (a.slot().equals(b.slot()) || a.cand().key().equals(b.cand().key())) continue;
                    Map<String, EquippedItem> trial = new LinkedHashMap<>(plan.state);
                    trial.put(a.slot(), a.cand().item());
                    trial.put(b.slot(), b.cand().item());
                    if (curValid && !valid(trial)) continue;
                    double gain = ev.score(trial, plan.extraFd()) - cur;
                    double eff = gain / (a.cand().cost() + b.cand().cost());
                    if (gain > 1e-9 && eff > bestEff) {
                        bestEff = eff;
                        pairA = a;
                        pairB = b;
                    }
                }
            }
            if (pairA != null) {
                plan.apply(pairA.slot(), pairA.cand());
                plan.apply(pairB.slot(), pairB.cand());
                itemSteps += 2;
                continue;
            }
            if (bestC == null) return;
            plan.apply(bestSlot, bestC);
            if (!bestC.hexa()) itemSteps++;
        }
    }

    /** 교체 비교용 요약: 주스탯 수치·%, 공/마, 보공·크뎀·방무. */
    private static Map<String, Object> statSummary(com.mapleopt.calc.Contribution c, JobInfo job) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("main", Math.round(c.mainFlat(job)));
        m.put("mainPct", Math.round(c.mainPct(job) * 10) / 10.0);
        m.put("atk", Math.round(c.attack(job)));
        if (c.attackPct(job) != 0) m.put("atkPct", c.attackPct(job));
        if (c.boss != 0) m.put("boss", c.boss);
        if (c.cd != 0) m.put("cd", c.cd);
        if (!c.ied.isEmpty()) m.put("ied", Math.round(c.iedTotal() * 1000) / 10.0);
        return m;
    }

    private static double pct(double ratio) {
        return Math.round(ratio * 1000) / 10.0;
    }

    private final class Evaluator {
        final CharacterModel model;
        final RefSpec ref;
        final List<Target> targets;

        Evaluator(CharacterModel model, RefSpec ref, List<Target> targets) {
            this.model = model;
            this.ref = ref;
            this.targets = targets;
        }

        /** hexaMult: 추가 헥사 강화로 늘어난 최종뎀 배수(현재 상태 = 1). */
        double ratio(Target t, Map<String, EquippedItem> state, double hexaMult) {
            double x = model.damage(state, 0, t.boss().pdr(), t.forceFactor() * hexaMult);
            if (!t.members().isEmpty()) return t.curve().ratio(x, 1) + t.memberRatio();
            return t.curve().ratio(x, t.party());
        }

        double primary(Map<String, EquippedItem> state, double extraFd) {
            return ratio(targets.get(0), state, extraFd);
        }

        double minNorm(Map<String, EquippedItem> state, double extraFd) {
            double m = Double.MAX_VALUE;
            for (Target t : targets) m = Math.min(m, ratio(t, state, extraFd) / t.target());
            return m;
        }

        /** 가장 모자란 보스 기준 달성도 + 동률 깨기용 평균 */
        double score(Map<String, EquippedItem> state, double extraFd) {
            double m = Double.MAX_VALUE;
            double sum = 0;
            for (Target t : targets) {
                double v = ratio(t, state, extraFd) / t.target();
                m = Math.min(m, v);
                sum += Math.min(v, 1.0);
            }
            return m + 0.001 * sum / targets.size();
        }

        List<Map<String, Object>> details(Map<String, EquippedItem> state, double extraFd) {
            List<Map<String, Object>> out = new ArrayList<>();
            for (Target t : targets) {
                double r = ratio(t, state, extraFd);
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("bossId", t.boss().id());
                m.put("name", t.boss().label());
                m.put("icon", t.boss().iconUrl());
                m.put("party", t.party());
                m.put("ratio", pct(r));
                m.put("target", pct(t.target()));
                m.put("reached", r >= t.target());
                m.put("forceFactor", Math.round(t.forceFactor() * 1000) / 1000.0);
                if (!t.members().isEmpty()) {
                    double x = model.damage(state, 0, t.boss().pdr(), t.forceFactor() * extraFd);
                    m.put("mine", pct(t.curve().ratio(x, 1)));
                    m.put("members", t.members());
                }
                out.add(m);
            }
            return out;
        }
    }

    private final class Plan {
        final String pattern;
        final Map<String, EquippedItem> state;
        final Map<String, EquippedItem> start;
        final List<Change> changes = new ArrayList<>();
        final Set<String> used = new HashSet<>();
        final List<HexaRepository.Step> hexaQueue;
        final double piecePrice;
        int hexaIdx = 0;
        double hexaMult = 1.0;
        long hexaCost = 0;
        int hexaPieces = 0;
        int hexaErda = 0;

        Plan(String pattern, Map<String, EquippedItem> base, List<HexaRepository.Step> hexaQueue, double piecePrice) {
            this.pattern = pattern;
            this.start = new LinkedHashMap<>(base);
            this.state = new LinkedHashMap<>(base);
            this.hexaQueue = hexaQueue;
            this.piecePrice = piecePrice;
        }

        /** 추가 헥사 강화 배수. */
        double extraFd() {
            return hexaMult;
        }

        HexaRepository.Step nextHexa() {
            return hexaIdx < hexaQueue.size() ? hexaQueue.get(hexaIdx) : null;
        }

        long hexaStepCost(HexaRepository.Step s) {
            return Math.max(1, Math.round(s.pieces() * piecePrice));
        }

        void apply(String slot, Candidate c) {
            if (c.hexa()) {
                HexaRepository.Step s = nextHexa();
                if (s == null) return;
                hexaIdx++;
                hexaMult *= 1 + s.fdPct() / 100.0;
                hexaCost += hexaStepCost(s);
                hexaPieces += s.pieces();
                hexaErda += s.erda();
                return;
            }
            EquippedItem prev = state.get(slot);
            changes.removeIf(ch -> ch.slot().equals(slot));
            EquippedItem orig = start.get(slot);
            changes.add(new Change(slot, orig == null ? "(비어 있음)" : orig.name(), c));
            used.add(c.key());
            if (prev != null && prev.listingId() != null) {
                used.remove("L" + prev.listingId());
            }
            state.put(slot, c.item());
        }

        Map<String, EquippedItem> reverted(Change ch) {
            Map<String, EquippedItem> trial = new LinkedHashMap<>(state);
            EquippedItem orig = start.get(ch.slot());
            if (orig == null) trial.remove(ch.slot());
            else trial.put(ch.slot(), orig);
            return trial;
        }

        void revert(Change ch) {
            EquippedItem orig = start.get(ch.slot());
            if (orig == null) state.remove(ch.slot());
            else state.put(ch.slot(), orig);
            changes.remove(ch);
            used.remove(ch.cand().key());
        }

        String signature() {
            TreeSet<String> ids = new TreeSet<>();
            changes.forEach(ch -> ids.add(ch.slot() + ":" + ch.cand().key()));
            return ids + "|h" + hexaIdx;
        }

        /** 코어별로 묶은 헥사 강화 내역: 코어, 시작→목표 레벨. */
        List<Map<String, Object>> hexaDetail() {
            Map<String, int[]> per = new LinkedHashMap<>();
            for (int i = 0; i < hexaIdx; i++) {
                HexaRepository.Step s = hexaQueue.get(i);
                int[] r = per.computeIfAbsent(s.core(), k -> new int[]{s.from(), s.to()});
                r[1] = Math.max(r[1], s.to());
            }
            List<Map<String, Object>> out = new ArrayList<>();
            per.forEach((core, r) -> out.add(Map.of("core", core.split("/")[0], "from", r[0], "to", r[1])));
            return out;
        }

        Map<String, Object> toMap(Evaluator ev, CharacterModel model, RefSpec ref, BossMath bm, String world) {
            long itemCost = changes.stream().mapToLong(ch -> ch.cand().cost()).sum();
            double after = ev.primary(state, extraFd());
            double achievement = ev.minNorm(state, extraFd());
            List<Map<String, Object>> rows = new ArrayList<>();
            for (Change ch : changes) {
                Listing l = ch.cand().listing();
                Map<String, Object> r = new LinkedHashMap<>();
                r.put("slot", ch.slot());
                r.put("from", ch.fromName());
                r.put("listingId", l.id());
                r.put("to", l.itemName());
                r.put("setName", ch.cand().item().setName());
                r.put("starforce", l.starforce());
                r.put("nostar", l.nostar());
                r.put("price", l.price());
                r.put("extraCost", ch.cand().extraCost());
                r.put("extraCostNormal", ch.cand().extraNormal());
                r.put("cost", ch.cand().cost());
                r.put("world", l.world());
                r.put("otherWorld", world != null && !world.equals(l.world()));
                r.put("scissors", l.scissors());
                r.put("gainPct", pct(after - ev.primary(reverted(ch), extraFd())));
                EquippedItem origItem = start.get(ch.slot());
                if (origItem != null) r.put("fromStats", statSummary(origItem.contribution(), model.job()));
                r.put("toStats", statSummary(ch.cand().item().contribution(), model.job()));
                rows.add(r);
            }
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("pattern", pattern);
            m.put("changes", rows);
            m.put("hexaSteps", hexaIdx);
            m.put("hexaFragments", hexaPieces);
            m.put("hexaErda", hexaErda);
            m.put("hexaFdPct", Math.round((hexaMult - 1) * 1000) / 10.0);
            m.put("hexaCost", hexaCost);
            m.put("hexaDetail", hexaDetail());
            m.put("totalCost", itemCost + hexaCost);
            m.put("ratioAfter", pct(after));
            m.put("hwansanAfter", Math.round(bm.headline(model.damage(state, 0, (int) ref.pdrPct(), extraFd()))));
            m.put("achievement", pct(achievement));
            m.put("bossRatios", ev.details(state, extraFd()));
            m.put("reached", achievement >= 1);
            m.put("setCounts", model.setCounts(state));
            return m;
        }
    }
}
