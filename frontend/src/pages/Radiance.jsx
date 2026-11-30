import { useEffect, useMemo, useState } from 'react'
import { useSearchParams } from 'react-router-dom'
import { api, formatMeso } from '../api.js'

const SLOTS = ['반지', '펜던트', '귀고리', '얼굴장식', '눈장식', '벨트', '뱃지', '포켓 아이템', '엠블렘', '기계 심장']
const JOBS = ['전사', '궁수', '법사', '도적', '해적']
const STARS = [0, 17, 18, 20, 21, 22]
const STORE_KEY = 'spec_radiance_tokens'

function loadTokens() {
  try {
    const v = JSON.parse(localStorage.getItem(STORE_KEY) || '[]')
    return Array.isArray(v) ? v : []
  } catch {
    return []
  }
}

function saveTokens(list) {
  try {
    localStorage.setItem(STORE_KEY, JSON.stringify(list))
  } catch {
    // 저장소를 쓸 수 없는 환경
  }
}

function conditionText(w) {
  const parts = [w.jobGroup || '전 직업', w.slot, `${w.minStar}성 이상`]
  if (w.minPct != null) parts.push(`주스탯 ${w.minPct}% 이상`)
  if (w.maxPrice != null) parts.push(`${formatMeso(w.maxPrice)} 이하`)
  return parts.join(' · ')
}

function MatchTable({ rows, empty }) {
  if (!rows || rows.length === 0) return <p className="muted small">{empty}</p>
  return (
    <div className="table-wrap">
      <table>
        <thead><tr><th>매물</th><th>부위</th><th>★</th><th>주스탯</th><th>가격</th><th>월드</th></tr></thead>
        <tbody>
          {rows.map((m, i) => (
            <tr key={m.listingId ?? i}>
              <td>{m.itemName}</td><td>{m.slot}</td><td>{m.starforce}</td>
              <td>{m.mainPct != null ? `${m.mainPct}%` : '-'}</td><td>{formatMeso(m.price)}</td><td>{m.world}</td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  )
}

function WatchCard({ token, onRemoved }) {
  const [data, setData] = useState(null)
  const [err, setErr] = useState('')
  const [copied, setCopied] = useState(false)

  const load = () => api.watch(token).then(setData).catch((e) => setErr(e.message))
  useEffect(() => { load() }, [token]) // eslint-disable-line react-hooks/exhaustive-deps

  if (err) {
    return (
      <div className="card watch-card">
        <p className="error-text">{err}</p>
        <button type="button" className="ghost" onClick={() => onRemoved(token)}>목록에서 빼기</button>
      </div>
    )
  }
  if (!data) return <div className="card watch-card muted">불러오는 중…</div>
  const w = data.watch
  const toggle = () => api.setWatchActive(token, !w.active).then(setData).catch((e) => setErr(e.message))
  const remove = () => {
    if (!window.confirm('이 알림을 삭제할까요? 기록도 함께 지워집니다.')) return
    api.deleteWatch(token).then(() => onRemoved(token)).catch((e) => setErr(e.message))
  }
  const copy = () => {
    navigator.clipboard?.writeText(data.manageUrl).then(() => { setCopied(true); setTimeout(() => setCopied(false), 1500) })
  }
  return (
    <div className={`card watch-card ${w.active ? '' : 'paused'}`}>
      <div className="watch-head">
        <div>
          <div className="watch-cond">{conditionText(w)}</div>
          <div className="muted small">
            {w.email ? `메일 ${w.email}` : '메일 없음 · 사이트에서 확인'} · 등록 {w.createdAt?.slice(0, 10)}
          </div>
        </div>
        <div className="watch-actions">
          <span className={`badge ${w.active ? 'good' : ''}`}>{w.active ? '알림 켜짐' : '일시정지'}</span>
          <button type="button" className="ghost" onClick={toggle}>{w.active ? '일시정지' : '다시 켜기'}</button>
          <button type="button" className="ghost" onClick={remove}>삭제</button>
        </div>
      </div>
      <div className="manage-link">
        <span className="muted small">관리 링크</span>
        <code>{data.manageUrl}</code>
        <button type="button" className="ghost" onClick={copy}>{copied ? '복사됨' : '복사'}</button>
      </div>
      <h4>이번 주 조건에 맞는 매물 {data.matches.length}건</h4>
      <MatchTable rows={data.matches} empty="이번 주 수집된 매물 중 조건에 맞는 것이 없습니다. 새로 들어오면 알림 기록에 남습니다." />
      {data.hits.length > 0 && (
        <>
          <h4>알림 기록</h4>
          <div className="table-wrap">
            <table>
              <thead><tr><th>발견</th><th>매물</th><th>★</th><th>주스탯</th><th>가격</th><th>메일</th></tr></thead>
              <tbody>
                {data.hits.map((h, i) => (
                  <tr key={i}>
                    <td className="small">{h.foundAt?.slice(0, 16).replace('T', ' ')}</td>
                    <td>{h.itemName}</td><td>{h.starforce}</td>
                    <td>{h.mainPct != null ? `${h.mainPct}%` : '-'}</td><td>{formatMeso(h.price)}</td>
                    <td className="small">{h.emailed ? '보냄' : '-'}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </>
      )}
    </div>
  )
}

export default function Radiance() {
  const [params, setParams] = useSearchParams()
  const [market, setMarket] = useState(null)
  const [slotFilter, setSlotFilter] = useState('')
  const [form, setForm] = useState({ email: '', jobGroup: '전사', slot: '반지', minStar: 22, minPct: '', maxPriceEok: '' })
  const [msg, setMsg] = useState(null)
  const [saving, setSaving] = useState(false)
  const [tokens, setTokens] = useState(loadTokens)

  useEffect(() => {
    api.radianceMarket().then(setMarket).catch(() => setMarket({ listings: [], mailEnabled: false }))
  }, [])

  useEffect(() => {
    const w = params.get('w')
    if (w && !tokens.includes(w)) {
      const next = [w, ...tokens]
      setTokens(next)
      saveTokens(next)
    }
  }, [params]) // eslint-disable-line react-hooks/exhaustive-deps

  const shown = useMemo(
    () => (market?.listings || []).filter((l) => !slotFilter || l.slot === slotFilter),
    [market, slotFilter]
  )

  const set = (k) => (e) => setForm((f) => ({ ...f, [k]: e.target.value }))

  const submit = (e) => {
    e.preventDefault()
    setSaving(true)
    setMsg(null)
    const eok = Number(String(form.maxPriceEok).replace(/[^0-9.]/g, ''))
    api.addWatch({
      email: form.email.trim() || null,
      jobGroup: form.jobGroup || null,
      slot: form.slot,
      minStar: Number(form.minStar),
      minPct: form.minPct === '' ? null : Number(form.minPct),
      maxPrice: eok > 0 ? Math.round(eok * 1e8) : null
    }).then((r) => {
      const next = [r.watch.token, ...tokens.filter((t) => t !== r.watch.token)]
      setTokens(next)
      saveTokens(next)
      setMsg({ text: r.message })
    }).catch((er) => setMsg({ text: er.message, error: true })).finally(() => setSaving(false))
  }

  const removeToken = (t) => {
    const next = tokens.filter((x) => x !== t)
    setTokens(next)
    saveTokens(next)
    if (params.get('w') === t) setParams({})
  }

  const mailEnabled = market?.mailEnabled

  return (
    <div className="stack">
      <section className="card radiance-hero">
        <div>
          <h2>광휘의 보스 세트 매물 알림</h2>
          <p className="muted">원하는 조건의 광휘 매물이 주간 시세에 들어오면 알려드립니다. 광휘는 가격 대비 효율이 극단적이라 템세팅 추천에서는 빼고, 알림으로만 다룹니다.</p>
        </div>
        <div className="radiance-status">
          <span className={`badge ${mailEnabled ? 'good' : ''}`}>{mailEnabled ? '메일 알림 사용 가능' : '사이트 알림 (메일 설정 전)'}</span>
          <span className="muted small">시세 수집일 {market?.latestWeek || '-'}</span>
        </div>
      </section>

      <section className="grid two">
        <form className="card form-grid" onSubmit={submit}>
          <h3 className="full">알림 만들기</h3>
          <label>직업군
            <select value={form.jobGroup} onChange={set('jobGroup')}>
              <option value="">전 직업</option>
              {JOBS.map((j) => <option key={j}>{j}</option>)}
            </select>
          </label>
          <label>부위
            <select value={form.slot} onChange={set('slot')}>
              {SLOTS.map((s) => <option key={s}>{s}</option>)}
            </select>
          </label>
          <label>최소 스타포스
            <select value={form.minStar} onChange={set('minStar')}>
              {STARS.map((s) => <option key={s} value={s}>{s === 0 ? '상관없음' : `${s}성 이상`}</option>)}
            </select>
          </label>
          <label>잠재 주스탯 % 이상 <span className="muted small">(올스탯 포함, 비우면 상관없음)</span>
            <input inputMode="decimal" value={form.minPct} onChange={set('minPct')} placeholder="예: 30" />
          </label>
          <label>가격 상한 (억) <span className="muted small">(비우면 상관없음)</span>
            <input inputMode="decimal" value={form.maxPriceEok} onChange={set('maxPriceEok')} placeholder="예: 300" />
          </label>
          <label>이메일 <span className="muted small">{mailEnabled ? '(넣으면 새 매물을 메일로 받음)' : '(메일 설정 후 발송, 지금은 선택)'}</span>
            <input type="email" value={form.email} onChange={set('email')} placeholder="name@example.com" />
          </label>
          <div className="full"><button type="submit" disabled={saving}>{saving ? '등록 중…' : '알림 등록'}</button></div>
          {msg && <p className={`full ${msg.error ? 'error-text' : 'ok-text'}`}>{msg.text}</p>}
          <p className="full muted small">알림은 운영자가 수집한 주간 시세 기준입니다. 경매장을 실시간으로 감시하지 않습니다. 등록하면 이 브라우저에 관리 링크가 저장되고, 다른 기기에서는 관리 링크로 열면 됩니다.</p>
        </form>

        <section className="card">
          <div className="value-head">
            <h3>이번 주 광휘 매물</h3>
            <select value={slotFilter} onChange={(e) => setSlotFilter(e.target.value)}>
              <option value="">전체 부위</option>
              {SLOTS.map((s) => <option key={s}>{s}</option>)}
            </select>
          </div>
          {shown.length === 0 ? (
            <p className="muted small">이번 주 수집된 광휘 매물이 없습니다. 알림을 등록해 두면 들어왔을 때 알려드립니다.</p>
          ) : (
            <div className="table-wrap">
              <table>
                <thead><tr><th>매물</th><th>부위</th><th>직업</th><th>★</th><th>주스탯</th><th>가격</th></tr></thead>
                <tbody>
                  {shown.map((l) => (
                    <tr key={l.id}><td>{l.itemName}</td><td>{l.slot}</td><td>{l.jobGroup}</td><td>{l.starforce}</td>
                      <td>{l.mainPct}%</td><td>{formatMeso(l.price)}</td></tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
        </section>
      </section>

      <section className="stack">
        <h3>내 알림 {tokens.length > 0 && <span className="muted small">{tokens.length}개</span>}</h3>
        {tokens.length === 0
          ? <p className="muted">아직 등록한 알림이 없습니다.</p>
          : tokens.map((t) => <WatchCard key={t} token={t} onRemoved={removeToken} />)}
      </section>
    </div>
  )
}
