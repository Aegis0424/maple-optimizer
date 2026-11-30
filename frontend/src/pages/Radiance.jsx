import { useState } from 'react'
import { api, formatMeso } from '../api.js'

const SLOTS = ['반지', '펜던트', '귀고리', '얼굴장식', '눈장식', '벨트', '뱃지', '포켓 아이템']

export default function Radiance() {
  const [form, setForm] = useState({ email: '', slot: '반지', minStar: 22, potential: '', maxPrice: '' })
  const [list, setList] = useState([])
  const [msg, setMsg] = useState('')

  const submit = (e) => {
    e.preventDefault()
    api.addWatch({ ...form, minStar: Number(form.minStar), maxPrice: form.maxPrice ? Number(form.maxPrice) : null })
      .then((r) => { setMsg(r.message); return api.watches(form.email) })
      .then(setList)
      .catch((er) => setMsg(er.message))
  }

  return (
    <div className="stack">
      <div className="banner warn">목업 화면입니다. 조건은 저장되지만 실제 알림은 보내지 않습니다.</div>
      <section className="card">
        <h2>광휘의 보스 세트 매물 알림</h2>
        <p className="muted">광휘 세트는 최고 스펙이 아니면 노작 가격부터 가성비가 맞지 않아 추천 대상에서 뺐습니다. 대신 구독자에게 조건에 맞는 매물이 주간 시세에 들어오면 알려주는 기능을 준비하고 있습니다.</p>
      </section>
      <section className="grid two">
        <div className="card plan-compare">
          <h3>무료</h3>
          <ul><li>주간 시세 기반 템세팅 추천</li><li>보스별 배율 확인</li><li>관세 토글</li></ul>
        </div>
        <div className="card plan-compare highlight">
          <h3>광휘 구독 <span className="badge">예시</span></h3>
          <ul><li>광휘 매물 조건 저장 (부위·스타포스·잠재·가격 상한)</li><li>주간 수집에서 조건에 맞는 매물이 들어오면 알림</li><li>매물 가격 추이</li></ul>
          <p className="muted small">알림은 운영자 수집 시점 기준이며, 경매장을 실시간으로 감시하지 않습니다.</p>
        </div>
      </section>
      <form className="card form-grid" onSubmit={submit}>
        <h3 className="full">알림 조건</h3>
        <label>이메일<input type="email" value={form.email} onChange={(e) => setForm({ ...form, email: e.target.value })} required /></label>
        <label>부위
          <select value={form.slot} onChange={(e) => setForm({ ...form, slot: e.target.value })}>
            {SLOTS.map((s) => <option key={s}>{s}</option>)}
          </select>
        </label>
        <label>최소 스타포스<input type="number" value={form.minStar} onChange={(e) => setForm({ ...form, minStar: e.target.value })} /></label>
        <label>잠재 조건<input placeholder="예: 주스탯 30% 이상" value={form.potential} onChange={(e) => setForm({ ...form, potential: e.target.value })} /></label>
        <label>가격 상한(메소)<input value={form.maxPrice} onChange={(e) => setForm({ ...form, maxPrice: e.target.value })} /></label>
        <div className="full"><button type="submit">조건 저장</button></div>
        {msg && <p className="full muted">{msg}</p>}
      </form>
      {list.length > 0 && (
        <section className="card">
          <h3>저장된 조건</h3>
          <table>
            <thead><tr><th>부위</th><th>최소 ★</th><th>잠재</th><th>가격 상한</th><th>등록</th></tr></thead>
            <tbody>
              {list.map((w) => (
                <tr key={w.id}><td>{w.slot}</td><td>{w.minStar}</td><td>{w.potential}</td><td>{w.maxPrice ? formatMeso(w.maxPrice) : '-'}</td><td>{w.createdAt?.slice(0, 10)}</td></tr>
              ))}
            </tbody>
          </table>
        </section>
      )}
    </div>
  )
}
