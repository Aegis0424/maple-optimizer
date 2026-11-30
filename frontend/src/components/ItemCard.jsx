import { GRADE_COLOR, GRADE_LETTER } from './ItemTooltip.jsx'

const SHORT = [
  [/^보스 몬스터 공격 시 데미지/, '보공'],
  [/^몬스터 방어율 무시/, '방무'],
  [/^크리티컬 데미지/, '크뎀'],
  [/^크리티컬 확률/, '크확'],
  [/^공격력/, '공'],
  [/^마력/, '마'],
  [/^올스탯/, '올'],
  [/^데미지/, '데미지'],
  [/^캐릭터 기준 \d+레벨 당 (\w+)/, '렙당$1'],
  [/^모든 스킬의 재사용 대기시간/, '쿨감'],
  [/^스킬 재사용 대기시간/, '쿨감'],
  [/^(STR|DEX|INT|LUK|최대 HP)/, '$1']
]

export function potentialSummary(lines) {
  const sums = new Map()
  for (const line of lines) {
    if (!line) continue
    const m = line.match(/^(.+?)\s*:\s*([+-]?\d+(?:\.\d+)?)(%|초)?/)
    if (!m) continue
    let key = null
    for (const [re, rep] of SHORT) {
      if (re.test(m[1])) {
        key = m[1].replace(re, rep).split(' ')[0]
        break
      }
    }
    if (!key) continue
    const unit = m[3] || ''
    const k = key + '|' + unit
    sums.set(k, (sums.get(k) || 0) + Math.abs(Number(m[2])))
  }
  return [...sums.entries()]
    .map(([k, v]) => {
      const [key, unit] = k.split('|')
      return `${key}${unit === '초' ? '-' : ' '}${v}${unit}`
    })
    .slice(0, 3)
    .join(' ')
}

function GradeBadge({ grade }) {
  if (!grade) return null
  return (
    <span className="grade-badge" style={{ color: GRADE_COLOR[grade], borderColor: GRADE_COLOR[grade] }}>
      {GRADE_LETTER[grade]}
    </span>
  )
}

export default function ItemCard({ item, onHover, onLeave }) {
  const raw = item.raw || {}
  const star = Number(item.starforce || 0)
  const pot = potentialSummary(item.potentials || [])
  const add = potentialSummary(item.additionalPotentials || [])
  return (
    <div className="item-card"
      onMouseEnter={(e) => onHover(item, e.clientX, e.clientY)}
      onMouseMove={(e) => onHover(item, e.clientX, e.clientY)}
      onMouseLeave={onLeave}>
      <div className="item-icon" style={{ borderColor: GRADE_COLOR[raw.potential_option_grade] || 'var(--line)' }}>
        {item.icon ? <img src={item.icon} alt="" /> : <span className="muted small">{item.slot}</span>}
      </div>
      <div className="item-body">
        <div className="item-badges">
          {star > 0 && <span className="star-badge">{star}성</span>}
          <GradeBadge grade={raw.potential_option_grade} />
          <GradeBadge grade={raw.additional_potential_option_grade} />
          {item.lucky && <span className="badge">럭키</span>}
        </div>
        <div className="item-name">{item.name}</div>
        <div className="item-summary">
          {pot && <span>{pot}</span>}
          {add && <span className="muted">에디 {add}</span>}
        </div>
      </div>
      <span className="item-slot muted small">{item.slot}</span>
      {item.cuttable != null && <span className="item-cut">✂ {item.cuttable}</span>}
    </div>
  )
}
