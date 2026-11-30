import { useEffect, useRef, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { api } from '../api.js'

function ArtIntro() {
  return (
    <div className="art art-intro">
      <div className="art-brand">스펙로드</div>
      <div className="art-road">
        <span className="art-node">현재 스펙</span>
        <span className="art-dash" />
        <span className="art-node">템 교체</span>
        <span className="art-dash" />
        <span className="art-node goal">목표 보스</span>
      </div>
      <div className="art-caption">가장 싼 길을 찾아드립니다</div>
    </div>
  )
}

function ArtHwansan() {
  const rows = [['하드 칼로스', 132], ['익스트림 세렌', 104], ['하드 아드', 88]]
  return (
    <div className="art">
      <div className="art-input"><span>헥사환산</span><strong>99,426</strong></div>
      <div className="art-bars">
        {rows.map(([n, v]) => (
          <div key={n} className="art-bar-row">
            <span>{n}</span>
            <div className="art-bar"><i style={{ width: `${Math.min(v, 150) / 1.5}%` }} className={v >= 90 ? 'ok' : 'short'} /></div>
            <b>{v}%</b>
          </div>
        ))}
      </div>
    </div>
  )
}

function ArtSwap() {
  return (
    <div className="art">
      <div className="art-swap">
        <span className="art-icon from">현재</span>
        <span className="art-arrow">→</span>
        <span className="art-icon to">매물</span>
        <div className="art-swap-body">
          <div className="art-swap-name">커맨더 포스 이어링 ★22</div>
          <div className="delta-line">
            <span className="delta up">주스탯 +83</span>
            <span className="delta up">주스탯 +22%</span>
            <span className="delta up">공/마 +87</span>
          </div>
        </div>
      </div>
      <div className="art-chips">
        <span className="chip">칠흑의 보스 5세트</span>
        <span className="chip">여명의 보스 2세트</span>
        <span className="chip">에테르넬 7세트</span>
      </div>
    </div>
  )
}

function ArtHexa() {
  return (
    <div className="art">
      <div className="art-hexa">
        <img src="/sol-erda-fragment.png" alt="" />
        <div>
          <div className="art-swap-name">솔 에르다 조각 3,000개 먼저</div>
          <div className="muted small">스카우터 추천 순서 · 최종뎀 +4.2%</div>
        </div>
      </div>
      <div className="art-cost">
        <div><span>헥사</span><strong>194억</strong></div>
        <div className="plus">+</div>
        <div><span>장비</span><strong>218억</strong></div>
        <div className="eq">=</div>
        <div className="total"><span>목표 달성</span><strong>412억</strong></div>
      </div>
    </div>
  )
}

const SLIDES = [
  {
    tone: 'tone-a',
    title: '실제 경매장 가격으로 짜는 보스 템세팅',
    body: '닉네임 하나로 현재 장비와 내실을 불러와, 목표 보스까지 가장 싸게 가는 길을 찾습니다.',
    Art: ArtIntro
  },
  {
    tone: 'tone-b',
    title: '헥사환산만 입력하면 시작',
    body: '메이플스카우터 헥사환산을 넣으면 보스별 배율을 최소컷·여유컷 기준으로 바로 보여줍니다.',
    Art: ArtHwansan
  },
  {
    tone: 'tone-c',
    title: '실매물로 비교하는 템 교체',
    body: '지금 템과 매물을 아이콘과 증감으로 비교하고, 칠흑·여명 세트 효과까지 함께 계산합니다.',
    Art: ArtSwap
  },
  {
    tone: 'tone-d',
    title: '솔 에르다 조각까지 한 번에',
    body: '조각 투자 상한을 정하면 헥사를 먼저 올리고, 남은 부족분은 장비로 채운 비용을 알려줍니다.',
    Art: ArtHexa
  }
]

const INTERVAL = 5000

export default function Home() {
  const [name, setName] = useState('')
  const [info, setInfo] = useState(null)
  const [idx, setIdx] = useState(0)
  const [paused, setPaused] = useState(false)
  const touchX = useRef(null)
  const navigate = useNavigate()

  useEffect(() => {
    api.publicSettings().then(setInfo).catch(() => {})
  }, [])

  useEffect(() => {
    if (paused) return undefined
    const t = setTimeout(() => setIdx((i) => (i + 1) % SLIDES.length), INTERVAL)
    return () => clearTimeout(t)
  }, [idx, paused])

  const go = (n) => setIdx((n + SLIDES.length) % SLIDES.length)

  const submit = (e) => {
    e.preventDefault()
    const n = name.trim()
    if (n) navigate(`/c/${encodeURIComponent(n)}`)
  }

  return (
    <section className="home">
      <div
        className="slider"
        onMouseEnter={() => setPaused(true)}
        onMouseLeave={() => setPaused(false)}
        onTouchStart={(e) => { touchX.current = e.touches[0].clientX; setPaused(true) }}
        onTouchEnd={(e) => {
          const dx = e.changedTouches[0].clientX - (touchX.current ?? 0)
          if (Math.abs(dx) > 40) go(idx + (dx < 0 ? 1 : -1))
          touchX.current = null
          setPaused(false)
        }}
      >
        <div className="slides" style={{ transform: `translateX(-${idx * 100}%)` }}>
          {SLIDES.map(({ tone, title, body, Art }, i) => (
            <div key={title} className={`slide ${tone}`} aria-hidden={i !== idx}>
              <div className="slide-text">
                <span className="slide-step">{String(i + 1).padStart(2, '0')} / {String(SLIDES.length).padStart(2, '0')}</span>
                <h1>{title}</h1>
                <p>{body}</p>
              </div>
              <div className="slide-art"><Art /></div>
            </div>
          ))}
        </div>
        <button type="button" className="slide-nav prev" aria-label="이전" onClick={() => go(idx - 1)}>‹</button>
        <button type="button" className="slide-nav next" aria-label="다음" onClick={() => go(idx + 1)}>›</button>
        <div className="slide-dots">
          {SLIDES.map((s, i) => (
            <button key={s.title} type="button" className={i === idx ? 'on' : ''} aria-label={`${i + 1}번 슬라이드`} onClick={() => go(i)} />
          ))}
        </div>
      </div>

      <form onSubmit={submit} className="search">
        <input value={name} onChange={(e) => setName(e.target.value)} placeholder="캐릭터 닉네임" autoFocus />
        <button type="submit">검색</button>
      </form>
      {info && (
        <p className="muted small home-info">
          시세 수집일 {info.latestWeek || '없음'} · 거래 그룹 1 최저가 기준
          {info.demoData && <span className="badge warn">데모 시세 포함</span>}
        </p>
      )}
    </section>
  )
}
