import { useState } from 'react'
import { formatNumber } from '../api.js'

const STATUS_STYLE = {
  '솔플 여유컷': { bg: '#e3f4ea', fg: '#1f7a4d' },
  '솔플 가능': { bg: '#fdeedd', fg: '#b4621a' },
  '솔플 최소컷': { bg: '#fff6d6', fg: '#8a6a00' },
  '파티격 가능': { bg: '#e2ecfb', fg: '#2f5fb3' },
  '파티 최소컷': { bg: '#efe6fb', fg: '#6b3fb3' },
  '불가능': { bg: '#ececec', fg: '#555' },
  '컷 데이터 없음': { bg: '#ececec', fg: '#888' }
}

function ratioColor(r, row) {
  if (r == null) return 'var(--muted)'
  if (r >= row.minHigh) return '#2f5fb3'
  if (r >= row.minLow) return 'var(--ink)'
  return '#c0392b'
}

export function forceLabel(f) {
  if (!f || f.type === 'NONE') return null
  return f.type === 'ARC' ? '아케인' : '어센틱'
}

function forceTip(row) {
  const f = row.force
  const lines = [row.name]
  if (row.bossLevel) lines.push(`보스 레벨 ${row.bossLevel}${row.levelGap > 0 ? ` (내 캐릭터보다 ${row.levelGap} 높음)` : ''}`)
  if (f && f.type !== 'NONE') {
    lines.push(`${forceLabel(f)}포스 ${f.mine} / 요구 ${f.required} → 데미지 ×${f.factor} (컷 기준 최대 포스 대비 ×${f.relFactor})`)
    if (f.toNext) lines.push(`+${f.toNext} 올리면 ×${f.nextFactor}${row.ratioAtNextForce ? ` (배율 ${row.ratioAtNextForce}%)` : ''}`)
    if (f.toMax) lines.push(`+${f.toMax} 올리면 최대 ×${f.maxFactor}${row.ratioAtMaxForce ? ` (배율 ${row.ratioAtMaxForce}%)` : ''}`)
  }
  if (!row.forceVerified) lines.push('※ 요구 포스·레벨은 추정값입니다')
  if (row.partyNeeded) lines.push(`${row.partyNeeded}인 기준 ${row.status}`)
  return lines.join('\n')
}

export function BossCard({ row, party = 1 }) {
  const ratio = row.ratio == null ? null : Math.round(row.ratio * party * 10) / 10
  let label = `${row.status}${row.partyNeeded ? ` ${row.partyNeeded}인` : ''}`
  let key = row.status
  if (party > 1 && ratio != null) {
    key = ratio >= row.safeLow ? '솔플 여유컷' : ratio >= row.minHigh ? '솔플 가능' : ratio >= row.minLow ? '솔플 최소컷' : '불가능'
    label = `${party}인 ` + (key === '불가능' ? '미달' : key.replace('솔플 ', ''))
  }
  const style = STATUS_STYLE[key] || STATUS_STYLE['불가능']
  const f = row.force
  const forceLoss = f && f.factor < 1
  const forceRoom = f && f.type === 'AUT' && f.factor >= 1 && f.factor < 1.25
  const impossible = row.status === '불가능'
  return (
    <div className={`boss-card ${impossible ? 'impossible' : ''} ${row.destiny ? 'destiny' : ''}`} title={forceTip(row)}>
      <div className="boss-card-badges">
        {row.levelGap > 0 && <span className="bb red">LV</span>}
        {forceLoss && <span className="bb red">F</span>}
        {forceRoom && <span className="bb amber">F</span>}
        {f && f.factor > 1.2 && <span className="bb green">F</span>}
      </div>
      {row.icon ? <img src={row.icon} alt="" className="boss-card-icon" /> : <div className="boss-card-icon" />}
      <div className="boss-card-name">{row.name}</div>
      <div className="boss-chip" style={{ background: style.bg, color: style.fg }}>
        {label}
      </div>
      <div className="boss-card-x">{row.siteHwansan ? formatNumber(row.siteHwansan) : '-'}</div>
      <div className="boss-card-ratio" style={{ color: ratioColor(ratio, row) }}>
        {ratio == null ? '-' : `${ratio}%`}
      </div>
    </div>
  )
}

export default function BossBoard({ rows }) {
  const [view, setView] = useState('mine')
  const [destiny, setDestiny] = useState(true)
  let shown = rows.filter((r) => r.ratio != null)
  if (!destiny) shown = shown.filter((r) => !r.destiny)
  if (view === 'mine') shown = shown.filter((r) => r.ratio >= 15 && r.ratio <= 1000)
  return (
    <div className="stack">
      <div className="row between">
        <div className="seg">
          <button className={view === 'mine' ? 'on' : ''} onClick={() => setView('mine')}>내 기준보기</button>
          <button className={view === 'all' ? 'on' : ''} onClick={() => setView('all')}>전체 보기</button>
        </div>
        <label className="toggle small"><input type="checkbox" checked={destiny} onChange={(e) => setDestiny(e.target.checked)} />데스티니 확인</label>
      </div>
      <div className="legend small muted">
        <span><span className="bb red">F</span> 포스 부족으로 데미지 손실</span>
        <span><span className="bb amber">F</span> 어센틱 +50까지 올릴 여지</span>
        <span><span className="bb red">LV</span> 보스보다 레벨 낮음</span>
        <span>카드에 마우스를 올리면 포스·레벨 상세</span>
      </div>
      <div className="boss-grid">
        {shown.map((r) => <BossCard key={r.id} row={r} />)}
      </div>
      {shown.length === 0 && <p className="muted small">조건에 맞는 보스가 없습니다.</p>}
    </div>
  )
}
