import { useState } from 'react'
import { Link } from 'react-router-dom'
import { BossCard, forceLabel } from './BossBoard.jsx'

function ModeCard({ mode, name }) {
  const [party, setParty] = useState(mode.partyOptions[0])
  const rows = mode.bosses
  const reachedAll = rows.length > 0 && rows.every((r) => r.ratio != null && r.ratio * Math.min(party, r.maxParty) >= r.minLow)
  const advice = rows.filter((r) => r.force && r.force.toMax && r.force.factor < r.force.maxFactor)
  return (
    <div className={`mode-card ${reachedAll ? 'ok' : ''}`}>
      <div className="mode-head">
        <div>
          <h4>{mode.name}</h4>
          <span className="muted small">{mode.description}</span>
        </div>
        <span className={`badge ${reachedAll ? 'good' : 'warn'}`}>{reachedAll ? '최소컷 달성' : '미달'}</span>
      </div>
      {mode.partyOptions.length > 1 && (
        <div className="seg small">
          {mode.partyOptions.map((p) => (
            <button key={p} className={party === p ? 'on' : ''} onClick={() => setParty(p)}>{p === 1 ? '솔플' : `${p}인`}</button>
          ))}
        </div>
      )}
      <div className="mode-bosses">
        {rows.map((r) => <BossCard key={r.id} row={r} party={Math.min(party, r.maxParty)} />)}
      </div>
      {advice.length > 0 && (
        <ul className="force-advice small">
          {advice.map((r) => (
            <li key={r.id}>
              <strong>{r.name}</strong> {forceLabel(r.force)}포스 {r.force.mine}/{r.force.required}
              {r.force.factor < 1 ? ' — 요구치 미달, 포스부터 올리세요. ' : ' — '}
              +{r.force.toMax} 올리면 데미지 ×{r.force.factor} → ×{r.force.maxFactor}
              {r.ratioAtMaxForce && <> (배율 {Math.round(r.ratio * Math.min(party, r.maxParty) * 10) / 10}% → {Math.round(r.ratioAtMaxForce * Math.min(party, r.maxParty) * 10) / 10}%)</>}
            </li>
          ))}
        </ul>
      )}
      <Link className="button small" to={`/c/${encodeURIComponent(name)}/recommend?mode=${mode.id}&party=${party}`}>이 모드로 템세팅 추천</Link>
    </div>
  )
}

export default function ModePanel({ modes, name }) {
  if (!modes?.length) return null
  return (
    <div className="mode-grid">
      {modes.map((m) => <ModeCard key={m.id} mode={m} name={name} />)}
    </div>
  )
}
