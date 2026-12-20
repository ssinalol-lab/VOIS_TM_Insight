import { useState } from 'react'
import { NavLink, Navigate, Route, Routes, useNavigate } from 'react-router-dom'
import { me, setMe, ROLE_NM, type Role, type User } from './api'
import Login from './pages/Login'
import ReviewQueue from './pages/ReviewQueue'
import CallReview from './pages/CallReview'
import MyHistory from './pages/MyHistory'
import Upload from './pages/Upload'
import BatchSchedule from './pages/BatchSchedule'

// 역할별 메뉴 (데모의 역할별 첫 화면/메뉴 구성을 따름, 이관 1차 화면만)
const MENU: Record<Role, { to: string; nm: string }[]> = {
  QA: [{ to: '/review', nm: '검증 대기' }, { to: '/upload', nm: '녹취 파일 분석' }, { to: '/batch', nm: '배치 스케줄' }],
  CENTER: [{ to: '/review', nm: '검증 대기' }, { to: '/upload', nm: '녹취 파일 분석' }],
  LEADER: [{ to: '/review', nm: '검증 대기' }, { to: '/upload', nm: '녹취 파일 분석' }],
  AGENT: [{ to: '/my', nm: '내 상담이력' }],
  PARTNER: [{ to: '/review', nm: '검증 대기' }],
  SYSADMIN: [{ to: '/batch', nm: '배치 스케줄' }, { to: '/review', nm: '검증 대기' }, { to: '/upload', nm: '녹취 파일 분석' }],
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
          <Route path="*" element={<Navigate to={menu[0]?.to || '/review'} />} />
        </Routes>
      </main>
    </div>
  )
}
