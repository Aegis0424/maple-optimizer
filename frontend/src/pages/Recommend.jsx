import { useEffect, useState } from 'react'
import { Link, useParams, useSearchParams } from 'react-router-dom'
import { api, formatMeso, formatNumber } from '../api.js'
import { FloatingTooltip } from '../components/ItemTooltip.jsx'

function TargetChips({ list }) {
  if (!list || list.length === 0) return null
  return (
    <div className="target-chips">
      {list.map((t) => (
        <span key={t.bossId} className={`target-chip ${t.reached ? 'ok' : ''}`}>
          {t.icon && <img src={t.icon} alt="" />}
          {t.name}{t.party > 1 ? ` ${t.party}인` : ''} <strong>{t.ratio}%</strong> / {t.target}%
          {t.forceFactor < 1 && <em> 최대 포스 대비 ×{t.forceFactor}</em>}
          {t.members && <span className="muted"> (나 {t.mine}% + {t.members.map((m) => `${m.name} ${m.ratio}%`).join(' + ')})</span>}
        </span>
      ))}
    </div>
  )
}

function ListingTooltip({ c, x, y }) {
  if (c.detail) {
    let raw = null
    try { raw = typeof c.detail === 'string' ? JSON.parse(c.detail) : c.detail } catch { raw = null }
    if (raw) {
      return <FloatingTooltip item={{ raw: { ...raw, item_icon: c.toIcon }, slot: c.slot, setName: c.setName }} x={x} y={y} />
    }
  }
  const st = c.toStats || {}
  const left = Math.min(x + 16, window.innerWidth - 280)
  const top = Math.min(y + 16, window.innerHeight - 220)
  return (
    <div className="tt-float" style={{ left, top }}>
      <div className="tt" style={{ width: 260 }}>
        {c.starforce > 0 && <div className="tt-star-group" style={{ textAlign: 'center' }}><span className="on">{'★'.repeat(Math.min(c.starforce, 25))}</span></div>}
        <div className="tt-name">{c.to}</div>
        <div className="tt-sub">경매장 매물 · {formatMeso(c.price)}</div>
        <div className="tt-head">
          <div className="tt-icon">{c.toIcon && <img src={c.toIcon} alt="" />}</div>
          <div className="tt-meta">
            <div>장비분류 : {c.slot}</div>
            {c.setName && <div>세트 : {c.setName}</div>}
            <div>월드 : {c.world}</div>
          </div>
        </div>
        <div className="tt-section">
          <div className="tt-line">주스탯 +{st.main ?? 0}</div>
          <div className="tt-line">주스탯 +{st.mainPct ?? 0}% (잠재·에디·올스탯 합)</div>
          <div className="tt-line">공/마 +{st.atk ?? 0}{st.atkPct ? ` · 공/마 +${st.atkPct}%` : ''}</div>
          {st.boss ? <div className="tt-line">보스 데미지 +{st.boss}%</div> : null}
          {st.cd ? <div className="tt-line">크리티컬 데미지 +{st.cd}%</div> : null}
          {st.ied ? <div className="tt-line">방어율 무시 +{st.ied}%</div> : null}
        </div>
      </div>
    </div>
  )
}

function Switch({ on, onChange, label }) {
  return (
    <button type="button" role="switch" aria-checked={on} aria-label={label}
      className={`switch ${on ? 'on' : ''}`} onClick={() => onChange(!on)}><i /></button>
  )
}

function PlanCard({ plan, index, currentItems, requestBody, focus }) {
  const [tariff, setTariff] = useState({})
  const [on, setOn] = useState(() => Object.fromEntries(plan.changes.map((c) => [c.slot, true])))
  const [hexaOn, setHexaOn] = useState(true)
  const [evalResult, setEvalResult] = useState(null)
  const [evaluating, setEvaluating] = useState(false)
  const [hover, setHover] = useState(null)

  useEffect(() => {
    if (!focus) {
      setOn(Object.fromEntries(plan.changes.map((c) => [c.slot, true])))
      setHexaOn(true)
      return
    }
    const keys = new Set(focus.changes.map((c) => `${c.slot}:${c.listingId}`))
    const hit = plan.changes.some((c) => keys.has(`${c.slot}:${c.listingId}`)) || (focus.hexaSteps > 0 && plan.hexaSteps > 0)
    if (!hit) return
    setOn(Object.fromEntries(plan.changes.map((c) => [c.slot, keys.has(`${c.slot}:${c.listingId}`)])))
    setHexaOn(focus.hexaSteps > 0)
  }, [focus, plan])

  const allOn = plan.changes.every((c) => on[c.slot]) && (plan.hexaSteps === 0 || hexaOn)
  const selected = plan.changes.filter((c) => on[c.slot])
  const itemCost = selected.reduce((s, c) => s + (c.cost ?? c.price), 0)
  const tariffSum = selected.reduce((s, c) => s + (tariff[c.listingId] ? Math.round(c.price * 0.1) : 0), 0)
  const selectedCost = itemCost + (hexaOn ? plan.hexaCost || 0 : 0) + tariffSum
  const fullCost = plan.totalCost + plan.changes.reduce((s, c) => s + (tariff[c.listingId] ? Math.round(c.price * 0.1) : 0), 0)

  useEffect(() => {
    if (allOn || !requestBody) { setEvalResult(null); return undefined }
    setEvaluating(true)
    const t = setTimeout(() => {
      api.recommend({
        ...requestBody,
        selection: selected.map((c) => ({ slot: c.slot, listingId: c.listingId })),
        selectionHexaSteps: hexaOn ? plan.hexaSteps : 0
      }).then(setEvalResult).catch(() => setEvalResult(null)).finally(() => setEvaluating(false))
    }, 300)
    return () => clearTimeout(t)
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [on, hexaOn])

  const ratioShown = allOn ? (plan.bossRatios?.length > 1 ? plan.achievement : plan.ratioAfter)
    : evalResult ? (plan.bossRatios?.length > 1 ? evalResult.achievement : evalResult.ratio) : null
  const reachedShown = allOn ? plan.reached : evalResult?.reached

  return (
    <div className={`card plan ${plan.reached ? 'reached' : ''}`}>
      <div className="plan-head">
        <div>
          <span className="muted small">추천 {index + 1}</span>
          <h3>{plan.pattern}</h3>
        </div>
        <span className={`badge ${plan.reached ? 'good' : 'warn'}`}>{plan.reached ? '목표 달성' : '목표 미달'}</span>
      </div>
      <div className="swap-strip">
        {plan.changes.map((c) => (
          <div key={c.slot} role="button" tabIndex={0} aria-pressed={!!on[c.slot]}
            className={`swap toggleable ${on[c.slot] ? '' : 'off'}`}
            title={`${c.from} → ${c.to} · 눌러서 구매 ${on[c.slot] ? '끄기' : '켜기'}`}
            onClick={() => setOn((o) => ({ ...o, [c.slot]: !o[c.slot] }))}
            onKeyDown={(e) => { if (e.key === 'Enter' || e.key === ' ') { e.preventDefault(); setOn((o) => ({ ...o, [c.slot]: !o[c.slot] })) } }}>
            <span className={`swap-check ${on[c.slot] ? 'on' : ''}`} aria-hidden="true">{on[c.slot] ? '✓' : ''}</span>
            <div className="swap-icons">
              <span className="swap-icon from">{c.fromIcon ? <img src={c.fromIcon} alt="" /> : <em>{c.slot}</em>}</span>
              <span className="swap-arrow">→</span>
              <span className="swap-icon to">{c.toIcon ? <img src={c.toIcon} alt="" /> : <em>{c.slot}</em>}</span>
            </div>
            <div className="swap-label">{c.slot}{c.starforce ? ` ★${c.starforce}` : ''}</div>
            <div className="swap-name">{c.to}</div>
            {c.gainPct != null && <div className="muted small">배율 +{c.gainPct}%p</div>}
          </div>
        ))}
        {plan.hexaSteps > 0 && (
          <div role="button" tabIndex={0} aria-pressed={hexaOn} className={`swap toggleable ${hexaOn ? '' : 'off'}`}
            title={`눌러서 헥사 투자 ${hexaOn ? '끄기' : '켜기'}`}
            onClick={() => setHexaOn((v) => !v)}
            onKeyDown={(e) => { if (e.key === 'Enter' || e.key === ' ') { e.preventDefault(); setHexaOn((v) => !v) } }}>
            <span className={`swap-check ${hexaOn ? 'on' : ''}`} aria-hidden="true">{hexaOn ? '✓' : ''}</span>
            <div className="swap-icons"><span className="swap-icon to"><img src="/sol-erda-fragment.png" alt="솔 에르다 조각" /></span></div>
            <div className="swap-label">헥사 {plan.hexaSteps}단계 · 최종뎀 +{plan.hexaFdPct}%</div>
            <div className="swap-name">조각 {formatNumber(plan.hexaFragments)}개</div>
          </div>
        )}
      </div>
      <div className="kpis">
        <div>
          <span>{allOn ? '총비용' : '선택한 장비 비용'}</span>
          <strong>{formatMeso(selectedCost)}{!allOn && <small className="muted"> / 전체 {formatMeso(fullCost)}</small>}</strong>
        </div>
        <div>
          <span>{allOn ? (plan.bossRatios?.length > 1 ? '달성도(가장 모자란 보스)' : '배율') : '선택 시 ' + (plan.bossRatios?.length > 1 ? '달성도' : '배율')}</span>
          <strong>{evaluating && !allOn ? '계산 중…' : ratioShown != null ? `${ratioShown}%` : '-'}</strong>
        </div>
        {!allOn && reachedShown != null && !evaluating && (
          <div><span>목표</span><strong className={reachedShown ? 'ok-text' : 'need'}>{reachedShown ? '달성' : '미달'}</strong></div>
        )}
      </div>
      {!allOn && evalResult && evalResult.valid === false && (
        <p className="small warn">선택한 조합은 여명 1·3세트이거나 같은 반지·펜던트가 겹칩니다. 세트 효과가 애매해집니다.</p>
      )}
      {plan.bossRatios?.length > 1 && allOn && <TargetChips list={plan.bossRatios} />}
      {!allOn && evalResult?.targets?.length > 1 && <TargetChips list={evalResult.targets} />}
      {tariffSum > 0 && <p className="muted small">관세 포함 {formatMeso(tariffSum)} (메이플포인트로 지불)</p>}
      <div className="table-wrap">
        <table>
          <thead><tr><th>구매</th><th>부위</th><th>현재</th><th>교체 매물</th><th>★</th><th>월드</th><th>가위</th><th>가격</th><th>관세</th></tr></thead>
          <tbody>
            {plan.changes.map((c) => (
              <tr key={c.slot} className={on[c.slot] ? '' : 'row-off'}>
                <td><Switch on={!!on[c.slot]} label={`${c.slot} 구매`} onChange={(v) => setOn((o) => ({ ...o, [c.slot]: v }))} /></td>
                <td>{c.slot}</td>
                <td>
                  <div className="row-item from">
                    <span className="swap-icon from hoverable"
                      onMouseEnter={(e) => currentItems?.[c.slot] && setHover({ kind: 'cur', item: currentItems[c.slot], x: e.clientX, y: e.clientY })}
                      onMouseMove={(e) => currentItems?.[c.slot] && setHover({ kind: 'cur', item: currentItems[c.slot], x: e.clientX, y: e.clientY })}
                      onMouseLeave={() => setHover(null)}>
                      {c.fromIcon ? <img src={c.fromIcon} alt="" /> : <em>{c.slot}</em>}
                    </span>
                    <span className="row-item-name muted small">{c.from}</span>
                  </div>
                </td>
                <td>
                  <div className="row-item">
                    <span className="swap-icon to hoverable"
                      onMouseEnter={(e) => setHover({ kind: 'listing', c, x: e.clientX, y: e.clientY })}
                      onMouseMove={(e) => setHover({ kind: 'listing', c, x: e.clientX, y: e.clientY })}
                      onMouseLeave={() => setHover(null)}>
                      {c.toIcon ? <img src={c.toIcon} alt="" /> : <em>{c.slot}</em>}
                    </span>
                    <div className="row-item-body">
                      <div className="row-item-name">{c.to}{c.nostar && <span className="badge">노스타</span>}</div>
                      <StatDelta from={c.fromStats} to={c.toStats} />
                      {c.gainPct != null && <div className="muted small">이 교체만으로 배율 {c.gainPct >= 0 ? '+' : ''}{c.gainPct}%p</div>}
                    </div>
                  </div>
                </td>
                <td>{c.starforce}</td>
                <td>{c.world}</td>
                <td>{c.scissors >= 255 ? '' : c.scissors}</td>
                <td className="price-cell">
                  {formatMeso(c.price)}
                  {c.extraCost > 0 && (
                    <div className="small muted">
                      + 기대 강화비 {formatMeso(c.extraCost)}
                      {c.extraCostNormal > c.extraCost && <> (평소 {formatMeso(c.extraCostNormal)}, 썬데이로 {formatMeso(c.extraCostNormal - c.extraCost)} 절약)</>}
                    </div>
                  )}
                </td>
                <td>
                  {c.otherWorld ? (
                    <label className="toggle small">
                      <input type="checkbox" checked={!!tariff[c.listingId]}
                        onChange={(e) => setTariff((t) => ({ ...t, [c.listingId]: e.target.checked }))} />
                      +10%
                    </label>
                  ) : <span className="muted small">같은 월드</span>}
                </td>
              </tr>
            ))}
            {plan.hexaSteps > 0 && (
              <tr className={hexaOn ? '' : 'row-off'}>
                <td><Switch on={hexaOn} label="헥사 투자" onChange={setHexaOn} /></td>
                <td><img className="inline-icon" src="/sol-erda-fragment.png" alt="" /> 헥사</td><td className="muted small">-</td>
                <td>
                  {plan.hexaDetail.map((h) => `${h.core} ${h.from}→${h.to}`).join(', ')}
                  <div className="muted small">조각 {formatNumber(plan.hexaFragments)}개 · 기운 {formatNumber(plan.hexaErda)}개 · 최종뎀 +{plan.hexaFdPct}%</div>
                </td>
                <td>-</td><td>-</td><td>-</td><td className="price-cell">{formatMeso(plan.hexaCost)}</td><td>-</td>
              </tr>
            )}
          </tbody>
        </table>
      </div>
      <div className="chips">
        {Object.entries(plan.setCounts || {}).map(([k, v]) => <span key={k} className="chip">{k} {v}세트</span>)}
      </div>
      {hover?.kind === 'cur' && <FloatingTooltip item={hover.item} x={hover.x} y={hover.y} />}
      {hover?.kind === 'listing' && <ListingTooltip c={hover.c} x={hover.x} y={hover.y} />}
    </div>
  )
}

function ValueCards({ cards, onPick, picked }) {
  if (!cards || cards.length === 0) return null
  return (
    <section className="card">
      <div className="value-head">
        <h3>가성비 순위 <span className="muted small">지금 장비에서 1억당 배율 상승</span></h3>
        {picked && <button type="button" className="ghost" onClick={() => onPick(null)}>전체 다시 켜기</button>}
      </div>
      <div className="value-grid">
        {cards.map((v, i) => (
          <button type="button" key={i} className={`value-card ${i === 0 ? 'top' : ''} ${picked === v ? 'picked' : ''}`} onClick={() => onPick(v)}>
            <span className="value-rank">{i + 1}위</span>
            <span className="value-icons">
              {v.kind === 'hexa'
                ? <img src="/sol-erda-fragment.png" alt="" />
                : v.changes.map((c) => (c.toIcon ? <img key={c.slot} src={c.toIcon} alt="" /> : <em key={c.slot}>{c.slot}</em>))}
            </span>
            <span className="value-title">{v.title}</span>
            <span className="value-detail">{v.detail}</span>
            <span className="value-eff">+{v.perEok}%p / 억</span>
            <span className="value-meta">{formatMeso(v.cost)} · 배율 +{v.gainPct}%p</span>
          </button>
        ))}
      </div>
      <p className="muted small">카드를 누르면 아래 추천에서 그 교체만 켠 상태로 비용과 배율을 다시 보여줍니다. 추천 조합에 없는 교체면 바뀌지 않습니다.</p>
    </section>
  )
}

const DELTA_FIELDS = [
  ['main', '주스탯', ''],
  ['mainPct', '주스탯', '%'],
  ['atk', '공/마', ''],
  ['atkPct', '공/마', '%'],
  ['boss', '보공', '%'],
  ['cd', '크뎀', '%'],
  ['ied', '방무', '%']
]

function StatDelta({ from, to }) {
  if (!to) return null
  const items = DELTA_FIELDS.map(([k, label, unit]) => {
    const d = Math.round(((to[k] || 0) - (from?.[k] || 0)) * 10) / 10
    return { k, label, unit, d }
  }).filter((x) => x.d !== 0)
  if (items.length === 0) return <div className="delta-line muted small">스탯 변화 없음</div>
  return (
    <div className="delta-line">
      {items.map((x) => (
        <span key={x.k} className={`delta ${x.d > 0 ? 'up' : 'down'}`}>
          {x.label} {x.d > 0 ? '+' : ''}{x.d}{x.unit}
        </span>
      ))}
    </div>
  )
}

const CUT_OPTIONS = Array.from({ length: 20 }, (_, i) => (i + 1) * 10)
const CUT_NAMES = { 90: '최소컷', 110: '솔플 가능', 200: '여유컷' }
const cutLabel = (c) => {
  if (/^\d+$/.test(String(c))) return `컷 ${c}%${CUT_NAMES[c] ? ` (${CUT_NAMES[c]})` : ''}`
  return { MIN: '최소컷', POSSIBLE: '솔플 가능', SAFE: '여유컷' }[c] || c
}

export default function Recommend() {
  const { name } = useParams()
  const [params] = useSearchParams()
  const [bosses, setBosses] = useState([])
  const [modes, setModes] = useState([])
  const [form, setForm] = useState({
    target: params.get('mode') ? `m:${params.get('mode')}` : '',
    cutType: '90',
    partySize: Number(params.get('party') || 1),
    presetNo: params.get('preset') || '',
    includeCash: false,
    plusActive: false,
    nostar: false,
    includeHexa: false,
    hexaCap: '',
    sundayEvent: false,
    members: ''
  })
  const [result, setResult] = useState(null)
  const [lastBody, setLastBody] = useState(null)
  const [picked, setPicked] = useState(null)
  const [error, setError] = useState('')
  const [loading, setLoading] = useState(false)
  const [anchor, setAnchor] = useState(undefined)
  const [anchorInput, setAnchorInput] = useState('')
  const [anchorMsg, setAnchorMsg] = useState('')

  useEffect(() => {
    api.anchor(name).then((a) => setAnchor(a.siteHwansan ? a : null)).catch(() => setAnchor(null))
  }, [name])

  const saveAnchor = (e) => {
    e.preventDefault()
    const v = Number(String(anchorInput).replace(/[^0-9]/g, ''))
    if (!v) return
    setAnchorMsg('저장 중…')
    api.saveAnchor(name, v)
      .then(() => api.anchor(name))
      .then((a) => { setAnchor(a.siteHwansan ? a : null); setAnchorMsg(''); setAnchorInput('') })
      .catch((err) => setAnchorMsg(err.message))
  }

  useEffect(() => {
    Promise.all([api.bosses(), api.modes()]).then(([list, ms]) => {
      setBosses(list)
      setModes(ms)
      setForm((f) => (f.target ? f : { ...f, target: ms[0] ? `m:${ms[0].id}` : (list.find((b) => b.h100) ? `b:${list.find((b) => b.h100).id}` : '') }))
    }).catch((e) => setError(e.message))
  }, [])

  const selectedMode = form.target.startsWith('m:') ? modes.find((m) => `m:${m.id}` === form.target) : null
  const selectedBoss = form.target.startsWith('b:') ? bosses.find((b) => `b:${b.id}` === form.target) : null
  const partyOptions = selectedMode ? selectedMode.partyOptions : Array.from({ length: selectedBoss?.maxParty || 6 }, (_, i) => i + 1)
  useEffect(() => {
    if (partyOptions.length && !partyOptions.includes(Number(form.partySize))) {
      setForm((f) => ({ ...f, partySize: partyOptions[0] }))
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [form.target, modes, bosses])

  const set = (k) => (e) => {
    const v = e.target.type === 'checkbox' ? e.target.checked : e.target.value
    setForm((f) => ({ ...f, [k]: v }))
  }

  const submit = (e) => {
    e.preventDefault()
    setLoading(true)
    setError('')
    setResult(null)
    setPicked(null)
    const body = {
      characterName: name,
      presetNo: form.presetNo ? Number(form.presetNo) : null,
      bossId: selectedBoss ? selectedBoss.id : null,
      modeId: selectedMode ? selectedMode.id : null,
      sundayEvent: form.sundayEvent,
      partyMembers: form.members.split(/[,\s]+/).map((x) => x.trim()).filter(Boolean),
      cutType: form.cutType,
      partySize: Number(form.partySize),
      includeCash: form.includeCash,
      plusActive: form.plusActive,
      nostar: form.nostar,
      includeHexa: form.includeHexa,
      hexaPieceCap: form.includeHexa && form.hexaCap ? Number(String(form.hexaCap).replace(/[^0-9]/g, '')) || null : null,
      maxPlans: 3
    }
    setLastBody(body)
    api.recommend(body).then(setResult).catch((e2) => setError(e2.message)).finally(() => setLoading(false))
  }

  return (
    <div className="stack">
      <p><Link to={`/c/${encodeURIComponent(name)}`}>← {name}</Link></p>
      {anchor === null && (
        <form className="card anchor-gate anchor-form" onSubmit={saveAnchor}>
          <div className="full">
            <strong>헥사환산을 먼저 입력해 주세요.</strong>
            <p className="muted small">메이플스카우터에서 확인한 내 헥사환산을 넣으면, 보스 배율과 추천이 그 값에서 시작합니다.</p>
          </div>
          <label className="small">헥사환산
            <input inputMode="numeric" placeholder="예: 76986" value={anchorInput} onChange={(e) => setAnchorInput(e.target.value)} />
          </label>
          <button type="submit">입력</button>
          {anchorMsg && <span className="muted small">{anchorMsg}</span>}
        </form>
      )}
      {anchor && (
        <div className="anchor-line">
          <span className="anchor-label">헥사환산</span>
          <strong className="anchor-value">{formatNumber(anchor.siteHwansan)}</strong>
          <span className="muted small">입력값 기준 ({anchor.createdAt.slice(0, 10)}) · 수정은 캐릭터 화면에서</span>
        </div>
      )}
      <form className="card form-grid" onSubmit={submit}>
        <h2 className="full">템세팅 추천</h2>
        <label>목표
          <select value={form.target} onChange={set('target')} required>
            <option value="" disabled>선택</option>
            <optgroup label="주요 모드">
              {modes.map((m) => <option key={m.id} value={`m:${m.id}`}>{m.name} ({m.partyOptions.map((p) => (p === 1 ? '솔플' : `${p}인`)).join('/')})</option>)}
            </optgroup>
            <optgroup label="보스 하나">
              {bosses.map((b) => (
                <option key={b.id} value={`b:${b.id}`} disabled={!b.h100}>
                  {b.difficulty} {b.name}{!b.h100 ? ' (컷 데이터 없음)' : ''}
                </option>
              ))}
            </optgroup>
          </select>
        </label>
        <label>컷 기준
          <select value={form.cutType} onChange={set('cutType')}>
            {CUT_OPTIONS.map((p) => <option key={p} value={String(p)}>{p}%{CUT_NAMES[p] ? ` · ${CUT_NAMES[p]}` : ''}</option>)}
          </select>
        </label>
        <label>파티 인원 <span className="muted small">(나와 같은 스펙 가정)</span>
          <select value={form.partySize} onChange={(e) => setForm((f) => ({ ...f, partySize: e.target.value, members: Number(e.target.value) === 1 ? '' : f.members }))}>
            {partyOptions.map((n) => <option key={n} value={n}>{n === 1 ? '솔플' : `${n}인`}</option>)}
          </select>
        </label>
        <label className="full">실제 파티원 닉네임 <span className="muted small">(쉼표로 구분, 입력하면 같은 스펙 가정 대신 파티원 실제 배율을 더해 계산)</span>
          <input value={form.members} onChange={set('members')} disabled={Number(form.partySize) === 1}
            placeholder={Number(form.partySize) === 1 ? '솔플은 파티원을 입력하지 않습니다' : '예: 얼왕문도, 증오하는문도'} />
        </label>
        <label>장비 프리셋
          <select value={form.presetNo} onChange={set('presetNo')}>
            <option value="">현재 착용</option>
            <option value="1">1</option><option value="2">2</option><option value="3">3</option>
          </select>
        </label>
        <div className="full toggles">
          <label className="toggle"><input type="checkbox" checked={form.includeCash} onChange={set('includeCash')} />캐시 옵션 (마스터라벨 5부위 + 플러스)</label>
          <label className="toggle"><input type="checkbox" checked={form.plusActive} onChange={set('plusActive')} />마스터라벨 플러스 사용 중</label>
          <label className="toggle"><input type="checkbox" checked={form.nostar} onChange={set('nostar')} />노스타 잠재완성 매물 포함 (아케인·에테르넬)</label>
          <label className="toggle"><input type="checkbox" checked={form.includeHexa} onChange={set('includeHexa')} />헥사 조각 투자도 비교</label>
          <label className="toggle"><input type="checkbox" checked={form.sundayEvent} onChange={set('sundayEvent')} />썬데이 샤이닝 스타포스 적용 (노스타 강화비 30% 할인·21성 이하 파괴 30% 감소·복구 20% 할인)</label>
        </div>
        {form.includeHexa && (
          <label className="full hexa-cap">
            <span><img className="inline-icon" src="/sol-erda-fragment.png" alt="" /> 솔 에르다 조각 투자 상한 (개)</span>
            <input inputMode="numeric" value={form.hexaCap} onChange={set('hexaCap')} placeholder="예: 3000 · 비우면 장비와 효율 순서로 섞어서 계산" />
            <span className="muted small">입력하면 그 개수 안에서 스카우터 추천 순서대로 헥사를 먼저 올리고, 남은 부족분을 장비로 채웁니다.</span>
          </label>
        )}
        <div className="full"><button type="submit" disabled={loading || !form.target || !anchor}>{loading ? '계산 중…' : '추천 받기'}</button></div>
      </form>

      {error && <div className="card error">{error}</div>}

      {result && (
        <>
          <section className="card">
            <div className="kpis">
              {result.targetsBefore?.length > 1
                ? <div><span>현재 달성도</span><strong>{result.achievementBefore}%</strong></div>
                : <div><span>현재 배율</span><strong>{result.ratioBefore}%</strong></div>}
              <div><span>목표</span><strong>{result.targetRatio}~{result.targetRatioHigh}%</strong></div>
              <div><span>시세 수집일</span><strong>{result.latestWeek || '-'}</strong></div>
            </div>
            <p className="muted small">{result.mode ? result.mode.name : result.boss.name} · {result.partyMembers?.length ? `실제 파티(나 + ${result.partyMembers.join(', ')})` : result.partySize === 1 ? '솔플' : `${result.partySize}인`}{result.sundayEvent ? ' · 샤이닝 스타포스 적용' : ''} · {cutLabel(result.cutType)} · 거래 그룹 1 최저가</p>
            <TargetChips list={result.targetsBefore} />
            {result.cash && (
              <p>캐시 옵션 적용 시 배율 <strong>{result.cash.ratioWithCash}%</strong>, 캐시 비용 약 <strong>{formatNumber(result.cash.krw)}원</strong> (메소 비용과 별도)</p>
            )}
            {result.message && <p><strong>{result.message}</strong></p>}
            {result.warnings?.length > 0 && (
              <ul className="warnings">{result.warnings.map((w) => <li key={w}>{w}</li>)}</ul>
            )}
          </section>
          <ValueCards cards={result.valueCards} picked={picked} onPick={setPicked} />
          <div className="stack">
            {result.plans.map((p, i) => (
              <PlanCard key={`${i}-${p.pattern}`} plan={p} index={i} currentItems={result.currentItems}
                requestBody={lastBody} focus={picked} />
            ))}
          </div>
        </>
      )}
    </div>
  )
}
