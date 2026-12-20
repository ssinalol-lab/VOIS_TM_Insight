import { useState } from 'react'
import { NavLink, Navigate, Route, Routes, useNavigate } from 'react-router-dom'
import { me, setMe, ROLE_NM, type Role, type User } from './api'
import Login from './pages/Login'
import ReviewQueue from './pages/ReviewQueue'
import CallReview from './pages/CallReview'
import MyHistory from './pages/MyHistory'
import Upload from './pages/Upload'
import BatchSchedule from './pages/BatchSchedule'
import Dashboard from './pages/Dashboard'
import Scores from './pages/Scores'
import Coaching from './pages/Coaching'
import Tutor from './pages/Tutor'
import Appeals from './pages/Appeals'
import Coverage from './pages/Coverage'
import Live from './pages/Live'
import LlmCompare from './pages/LlmCompare'

// 역할별 메뉴 (데모의 역할별 첫 화면/메뉴 구성을 따름, 이관 1차 화면만)
const M = {
  dash: { to: '/dashboard', nm: '대시보드' }, review: { to: '/review', nm: '검증 대기' }, appeal: { to: '/appeals', nm: '재평가 요청' },
  upload: { to: '/upload', nm: '녹취 파일 분석' }, score: { to: '/scores', nm: '스코어' }, batch: { to: '/batch', nm: '배치 스케줄' },
  live: { to: '/live', nm: '실시간 상담' }, coach: { to: '/coaching', nm: '데일리 코칭' }, tutor: { to: '/tutor', nm: 'AI Tutor' },
  cov: { to: '/coverage', nm: '보장분석' }, llm: { to: '/llm', nm: 'LLM 비교' }, my: { to: '/my', nm: '내 상담이력' },
}
// 역할별 메뉴 (첫 메뉴가 로그인 후 첫 화면)
const MENU: Record<Role, { to: string; nm: string }[]> = {
  QA: [M.dash, M.review, M.appeal, M.upload, M.score, M.live, M.batch, M.llm],
  CENTER: [M.dash, M.review, M.appeal, M.coach, M.score, M.live],
  LEADER: [M.dash, M.review, M.appeal, M.coach, M.score, M.upload, M.live],
  AGENT: [M.my, M.coach, M.tutor, M.appeal, M.cov, M.live, M.score],
  PARTNER: [M.dash, M.review, M.score],
  SYSADMIN: [M.batch, M.llm, M.dash, M.review, M.upload],
}

export default function App() {
  const [user, setUser] = useState<User | null>(me())
  const nav = useNavigate()
  const onLogin = (u: User) => { setMe(u); setUser(u); nav(MENU[u.role_cd][0].to) }
  const logout = () => { setMe(null); setUser(null); nav('/') }
  if (!user) return <Login onLogin={onLogin} />
  const menu = MENU[user.role_cd] || []
  return (
    <div className="app">
      <header className="top">
        <b className="brand">VOIS# TM Insight</b>
        <nav>{menu.map(m => <NavLink key={m.to} to={m.to}>{m.nm}</NavLink>)}</nav>
        <span className="who">{ROLE_NM[user.role_cd]} / {user.team_nm || user.center_nm || ''} {user.user_nm}<button className="link" onClick={logout}>로그아웃</button></span>
      </header>
      <main>
        <Routes>
          <Route path="/review" element={<ReviewQueue user={user} />} />
          <Route path="/calls/:callId" element={<CallReview user={user} />} />
          <Route path="/my" element={<MyHistory user={user} />} />
          <Route path="/upload" element={<Upload user={user} />} />
          <Route path="/batch" element={<BatchSchedule user={user} />} />
          <Route path="/dashboard" element={<Dashboard user={user} />} />
          <Route path="/scores" element={<Scores user={user} />} />
          <Route path="/coaching" element={<Coaching user={user} />} />
          <Route path="/tutor" element={<Tutor user={user} />} />
          <Route path="/appeals" element={<Appeals user={user} />} />
          <Route path="/coverage" element={<Coverage user={user} />} />
          <Route path="/live" element={<Live user={user} />} />
          <Route path="/llm" element={<LlmCompare user={user} />} />
          <Route path="*" element={<Navigate to={menu[0]?.to || '/review'} />} />
        </Routes>
      </main>
    </div>
  )
}
