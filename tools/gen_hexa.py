"""환산주스탯 '헥사 강화 순서 추천' 툴팁 CSV(tools/maplescouter_hexa_export.js 결과)로 직업별 헥사 단계표를 만든다.

- 직업마다 툴팁이 가장 많이 읽힌 파일을 쓴다.
- 단계 순서는 CSV 행 순서(아이콘 순서), 수치는 툴팁에서 (코어, a→b)로 찾는다.
- 툴팁이 비어 있는 단계는 앞뒤 단계의 누적 조각·헥환으로 메운다(estimated).
- 최종뎀(%) = 툴팁 효율(100억 당 %) × 조각 수 × 수집 기준 조각값(700만) / 100억.
출력: backend/src/main/resources/db/migration/V9__hexa_steps.sql, backend/src/main/resources/hexa/hw_curve.csv
python3 tools/gen_hexa.py [CSV 폴더=data/hexa]
"""
import bisect
import csv
import glob
import math
import re
import statistics as st
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
SRC = Path(sys.argv[1]) if len(sys.argv) > 1 else ROOT / "data" / "hexa"
PIECE_BASIS = 7_000_000
EXCLUDE = {"솔 야누스"}
PAT = re.compile(r"(?P<core>[^|]+?) \| (?P<a>\d+)→(?P<b>\d+) 레벨 \| 100억 당 최종뎀 (?P<eff>[\d.]+)% 효율 \| "
                 r"기운 (?P<e>[\d,]+)개, 조각 (?P<p>[\d,]+)개 필요 \| 강화 시 헥환 : (?P<h>[\d,]+) \| 현재 강화 대비\(누적\) \| "
                 r"기운 (?P<ce>[\d,]+)개, 조각 (?P<cp>[\d,]+)개 필요")


def num(s):
    return int(s.replace(",", ""))


def read(path):
    rows = list(csv.DictReader(open(path, encoding="utf-8-sig")))
    if not rows:
        return None
    job = re.sub(r"다른 기준으로 보기.*", "", rows[0]["job"]).strip()
    steps = {}
    for r in rows:
        for m in PAT.finditer(r["tooltip"]):
            k = (m["core"].strip(), int(m["a"]), int(m["b"]))
            steps[k] = dict(e=num(m["e"]), p=num(m["p"]), cp=num(m["cp"]), ce=num(m["ce"]), h=num(m["h"]),
                            fd=float(m["eff"]) * num(m["p"]) * PIECE_BASIS / 1e12)
    return job, rows, steps, len(steps) / len(rows)


best = {}
for f in glob.glob(str(SRC / "*.csv")):
    r = read(f)
    if r and (r[0] not in best or r[3] > best[r[0]][3]):
        best[r[0]] = r

# 1) 헥환-데미지 변환표: 툴팁 단계마다 ln(1+최종뎀)/ln(헥환비) = 국소 지수
pts = []
for job, rows, steps, q in best.values():
    s = sorted(steps.values(), key=lambda v: (v["cp"], v["ce"]))
    for a, b in zip(s, s[1:]):
        if b["cp"] != a["cp"] + b["p"] or b["h"] <= a["h"]:
            continue
        pts.append(((a["h"] + b["h"]) / 2, math.log(1 + b["fd"]) / math.log(b["h"] / a["h"])))
bins = {}
for h, k in pts:
    bins.setdefault(int(h // 5000), []).append(k)
knots = [(b * 5000 + 2500, st.median(v)) for b, v in sorted(bins.items()) if len(v) >= 40]


def kf(h):
    if h <= knots[0][0]:
        return knots[0][1]
    if h >= knots[-1][0]:
        return knots[-1][1]
    for (x0, y0), (x1, y1) in zip(knots, knots[1:]):
        if x0 <= h <= x1:
            return y0 + (y1 - y0) * (h - x0) / (x1 - x0)


grid = list(range(5000, 250001, 500))
lng = [0.0]
for h0, h1 in zip(grid, grid[1:]):
    lng.append(lng[-1] + kf((h0 + h1) / 2) * math.log(h1 / h0))
off = lng[grid.index(60000)]
lng = [x - off for x in lng]
curve = ROOT / "backend/src/main/resources/hexa/hw_curve.csv"
curve.parent.mkdir(parents=True, exist_ok=True)
with open(curve, "w") as f:
    f.write("# 헥환 h, ln G(h). G = 데미지 상대값(헥환 60,000 = 1). 46직업 헥사 강화 툴팁(조각 700만 기준)에서 구한 지수 k(h)를 적분\n")
    f.write("h,ln_g\n")
    for h, g in zip(grid, lng):
        f.write(f"{h},{g:.6f}\n")


def LG(h):
    i = min(max(bisect.bisect_left(grid, h), 1), len(grid) - 1)
    x0, x1 = grid[i - 1], grid[i]
    return lng[i - 1] + (lng[i] - lng[i - 1]) * (h - x0) / (x1 - x0)


def H(g):
    lo, hi = 1000.0, 400000.0
    for _ in range(80):
        m = (lo + hi) / 2
        if LG(m) < g:
            lo = m
        else:
            hi = m
    return lo


# 2) 단계표
out = {}
stats = {}
for job, rows, steps, q in sorted(best.values()):
    level = {}
    path = []
    for r in rows:
        core = r["core"].strip()
        if core in EXCLUDE:
            continue
        b = int(r["level"]) if r["level"].strip() else 30
        a = level.get(core, 0)
        if b <= a:
            continue
        level[core] = b
        path.append(dict(core=core, a=a, b=b, d=steps.get((core, a, b))))
    # 누적값으로 빈 단계 메우기
    known = [i for i, s in enumerate(path) if s["d"]]
    if not known:
        continue
    first = path[known[0]]["d"]
    prev = dict(cp=first["cp"] - first["p"], ce=first["ce"] - first["e"], g=LG(first["h"]) - math.log(1 + first["fd"]))
    i = 0
    filled = 0
    while i < len(path):
        if path[i]["d"]:
            d = path[i]["d"]
            path[i].update(e=d["e"], p=d["p"], fd=d["fd"], est=False)
            prev = dict(cp=d["cp"], ce=d["ce"], g=LG(d["h"]))
            i += 1
            continue
        j = i
        while j < len(path) and not path[j]["d"]:
            j += 1
        n = j - i
        if j < len(path):
            d = path[j]["d"]
            end = dict(cp=d["cp"] - d["p"], ce=d["ce"] - d["e"], g=LG(d["h"]) - math.log(1 + d["fd"]))
        else:
            end = dict(cp=45185, ce=1581, g=prev["g"])
        dp = max(0, end["cp"] - prev["cp"])
        de = max(0, end["ce"] - prev["ce"])
        dg = max(0.0, end["g"] - prev["g"])
        for t in range(i, j):
            path[t].update(e=round(de / n), p=round(dp / n), fd=math.exp(dg / n) - 1, est=True)
            filled += 1
        prev = end
        i = j
    out[job] = path
    stats[job] = (len(path), filled, round(q * 100))

sql = ["-- 직업별 헥사 강화 단계표 (tools/gen_hexa.py 생성). 순서는 메이플스카우터 추천 순서, 최종뎀은 단계별 증가율(%).",
       "CREATE TABLE IF NOT EXISTS hexa_step (",
       "    job        TEXT    NOT NULL,",
       "    step_order INT     NOT NULL,",
       "    core       TEXT    NOT NULL,",
       "    lv_from    INT     NOT NULL,",
       "    lv_to      INT     NOT NULL,",
       "    erda       INT     NOT NULL,",
       "    pieces     INT     NOT NULL,",
       "    fd_pct     NUMERIC NOT NULL,",
       "    estimated  BOOLEAN NOT NULL DEFAULT FALSE,",
       "    PRIMARY KEY (job, step_order)",
       ");",
       "DELETE FROM hexa_step;",
       "INSERT INTO app_setting (setting_key, setting_value, description) VALUES",
       "('sol_erda_piece_price', '6450000', '솔 에르다 조각 1개 시세(메소). 헥사 투자 비용 계산에 사용')",
       "ON CONFLICT (setting_key) DO NOTHING;", ""]
for job, path in out.items():
    vals = []
    for i, s in enumerate(path, 1):
        core = s["core"].replace("'", "''")
        vals.append(f"('{job}', {i}, '{core}', {s['a']}, {s['b']}, {s['e']}, {s['p']}, {s['fd'] * 100:.5f}, "
                    f"{'TRUE' if s['est'] else 'FALSE'})")
    sql.append("INSERT INTO hexa_step (job, step_order, core, lv_from, lv_to, erda, pieces, fd_pct, estimated) VALUES\n"
               + ",\n".join(vals) + ";")
(ROOT / "backend/src/main/resources/db/migration/V9__hexa_steps.sql").write_text("\n".join(sql) + "\n", encoding="utf-8")
for job, (n, f, q) in sorted(stats.items()):
    tot = 1.0
    for s in out[job]:
        tot *= 1 + s["fd"]
    print(f"{job:<14} 단계 {n:3} 추정 {f:3} 툴팁 {q:3}% 풀강 최종뎀 +{(tot - 1) * 100:.0f}%")
print(len(out), "직업")
