import { useEffect, useRef, useState } from 'react'
import { Link, useParams } from 'react-router-dom'
import { api, formatMeso, formatNumber } from '../api.js'
import JsonView from '../components/JsonView.jsx'
import ItemCard from '../components/ItemCard.jsx'
import { FloatingTooltip } from '../components/ItemTooltip.jsx'
import BossBoard from '../components/BossBoard.jsx'
import ModePanel from '../components/ModePanel.jsx'

const TABS = [
  { key: 'union', label: '유니온', endpoints: ['user/union', 'user/union-raider'] },
  { key: 'champion', label: '챔피언·아티팩트', endpoints: ['user/union-champion', 'user/union-artifact'] },
  { key: 'link', label: '링크스킬', endpoints: ['character/link-skill'] },
  { key: 'hexa', label: '헥사', endpoints: ['character/hexamatrix', 'character/hexamatrix-stat'] },
  { key: 'hyper', label: '하이퍼·어빌', endpoints: ['character/hyper-stat', 'character/ability'] },
  { key: 'symbol', label: '심볼', endpoints: ['character/symbol-equipment'] },
  { key: 'pet', label: '펫', endpoints: ['character/pet-equipment'] },
  { key: 'cash', label: '캐시 장비', endpoints: ['character/cashitem-equipment'] },
  { key: 'etc', label: '기타', endpoints: ['character/other-stat', 'character/android-equipment', 'character/dojang', 'character/propensity', 'character/popularity', 'character/ring-exchange-skill-equipment', 'character/vmatrix', 'character/beauty-equipment', 'character/skill'] }
]

export default function Character() {
  const { name } = useParams()
  const [preset, setPreset] = useState(null)
  const [data, setData] = useState(null)
  const [error, setError] = useState('')
  const [loading, setLoading] = useState(false)
  const [tab, setTab] = useState(null)
  const [tabData, setTabData] = useState({})
  const [hover, setHover] = useState(null)
  const [anchorInput, setAnchorInput] = useState('')
  const [anchorMsg, setAnchorMsg] = useState('')
  const ctaRef = useRef(null)
  const [ctaVisible, setCtaVisible] = useState(true)
  const recommendUrl = `/c/${encodeURIComponent(name)}/recommend${preset ? `?preset=${preset}` : ''}`

  useEffect(() => {
    const el = ctaRef.current
    if (!el || typeof IntersectionObserver === 'undefined') return undefined
    const io = new IntersectionObserver(([e]) => setCtaVisible(e.isIntersecting), { threshold: 0 })
    io.observe(el)
    return () => io.disconnect()
  })

  const saveAnchor = (e) => {
    e.preventDefault()
    const v = Number(String(anchorInput).replace(/[^0-9]/g, ''))
    if (!v) return
    setLoading(true)
    api.saveAnchor(name, v)
      .then(() => { setAnchorInput(''); setAnchorMsg('헥사환산을 저장했습니다.'); load() })
      .catch((err) => { setAnchorMsg(err.message); setLoading(false) })
  }

  const removeAnchor = () => {
    setLoading(true)
    api.deleteAnchor(name)
      .then(() => { setAnchorMsg('입력값을 삭제했습니다.'); load() })
      .catch((err) => { setAnchorMsg(err.message); setLoading(false) })
  }

  const load = (refresh = false) => {
    setLoading(true)
    setError('')
    api.summary(name, preset, refresh)
      .then((d) => setData(d))
      .catch((e) => setError(e.message))
      .finally(() => setLoading(false))
  }

  useEffect(() => {
    load(false)
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [name, preset])

  const openTab = async (t) => {
    setTab(t.key)
    if (tabData[t.key]) return
    const result = {}
    for (const ep of t.endpoints) {
      try {
        result[ep] = await api.raw(name, ep)
      } catch (e) {
        result[ep] = { 오류: e.message }
      }
    }
    setTabData((prev) => ({ ...prev, [t.key]: result }))
  }

  if (error) return <div className="card error">{error}</div>
  if (!data) return <p className="muted">{loading ? '불러오는 중…' : ''}</p>

  const b = data.basic || {}
  const w = data.window || {}
  const chartRows = (data.bosses || []).filter((x) => x.ratio !== undefined)

  return (
    <div className="stack">
      {data.demoData && <div className="banner warn">데모 시세·데모 보스 컷이 들어 있습니다. 실제 값이 아닙니다.</div>}
      <section className="card profile">
        {b.character_image && (
          <div className="avatar-wrap">
            <img src={b.character_image} alt="" className="avatar-img"
              onLoad={(e) => { if (e.currentTarget.naturalWidth <= 128) e.currentTarget.classList.add('x2') }} />
          </div>
        )}
        <div className="grow">
          <h2>{b.character_name} <span className="muted small">Lv.{b.character_level} {b.character_class} · {b.world_name}</span>
            <a className="scouter-link" href={`https://maplescouter.com/info?name=${encodeURIComponent(b.character_name || name)}&preset=00000`}
              target="_blank" rel="noopener noreferrer">환산주스탯 ↗</a>
          </h2>
          {!data.job?.supported && <p className="badge warn">이 직업은 아직 계산식 검증 전입니다</p>}
          <form className="anchor-form" onSubmit={saveAnchor}>
            <label className="small">내 헥사환산 (메이플스카우터 값 직접 입력)
              <input inputMode="numeric" placeholder={data.anchor ? formatNumber(data.anchor.siteHwansan) : '예: 76986'}
                value={anchorInput} onChange={(e) => setAnchorInput(e.target.value)} />
            </label>
            <button type="submit" className={data.anchor ? 'ghost' : ''} disabled={loading}>{data.anchor ? '수정' : '입력'}</button>
            {data.anchor && <button type="button" className="ghost" onClick={removeAnchor} disabled={loading}>삭제</button>}
            <span className="muted small">
              {anchorMsg || (data.anchor
                ? `${formatNumber(data.anchor.siteHwansan)} 입력 (${data.anchor.createdAt.slice(0, 10)}) · 이후 장비가 바뀌면 그 변화만 더하고 뺍니다`
                : '헥사환산을 입력해야 보스 배율과 템세팅 추천이 정확해집니다')}
            </span>
          </form>
          {data.bossPresets && (
            <p className="muted small">
              보스 세팅: 장비 {data.bossPresets.equipment || '-'} · 하이퍼 {data.bossPresets.hyper || '-'} · 어빌 {data.bossPresets.ability || '-'} · 유니온 {data.bossPresets.union || '-'}
              {Object.keys(data.bossPresets).some((k) => data.bossPresets[k] !== data.activePresets?.[k]) && <span> (접속 세팅과 다름 — 보스 데미지가 가장 큰 프리셋으로 계산)</span>}
            </p>
          )}
          <div className="kpis">
            <div><span>헥사환산</span>{data.anchor ? <strong>{formatNumber(data.anchor.siteHwansan)}</strong> : <strong className="need">미입력</strong>}</div>
            <div><span>전투력</span><strong>{formatNumber(w.combatPower)}</strong></div>
            <div><span>최대 스탯공격력</span><strong>{formatNumber(w.statAttackMax)}</strong></div>
          </div>
        </div>
        <div className="actions">
          <label>프리셋
            <select value={preset || ''} onChange={(e) => setPreset(e.target.value ? Number(e.target.value) : null)}>
              <option value="">보스 세팅(자동)</option>
              <option value="1">1</option><option value="2">2</option><option value="3">3</option>
            </select>
          </label>
          <button className="ghost" onClick={() => load(true)} disabled={loading}>새로고침</button>
        </div>
      </section>

      <section className="cta-band" ref={ctaRef}>
        <div>
          <div className="cta-title">목표 보스까지 가장 싸게 가는 템세팅</div>
          <div className="cta-sub">{data.anchor
            ? '실매물 최저가 · 칠흑·여명 세트 효과 · 솔 에르다 조각까지 비교합니다'
            : '헥사환산을 먼저 입력하면 추천이 정확해집니다'}</div>
        </div>
        <Link className="cta-button" to={recommendUrl}>템세팅 추천 받기 <span aria-hidden="true">→</span></Link>
      </section>
      {!ctaVisible && <Link className="cta-float" to={recommendUrl}>템세팅 추천 <span aria-hidden="true">→</span></Link>}

      <section className="grid two">
        <div className="card">
          <h3>스탯창</h3>
          <dl className="kv">
            <div><dt>주스탯</dt><dd>{formatNumber(Math.round(w.main))}</dd></div>
            <div><dt>부스탯</dt><dd>{formatNumber(Math.round(w.sub))}</dd></div>
            <div><dt>공격력/마력</dt><dd>{formatNumber(w.atk)}</dd></div>
            <div><dt>데미지</dt><dd>{w.dmg}%</dd></div>
            <div><dt>보스 데미지</dt><dd>{w.boss}%</dd></div>
            <div><dt>크리티컬 데미지</dt><dd>{w.cd}%</dd></div>
            <div><dt>방어율 무시</dt><dd>{w.ied}%</dd></div>
            <div><dt>최종 데미지</dt><dd>{w.fd}%</dd></div>
            <div><dt>아케인포스</dt><dd>{formatNumber(data.forces?.arcane)}</dd></div>
            <div><dt>어센틱포스</dt><dd>{formatNumber(data.forces?.authentic)}</dd></div>
          </dl>
        </div>
        <div className="card">
          <h3>배율 기준</h3>
          <ul className="small plain">
            <li>배율은 직접 입력한 <strong>헥사환산</strong>(메이플스카우터 값)에서 시작합니다. 장비를 바꾸면 그 차이만 계산해 더합니다.</li>
            <li>솔플 최소컷 90% · 솔플 가능 110% · 솔플 여유컷 200%</li>
            <li>파티는 내 배율 × 인원(같은 스펙 가정)입니다.</li>
            <li>어센틱포스는 요구치 +50에서 보스 데미지 125%, 요구치 미달은 10당 −10%입니다.</li>
            <li>헥사 스킬은 현재 코어 레벨을 반영합니다{data.hexa?.supported ? ` (현재 헥사 최종뎀 +${data.hexa.fdPct}%)` : ' (이 직업은 헥사 단계표 없음)'}.</li>
          </ul>
          {!data.anchor && (
            <p className="small warn">헥사환산을 아직 입력하지 않아 아래 보스 배율은 참고용 추정치입니다.</p>
          )}
        </div>
      </section>

      {data.hexa?.supported && data.hexa.next?.length > 0 && (
        <section className="card">
          <h3><img className="inline-icon" src="/sol-erda-fragment.png" alt="" /> 다음 헥사 강화 <span className="muted small">메이플스카우터 추천 순서 · 조각 {formatMeso(data.hexaPiecePrice)} 기준</span></h3>
          <div className="table-wrap">
            <table>
              <thead><tr><th>코어</th><th>레벨</th><th>조각</th><th>기운</th><th>최종뎀</th><th>비용</th></tr></thead>
              <tbody>
                {data.hexa.next.map((h, i) => (
                  <tr key={i}><td>{h.core}</td><td>{h.from}→{h.to}</td><td>{formatNumber(h.pieces)}</td><td>{formatNumber(h.erda)}</td><td>+{h.fdPct}%</td><td>{formatMeso(h.cost)}</td></tr>
                ))}
              </tbody>
            </table>
          </div>
          {data.hexa.unmatched?.length > 0 && <p className="muted small">단계표와 이름이 맞지 않은 코어: {data.hexa.unmatched.join(', ')}</p>}
        </section>
      )}

      <section className="card">
        <h3>주요 모드</h3>
        <ModePanel modes={data.modes} name={name} />
      </section>

      <section className="card">
        <h3>보스컷</h3>
        {chartRows.length === 0 ? <p className="muted">컷 데이터가 있는 보스가 없습니다.</p> : <BossBoard rows={data.bosses} />}
      </section>

      <section className="card">
        <h3>장비 <span className="muted small">프리셋 {data.presetNo || '현재'}</span></h3>
        <p className="muted small">아이템에 마우스를 올리면 상세 옵션이 보입니다.</p>
        <div className="item-grid">
          {data.equipment.map((it) => (
            <ItemCard key={it.slot} item={it}
              onHover={(item, x, y) => setHover({ item, x, y })}
              onLeave={() => setHover(null)} />
          ))}
        </div>
        {hover && <FloatingTooltip item={hover.item} x={hover.x} y={hover.y} />}
        <div className="chips">
          {Object.entries(data.ourSetCounts || {}).map(([k, v]) => <span key={k} className="chip">{k} {v}세트</span>)}
          {data.masterLabelSlots?.length > 0 && <span className="chip">마스터라벨 {data.masterLabelSlots.length}부위</span>}
        </div>
      </section>

      <section className="card">
        <div className="tabs">
          {TABS.map((t) => (
            <button key={t.key} className={tab === t.key ? 'tab active' : 'tab'} onClick={() => openTab(t)}>{t.label}</button>
          ))}
        </div>
        {tab && !tabData[tab] && <p className="muted">불러오는 중…</p>}
        {tab && tabData[tab] && Object.entries(tabData[tab]).map(([ep, d]) => (
          <div key={ep} className="json-block">
            <h4 className="muted small">{ep}</h4>
            <JsonView data={d} />
          </div>
        ))}
        {!tab && <p className="muted small">탭을 누르면 해당 정보를 넥슨 오픈 API에서 불러옵니다.</p>}
      </section>
    </div>
  )
}
