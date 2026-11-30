import { useState } from 'react'
import { NavLink, Route, Routes, useNavigate } from 'react-router-dom'
import Home from './pages/Home.jsx'
import Character from './pages/Character.jsx'
import Recommend from './pages/Recommend.jsx'
import Admin from './pages/Admin.jsx'
import Radiance from './pages/Radiance.jsx'
import SundayPopup from './components/SundayPopup.jsx'

function HeaderSearch() {
  const [name, setName] = useState('')
  const navigate = useNavigate()
  const submit = (e) => {
    e.preventDefault()
    const n = name.trim()
    if (!n) return
    navigate(`/c/${encodeURIComponent(n)}`)
    setName('')
  }
  return (
    <form className="top-search" onSubmit={submit}>
      <input value={name} onChange={(e) => setName(e.target.value)} placeholder="닉네임 검색" aria-label="닉네임 검색" />
      <button type="submit">검색</button>
    </form>
  )
}

export default function App() {
  return (
    <div className="app">
      <header className="topbar">
        <NavLink to="/" className="brand">스펙로드</NavLink>
        <div className="top-right">
          <nav>
            <NavLink to="/radiance">광휘 알림</NavLink>
            <NavLink to="/admin">관리자</NavLink>
          </nav>
          <HeaderSearch />
        </div>
      </header>
      <main className="container">
        <Routes>
          <Route path="/" element={<Home />} />
          <Route path="/c/:name" element={<Character />} />
          <Route path="/c/:name/recommend" element={<Recommend />} />
          <Route path="/radiance" element={<Radiance />} />
          <Route path="/admin" element={<Admin />} />
          <Route path="*" element={<p className="muted">페이지를 찾을 수 없습니다.</p>} />
        </Routes>
      </main>
      <footer className="footer">
        스펙로드 · 캐릭터 정보: NEXON Open API · 시세: 운영자 주간 수집(그룹 1 최저가) · 배율 기준: 직접 입력한 헥사환산
      </footer>
      <SundayPopup />
    </div>
  )
}
