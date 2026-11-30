"""경매장 최저가(2026-11-30)와 전사 기준 실측 툴팁(data/item_details/*.json)으로 직업별 매물을 만든다.

툴팁 스탯은 [기본, 스타포스, 주문서, 추가옵션]으로 나눠 기록했다. 다른 직업은 다음처럼 옮긴다.
- STR → 주스탯, DEX → 부스탯, INT·LUK → 나머지 두 스탯 (별·주흔·추옵·잠재·에디 모두 같은 규칙)
- 법사는 공격력 줄 전체(기본·별·주흔·추옵·잠재·에디)를 마력으로, 마력 줄은 공격력으로 바꾼다.
- 해적은 STR/DEX 두 벌.
python3 tools/gen_listings.py
"""
import csv
import json
import re
from pathlib import Path

WEEK = "2026-11-30"
WORLD = "스카니아"
ROOT = Path(__file__).resolve().parent.parent
EOK = 100_000_000
PER9 = 31  # "캐릭터 기준 9레벨 당" 옵션: 280~288레벨 기준

JOBS = [
    ("전사", "str", "dex", False),
    ("궁수", "dex", "str", False),
    ("법사", "int", "luk", True),
    ("도적", "luk", "dex", False),
    ("해적", "str", "dex", False),
    ("해적", "dex", "str", False),
]
STATS = ("str", "dex", "int", "luk")
CLASS = {"전사": "나이트", "궁수": "아처", "법사": "메이지", "도적": "시프", "해적": "파이렛"}
MITRA = {"전사": "전사", "궁수": "궁수", "법사": "마법사", "도적": "도적", "해적": "해적"}
ETERNEL_HAT = {"전사": "나이트헬름", "궁수": "아처햇", "법사": "메이지햇", "도적": "시프반다나", "해적": "파이렛햇"}
ETERNEL_TOP = {"전사": "나이트아머", "궁수": "아처후드", "법사": "메이지로브", "도적": "시프셔츠", "해적": "파이렛코트"}
KARUTA = {
    "전사": ("하이네스 워리어헬름", "이글아이 워리어아머", "트릭스터 워리어팬츠"),
    "궁수": ("하이네스 레인져베레", "이글아이 레인져후드", "트릭스터 레인져팬츠"),
    "법사": ("하이네스 던위치햇", "이글아이 던위치로브", "트릭스터 던위치팬츠"),
    "도적": ("하이네스 어새신보닛", "이글아이 어새신셔츠", "트릭스터 어새신팬츠"),
    "해적": ("하이네스 원더러햇", "이글아이 원더러코트", "트릭스터 원더러팬츠"),
}
KARUTA_HAT_PRICE = {"전사": 66.66666666, "궁수": 85.0, "법사": 94.99999999, "도적": 55.55555555, "해적": 65.0}
BOOK = {"str": "저주받은 적의 마도서", "dex": "저주받은 녹의 마도서", "int": "저주받은 청의 마도서", "luk": "저주받은 황의 마도서"}

# 실측 툴팁
DETAILS = []
for f in sorted((ROOT / "data/item_details").glob("*.json")):
    DETAILS.extend(json.loads(f.read_text(encoding="utf-8"))["items"])


def detail(**kw):
    for it in DETAILS:
        if all(it.get(k) == v for k, v in kw.items()):
            return it
    raise KeyError(kw)


LINE = re.compile(r"^(9렙당 )?(STR|DEX|INT|LUK|올스탯|공격력|마력|크뎀) (\d+)(%?)$")


def src(it, main, sub, mage, pot_override=None):
    return {"_src": (it, main, sub, mage, pot_override)}


def build(it, main, sub, mage, pot_override=None):
    """전사 툴팁 1개 → 직업별 컬럼 값."""
    others = [s for s in STATS if s not in (main, sub)]
    col = {"str": main, "dex": sub, "int": others[0], "luk": others[1]}
    flat = {s: 0 for s in STATS}
    pct = {s: 0.0 for s in STATS}
    for k in STATS:
        flat[col[k]] += sum(it[k.upper()])
    atk, matk = sum(it["att"]), sum(it["mag"])
    atk_pct = matk_pct = 0.0
    all_pct = float(it["allPct"])
    cd = 0.0
    for line in (pot_override or it["pot"]) + it["add"]:
        m = LINE.match(line)
        if not m:
            continue
        per9, key, n, is_pct = m.group(1), m.group(2), int(m.group(3)), m.group(4) == "%"
        if key in ("STR", "DEX", "INT", "LUK"):
            c = col[key.lower()]
            if is_pct:
                pct[c] += n
            else:
                flat[c] += n * PER9 if per9 else n
        elif key == "올스탯":
            all_pct += n
        elif key == "공격력":
            if is_pct:
                atk_pct += n
            else:
                atk += n
        elif key == "마력":
            if is_pct:
                matk_pct += n
            else:
                matk += n
        elif key == "크뎀":
            cd += n
    if mage:
        atk, matk = matk, atk
        atk_pct, matk_pct = matk_pct, atk_pct
    return {"flat": flat, "pct": pct, "all_pct": all_pct, "atk": atk, "matk": matk,
            "atk_pct": atk_pct, "matk_pct": matk_pct, "ied": float(it.get("ied", 0)), "cd": cd}




# ---- 툴팁용 상세(넥슨 API 장비 JSON과 같은 모양) ----
STAT_NAME = {"str": "STR", "dex": "DEX", "int": "INT", "luk": "LUK"}
PLAIN = {
    "크뎀": ("크리티컬 데미지", True), "크확": ("크리티컬 확률", True), "방어력": ("방어력", None),
    "HP": ("최대 HP", None), "MP": ("최대 MP", None), "이속": ("이동속도", False), "점프": ("점프력", False),
    "회복": ("HP 회복 아이템 및 회복 스킬 효율", True),
}
LINE2 = re.compile(r"^(9렙당 )?(STR|DEX|INT|LUK|올스탯|공격력|마력|크뎀|크확|방어력|HP|MP|이속|점프|회복) (\d+)(%?)$")


def api_line(line, col, mage):
    if line == "쿨감 2초":
        return "스킬 재사용 대기시간 -2초"
    if line == "피격 무시":
        return "피격 시 5% 확률로 데미지의 20% 무시"
    m = LINE2.match(line)
    if not m:
        return line
    per9, key, n, pct = m.group(1), m.group(2), m.group(3), m.group(4)
    if key in STAT_NAME.values():
        key = STAT_NAME[col[key.lower()]]
    elif key == "공격력" and mage:
        key = "마력"
    elif key == "마력" and mage:
        key = "공격력"
    elif key in PLAIN:
        key = PLAIN[key][0]
    if per9:
        return f"캐릭터 기준 9레벨 당 {key} +{n}"
    return f"{key} +{n}{pct}"


def add_grade(lines):
    best = 0
    for l in lines:
        m = re.match(r"^(STR|DEX|INT|LUK|올스탯) (\d+)%$", l)
        if m:
            best = max(best, int(m.group(2)))
        if l.startswith("9렙당") and l.endswith(" 2"):
            best = max(best, 9)
        if re.match(r"^공격력 \d+%$", l):
            best = max(best, 9)
    return "레전드리" if best >= 7 else "유니크" if best >= 5 else "에픽"


def pot_grade(lines):
    best = 0
    for l in lines:
        m = re.match(r"^(STR|DEX|INT|LUK|올스탯|공격력|크뎀) (\d+)%$", l)
        if m:
            best = max(best, int(m.group(2)))
    if any(l == "쿨감 2초" for l in lines):
        best = max(best, 9)
    return "레전드리" if best >= 9 else "유니크" if best >= 6 else "에픽"


def detail_raw(it, main, sub, mage, name, slot, star, pot_override=None):
    others = [x for x in STATS if x not in (main, sub)]
    col = {"str": main, "dex": sub, "int": others[0], "luk": others[1]}
    parts = {k: {s2: 0 for s2 in STATS} for k in ("base", "star", "etc", "add")}
    for k in STATS:
        b, st, sc, fl = it[k.upper()]
        c = col[k]
        parts["base"][c] += b
        parts["star"][c] += st
        parts["etc"][c] += sc
        parts["add"][c] += fl
    att, mag = it["att"], it["mag"]
    if mage:
        att, mag = mag, att

    def opt(idx, allpct=0, ied=0):
        o = {k: str(parts[idx][k]) for k in STATS}
        o["attack_power"] = str(att[{"base": 0, "star": 1, "etc": 2, "add": 3}[idx]])
        o["magic_power"] = str(mag[{"base": 0, "star": 1, "etc": 2, "add": 3}[idx]])
        o["all_stat"] = str(allpct)
        o["ignore_monster_armor"] = str(ied)
        return o

    ied = it.get("ied", 0)
    total = {k: str(sum(parts[i][k] for i in parts)) for k in STATS}
    total["attack_power"] = str(sum(att))
    total["magic_power"] = str(sum(mag))
    total["all_stat"] = str(it["allPct"])
    total["ignore_monster_armor"] = str(ied)
    pot = pot_override or it["pot"]
    add = it["add"]
    raw = {
        "item_name": name, "item_equipment_part": slot, "starforce": str(star),
        "item_total_option": total,
        "item_base_option": {**opt("base", 0, ied), "base_equipment_level": str(it.get("level", 200))},
        "item_starforce_option": opt("star"),
        "item_etc_option": opt("etc"),
        "item_add_option": opt("add", it["allPct"]),
        "potential_option_grade": pot_grade(pot),
        "additional_potential_option_grade": add_grade(add),
    }
    for i, l in enumerate(pot[:3]):
        raw[f"potential_option_{i + 1}"] = api_line(l, col, mage)
    for i, l in enumerate(add[:3]):
        raw[f"additional_potential_option_{i + 1}"] = api_line(l, col, mage)
    return raw

rows = []


def add(job, main, name, slot, set_name, star, v, price_eok, note, detail=None):
    if "_src" in v:
        it, m_, s_, mg, po = v["_src"]
        v = build(it, m_, s_, mg, po)
        detail = detail_raw(it, m_, s_, mg, name, slot, star, po)
    rows.append({
        "_detail": json.dumps(detail, ensure_ascii=False) if detail else None,
        "item_name": name, "slot": slot, "set_name": set_name or "", "job_group": job,
        "starforce": star, "nostar": "false",
        "str": v["flat"]["str"], "dex": v["flat"]["dex"], "int": v["flat"]["int"], "luk": v["flat"]["luk"],
        "str_pct": v["pct"]["str"], "dex_pct": v["pct"]["dex"], "int_pct": v["pct"]["int"], "luk_pct": v["pct"]["luk"],
        "all_pct": v["all_pct"], "atk": v["atk"], "matk": v["matk"], "atk_pct": v["atk_pct"], "matk_pct": v["matk_pct"],
        "boss": 0, "ied": v["ied"], "dmg": 0, "cd": v["cd"],
        "price": round(price_eok * EOK), "world": WORLD, "scissors": 1, "collected_week": WEEK, "icon_url": "",
        "_main": main, "_note": note,
    })


POT30 = ["STR 12%", "STR 9%", "STR 9%"]

# 장신구: (매물 이름, 부위, 세트, 도적 할인, 인트·덱 할증, [(구간 표시, 별, 가격(억), 툴팁 tier, 윗잠 대체)])
ACC = [
    ("루즈 컨트롤 머신 마크", "얼굴장식", "칠흑의 보스", True, False, [
        ("18성 27%", 18, 58.88888888, "18", None), ("18성 30%", 18, 83.99999999, "18", POT30),
        ("22성 30%", 22, 259.0, "22_30", None), ("22성 쌍레", 22, 329.99999999, "22_double", None)]),
    ("마력이 깃든 안대", "눈장식", "칠흑의 보스", True, False, [
        ("18성 27%", 18, 79.99999999, "18", None), ("18성 30%", 18, 94.99999999, "18", POT30),
        ("22성 30%", 22, 350.0, "22_30", None), ("22성 쌍레", 22, 439.99999999, "22_double", None)]),
    ("커맨더 포스 이어링", "귀고리", "칠흑의 보스", True, False, [
        ("18성 27%", 18, 78.0, "18", None), ("18성 30%", 18, 115.0, "18", POT30),
        ("22성 30%", 22, 359.9, "22_30", None), ("22성 쌍레", 22, 430.0, "22_double", None)]),
    ("거대한 공포", "반지", "칠흑의 보스", True, False, [
        ("18성 27%", 18, 114.0, "18", None), ("18성 30%", 18, 150.0, "18", POT30),
        ("22성 30%", 22, 469.99, "22_30", None), ("22성 쌍레", 22, 570.0, "22_double", None)]),
    ("고통의 근원", "펜던트", "칠흑의 보스", True, False, [
        ("18성 27%", 18, 99.0, "18", None), ("18성 30%", 18, 159.99999999, "18", POT30),
        ("22성 30%", 22, 419.99999999, "22_30", None), ("22성 쌍레", 22, 503.999, "22_double", None)]),
    ("몽환의 벨트", "벨트", "칠흑의 보스", True, False, [
        ("18성 27%", 18, 125.0, "18", None), ("18성 30%", 18, 150.0, "18", POT30),
        ("22성 30%", 22, 500.0, "22_double", None), ("22성 쌍레", 22, 555.55555555, "22_double", None)]),
    ("트와일라이트 마크", "얼굴장식", "여명의 보스", False, True, [
        ("18성 30%", 18, 23.0, "18", None), ("22성 30%", 22, 58.0, "22_30", None),
        ("22성 쌍레", 22, 89.99999999, "22_double", None)]),
    ("에스텔라 이어링", "귀고리", "여명의 보스", True, False, [
        ("18성 30%", 18, 29.98999999, "18", None), ("22성 30%", 22, 95.0, "22_30", None),
        ("22성 쌍레", 22, 110.0, "22_double", None)]),
    ("여명의 가디언 엔젤 링", "반지", "여명의 보스", False, False, [
        ("18성 30%", 18, 31.99899999, "18", None), ("22성 30%", 22, 129.99999999, "22_30", None),
        ("22성 쌍레", 22, 194.99999999, "22_double", None)]),
    ("데이브레이크 펜던트", "펜던트", "여명의 보스", False, False, [
        ("18성 30%", 18, 32.22222222, "18", None), ("22성 30%", 22, 97.77777777, "22_30", None),
        ("22성 쌍레", 22, 179.99999999, "22_double", None)]),
    ("마이스터링", "반지", None, False, False, [
        ("18성 30%", 18, 36.5, "18", None), ("22성 30%", 22, 103.0, "22_30", None),
        ("22성 쌍레", 22, 176.99999999, "22_double", None)]),
]

for job, main, sub, mage in JOBS:
    for name, slot, set_name, thief_cheap, intdex_up, tiers in ACC:
        for label, star, price, tier, pot in tiers:
            mult, rule = 1.0, ("캡처" if job == "전사" else "규칙: 전 직업 동등")
            if thief_cheap and job == "도적":
                mult, rule = 0.9, "규칙: 도적 10% 저렴"
            if intdex_up and label == "22성 30%" and main in ("int", "dex"):
                mult, rule = 1.1, "규칙: 인트·덱 10% 비쌈"
            v = src(detail(name=name, tier=tier), main, sub, mage, pot)
            add(job, main, name, slot, set_name, star, v, price * mult, f"{label} · {rule}")

    # 칠흑 하트·엠블렘 (전 직업 동등)
    add(job, main, "컴플리트 언더컨트롤", "기계 심장", "칠흑의 보스", 18,
        src(detail(name="컴플리트 언더컨트롤"), main, sub, mage), 450.0, "18성 쌍레 · 전 직업 동등")
    for tier, price in (("48", 400.0), ("51", 500.0)):
        add(job, main, f"미트라의 분노 : {MITRA[job]}", "엠블렘", "칠흑의 보스", 0,
            src(detail(name="미트라의 분노", tier=tier), main, sub, mage), price,
            f"{'공' if not mage else '마'} {tier}% · 전 직업 동등")

    # 마도서 (실측 없음, 기존 추정 유지)
    book = {"str": 0, "dex": 0, "int": 0, "luk": 0}
    book[main], book[sub] = 20, 10
    add(job, main, BOOK[main], "포켓 아이템", "칠흑의 보스", 0,
        {"flat": book, "pct": {s: 0 for s in STATS}, "all_pct": 0, "atk": 0 if mage else 10,
         "matk": 10 if mage else 0, "atk_pct": 0, "matk_pct": 0, "ied": 0, "cd": 0}, 37.0, "최저 36~38억 · 전 직업 동등")

    g, c = job, CLASS[job]

    # 카루타 22
    hat, top, bottom = KARUTA[g]
    hp = KARUTA_HAT_PRICE[g]
    for nm, part, price, rule in ((hat, "모자", hp, "캡처"),
                                  (top, "상의", 85.55555555 if g == "전사" else hp, "캡처" if g == "전사" else "규칙: 모자와 동등"),
                                  (bottom, "하의", hp, "규칙: 모자와 동등")):
        add(job, main, nm, part, "루타비스", 22, src(detail(set="루타비스", part=part), main, sub, mage), price,
            "22성 · " + rule)

    # 앱솔랩스 22
    for part, slot, price in (("슈즈", "신발", 119.99999999), ("케이프", "망토", 119.99999999),
                              ("숄더", "견장", 119.99999999), ("글러브", "장갑", 105.0)):
        add(job, main, f"앱솔랩스 {c}{part}", "어깨장식" if slot == "견장" else slot, "앱솔랩스", 22,
            src(detail(set="앱솔랩스", part=slot, star=22), main, sub, mage), price,
            "22성 · " + ("캡처" if g == "전사" else "규칙: 동등"))

    # 아케인셰이드 18 / 22
    m18 = {"법사": 1.1, "도적": 0.9}.get(g, 1.0)
    m22 = 0.9 if g == "도적" else 1.0
    for part, slot, p18 in (("슈즈", "신발", 70.0), ("케이프", "망토", 48.0), ("숄더", "견장", 55.77777777)):
        sl = "어깨장식" if slot == "견장" else slot
        add(job, main, f"아케인셰이드 {c}{part}", sl, "아케인셰이드", 18,
            src(detail(set="아케인셰이드", part=slot, star=18), main, sub, mage), p18 * m18,
            "18성 · " + ("캡처" if g == "전사" else f"규칙: 전사 기준 ×{m18}"))
        add(job, main, f"아케인셰이드 {c}{part}", sl, "아케인셰이드", 22,
            src(detail(set="아케인셰이드", part=slot, star=22), main, sub, mage), 208.88888888 * m22,
            "22성 쌍레 · 규칙: 전사 견장과 동등" + (" (도적 10% 저렴)" if m22 < 1 else ""))
    add(job, main, f"아케인셰이드 {c}글러브", "장갑", "아케인셰이드", 18,
        src(detail(set="아케인셰이드", part="장갑", star=18), main, sub, mage), 87.99999999,
        "18성 쌍크뎀 · " + ("캡처" if g == "전사" else "규칙: 동등"))

    # 에테르넬 22
    m_pirate = 0.9 if g == "해적" else 1.0
    for nm, part, price, rule in (
            (f"에테르넬 {ETERNEL_HAT[g]}", "모자", 529.99999999, "규칙: 전 직업 동등"),
            (f"에테르넬 {ETERNEL_TOP[g]}", "상의", 720.0 * m_pirate, "규칙: 해적 10% 저렴, 나머지 동등"),
            (f"에테르넬 {c}팬츠", "하의", 575.55555555 * m_pirate, "규칙: 해적 10% 저렴, 나머지 동등"),
            (f"에테르넬 {c}숄더", "견장", 569.81111 * m_pirate, "규칙: 해적 10% 저렴, 나머지 동등"),
            (f"에테르넬 {c}슈즈", "신발", 689.99999999, "추정: 전 직업 동등(규칙 없음)"),
            (f"에테르넬 {c}케이프", "망토", 766.66666666, "추정: 전 직업 동등(규칙 없음)"),
            (f"에테르넬 {c}글러브", "장갑", 675.0, "규칙: 전 직업 동등")):
        add(job, main, nm, "어깨장식" if part == "견장" else part, "에테르넬", 22,
            src(detail(set="에테르넬", part=part), main, sub, mage), price,
            "22성 쌍레 · " + ("캡처" if g == "전사" else rule))

for r in rows:
    if r["job_group"] == "해적":
        r["_note"] = ("STR 해적 · " if r["_main"] == "str" else "DEX 해적 · ") + r["_note"]

seen, out = set(), []
for r in rows:
    key = tuple(v for k, v in r.items() if not k.startswith("_"))
    if key in seen:
        continue
    seen.add(key)
    out.append(r)

header = ["item_name", "slot", "set_name", "job_group", "starforce", "nostar", "str", "dex", "int", "luk",
          "str_pct", "dex_pct", "int_pct", "luk_pct", "all_pct", "atk", "matk", "atk_pct", "matk_pct",
          "boss", "ied", "dmg", "cd", "price", "world", "scissors", "collected_week", "icon_url"]

data = ROOT / "data"
with open(data / "listings_2026-11-30.csv", "w", newline="", encoding="utf-8-sig") as f:
    w = csv.DictWriter(f, fieldnames=header, extrasaction="ignore")
    w.writeheader()
    w.writerows(out)
with open(data / "listings_2026-11-30_근거.csv", "w", newline="", encoding="utf-8-sig") as f:
    w = csv.writer(f)
    w.writerow(["job_group", "item_name", "starforce", "price_억", "근거"])
    for r in out:
        w.writerow([r["job_group"], r["item_name"], r["starforce"], round(r["price"] / EOK, 2), r["_note"]])


def q(v):
    return "'" + str(v).replace("'", "''") + "'"


def n(v):
    return str(int(v)) if float(v).is_integer() else str(v)


sql = ["-- 2026-11-30 매물: 전사 실측 툴팁을 직업별로 변환 (tools/gen_listings.py로 생성). detail = 툴팁용 장비 JSON",
       "ALTER TABLE listing ADD COLUMN IF NOT EXISTS detail TEXT;",
       "DELETE FROM listing WHERE demo;", "DELETE FROM listing WHERE collected_week = DATE '2026-11-30';", ""]
cols = ("item_name, slot, set_name, job_group, starforce, nostar, str_flat, dex_flat, int_flat, luk_flat, "
        "str_pct, dex_pct, int_pct, luk_pct, all_pct, atk, matk, atk_pct, matk_pct, boss, ied, dmg, cd, "
        "price, world, scissors, collected_week, demo, detail")
vals = []
for r in out:
    vals.append("(" + ", ".join([
        q(r["item_name"]), q(r["slot"]), "NULL" if not r["set_name"] else q(r["set_name"]), q(r["job_group"]),
        str(r["starforce"]), "FALSE", n(r["str"]), n(r["dex"]), n(r["int"]), n(r["luk"]),
        n(r["str_pct"]), n(r["dex_pct"]), n(r["int_pct"]), n(r["luk_pct"]), n(r["all_pct"]),
        n(r["atk"]), n(r["matk"]), n(r["atk_pct"]), n(r["matk_pct"]), "0", n(r["ied"]), "0", n(r["cd"]),
        str(r["price"]), q(WORLD), "1", "DATE '2026-11-30'", "FALSE",
        "NULL" if not r["_detail"] else q(r["_detail"])]) + ")")
sql.append(f"INSERT INTO listing ({cols}) VALUES\n" + ",\n".join(vals) + ";")
# V11은 이미 적용됐을 수 있어 그대로 두고, 다시 만들 때는 새 번호로 전체를 갈아 끼운다.
(ROOT / "backend/src/main/resources/db/migration/V13__listing_tooltip_detail.sql").write_text(
    "\n".join(sql) + "\n", encoding="utf-8")
print(len(out), "rows")
