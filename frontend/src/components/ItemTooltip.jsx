import { useLayoutEffect, useRef, useState } from 'react'

export const GRADE_COLOR = {
  레어: '#66ccff',
  에픽: '#a066ff',
  유니크: '#ffcc00',
  레전드리: '#a5e35c'
}
export const GRADE_LETTER = { 레어: 'R', 에픽: 'E', 유니크: 'U', 레전드리: 'L' }

const STATS = [
  ['str', 'STR'], ['dex', 'DEX'], ['int', 'INT'], ['luk', 'LUK'],
  ['max_hp', '최대 HP'], ['max_mp', '최대 MP'],
  ['attack_power', '공격력'], ['magic_power', '마력'], ['armor', '방어력'],
  ['speed', '이동속도'], ['jump', '점프'],
  ['boss_damage', '보스 몬스터 공격 시 데미지', '%'],
  ['ignore_monster_armor', '몬스터 방어율 무시', '%'],
  ['damage', '데미지', '%'],
  ['all_stat', '올스탯', '%'],
  ['max_hp_rate', '최대 HP', '%'], ['max_mp_rate', '최대 MP', '%']
]

const n = (o, k) => Number(o?.[k] || 0)

function Stars({ count, level }) {
  if (!count) return null
  const max = level >= 138 ? 30 : level >= 128 ? 20 : level >= 108 ? 15 : 10
  const rows = []
  for (let r = 0; r < max; r += 15) {
    const groups = []
    for (let g = r; g < Math.min(r + 15, max); g += 5) {
      groups.push(
        <span key={g} className="tt-star-group">
          {Array.from({ length: Math.min(5, max - g) }, (_, i) => (
            <span key={i} className={g + i < count ? 'on' : 'off'}>★</span>
          ))}
        </span>
      )
    }
    rows.push(<div key={r} className="tt-star-row">{groups}</div>)
  }
  return <div className="tt-stars">{rows}</div>
}

function StatLine({ raw, k, label, unit = '' }) {
  const total = n(raw.item_total_option, k)
  if (!total) return null
  const parts = [
    [n(raw.item_base_option, k), 'base'],
    [n(raw.item_starforce_option, k), 'star'],
    [n(raw.item_add_option, k), 'add'],
    [n(raw.item_etc_option, k), 'etc'],
    [n(raw.item_exceptional_option, k), 'exc']
  ]
  const extra = parts.slice(1).some(([v]) => v)
  return (
    <div className="tt-stat">
      <span className={extra ? 'tt-boosted' : ''}>{label} : +{total}{unit}</span>
      {extra && (
        <span className="tt-break">
          {' ('}
          {parts.filter(([v], i) => i === 0 || v).map(([v, c], i) => (
            <span key={c} className={`tt-${c}`}>{i === 0 ? '' : ' +'}{v}{unit}</span>
          ))}
          {')'}
        </span>
      )}
    </div>
  )
}

function PotentialBlock({ title, grade, lines }) {
  const list = lines.filter(Boolean)
  if (!grade || list.length === 0) return null
  return (
    <div className="tt-section">
      <div className="tt-pot-title" style={{ color: GRADE_COLOR[grade] }}>
        <span className="tt-grade-chip" style={{ background: GRADE_COLOR[grade] }}>{GRADE_LETTER[grade]}</span>
        {title} : {grade}
      </div>
      {list.map((l, i) => <div key={i} className="tt-line">· {l}</div>)}
    </div>
  )
}

export function ItemTooltipBody({ item }) {
  const raw = item.raw || {}
  const level = n(raw.item_base_option, 'base_equipment_level')
  const grade = raw.potential_option_grade
  const scroll = n(raw, 'scroll_upgrade')
  const upgradable = n(raw, 'scroll_upgradeable_count')
  const resilience = n(raw, 'scroll_resilience_count')
  return (
    <div className="tt" style={{ borderColor: GRADE_COLOR[grade] || '#5b5f66' }}>
      <Stars count={Number(raw.starforce || 0)} level={level} />
      <div className="tt-name">{raw.item_name}{scroll > 0 && ` (+${scroll})`}</div>
      {item.cuttable != null && <div className="tt-sub">가위 사용 가능 횟수 : {item.cuttable}회</div>}
      {grade && <div className="tt-sub" style={{ color: GRADE_COLOR[grade] }}>({grade} 아이템)</div>}
      <div className="tt-head">
        <div className="tt-icon" style={{ borderColor: GRADE_COLOR[grade] || '#777' }}>
          {raw.item_icon && <img src={raw.item_icon} alt="" />}
        </div>
        <div className="tt-meta">
          <div>장비분류 : {raw.item_equipment_part || item.slot}</div>
          {level > 0 && <div>요구 레벨 : Lv.{level}</div>}
          {item.setName && <div>세트 : {item.setName}{item.lucky ? ' (럭키)' : ''}</div>}
          {raw.starforce_scroll_flag && raw.starforce_scroll_flag !== '미사용' && <div className="tt-etc">놀라운 장비 강화 주문서 사용</div>}
        </div>
      </div>
      <div className="tt-section">
        {STATS.map(([k, label, unit]) => <StatLine key={k + (unit || '')} raw={raw} k={k} label={label} unit={unit} />)}
        {(scroll > 0 || upgradable > 0) && (
          <div className="tt-dim">업그레이드 가능 횟수 : {upgradable} (복구 가능 횟수 : {resilience})</div>
        )}
        {raw.golden_hammer_flag === '적용' && <div className="tt-dim">황금망치 제련 적용</div>}
      </div>
      <PotentialBlock title="잠재능력" grade={grade}
        lines={[raw.potential_option_1, raw.potential_option_2, raw.potential_option_3]} />
      <PotentialBlock title="에디셔널 잠재능력" grade={raw.additional_potential_option_grade}
        lines={[raw.additional_potential_option_1, raw.additional_potential_option_2, raw.additional_potential_option_3]} />
      {raw.soul_name && (
        <div className="tt-section">
          <div className="tt-soul">{raw.soul_name}</div>
          {raw.soul_option && <div className="tt-line">{raw.soul_option}</div>}
        </div>
      )}
      {n(raw.item_exceptional_option, 'exceptional_upgrade') > 0 && (
        <div className="tt-section tt-exc">익셉셔널 강화 {n(raw.item_exceptional_option, 'exceptional_upgrade')}회</div>
      )}
    </div>
  )
}

export function FloatingTooltip({ item, x, y }) {
  const ref = useRef(null)
  const [pos, setPos] = useState({ left: x + 16, top: y + 16 })
  useLayoutEffect(() => {
    const el = ref.current
    if (!el) return
    const w = el.offsetWidth
    const h = el.offsetHeight
    let left = x + 16
    let top = y + 16
    if (left + w > window.innerWidth - 8) left = Math.max(8, x - w - 16)
    if (top + h > window.innerHeight - 8) top = Math.max(8, window.innerHeight - h - 8)
    setPos({ left, top })
  }, [x, y, item])
  return (
    <div ref={ref} className="tt-float" style={pos}>
      <ItemTooltipBody item={item} />
    </div>
  )
}
