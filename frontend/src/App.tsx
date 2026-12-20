import { useEffect, useState } from 'react'
import { Link, Navigate, Route, Routes, useLocation, useNavigate } from 'react-router-dom'
import { me, setMe, ROLE_NM, type Role, type User } from './api'
import { CallPanelProvider } from './ui/CallPanel'
import Login from './pages/Login'
import Inbox from './pages/Inbox'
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
import RubricAdmin from './pages/RubricAdmin'

// 화면 이름은 HTML 데모와 같게
type P = 'inbox' | 'dash' | 'review' | 'work' | 'appeal' | 'upload' | 'score' | 'live' | 'coach' | 'tutor' | 'cov' | 'my' | 'batch' | 'llm' | 'rub'
const PAGES: Record<P, { to: string; nm: string }> = {
  inbox: { to: '/inbox', nm: '오늘 할 일' }, dash: { to: '/dashboard', nm: '통합 대시보드' }, review: { to: '/review', nm: '검증 대기' }, work: { to: '/calls', nm: '검증 화면' },
  appeal: { to: '/appeals', nm: '재평가 요청' }, upload: { to: '/upload', nm: '녹취 업로드 분석' }, score: { to: '/scores', nm: '상담사 스코어' },
  live: { to: '/live', nm: '실시간 상담 가이드' }, coach: { to: '/coaching', nm: '데일리 코칭' }, tutor: { to: '/tutor', nm: 'AI Tutor 연습' },
  cov: { to: '/coverage', nm: '보장분석' }, my: { to: '/my', nm: '내 상담이력' }, batch: { to: '/batch', nm: '배치 스케줄' }, llm: { to: '/llm', nm: 'LLM 엔진 비교' }, rub: { to: '/admin-script', nm: '평가 기준/스크립트' },
}
// 역할별 메뉴 4개 + 화면 안 탭 (HTML 데모 NAV2와 같은 구성, React로 옮긴 화면만)
const NAV: Record<Role, [string, P[]][]> = {
  AGENT: [['홈', ['inbox']], ['내 상담', ['my', 'appeal', 'score']], ['실시간 상담', ['live', 'cov']], ['코칭', ['coach', 'tutor']]],
  LEADER: [['홈', ['inbox']], ['우리 팀', ['dash', 'score', 'live']], ['코칭', ['coach']], ['품질', ['appeal', 'review', 'work', 'upload']]],
  QA: [['홈', ['inbox', 'dash']], ['검증', ['review', 'work', 'upload', 'appeal']], ['모니터링', ['score', 'live']], ['기준 관리', ['rub', 'batch', 'llm']]],
  CENTER: [['홈', ['inbox', 'dash']], ['성과 분석', ['score']], ['코칭', ['coach']], ['품질', ['review', 'work', 'appeal', 'live']]],
  PARTNER: [['홈', ['inbox', 'dash']], ['검증', ['review', 'work']], ['성과 분석', ['score']]],
  SYSADMIN: [['시스템', ['batch', 'llm']], ['기준 관리', ['rub']], ['전체 화면', ['dash', 'review', 'work', 'upload']]],
}
const pageOf = (path: string): P | undefined => (Object.keys(PAGES) as P[]).find(k => path === PAGES[k].to || (k === 'work' && path.startsWith('/calls/')))

export default function App() {
  const [user, setUser] = useState<User | null>(me())
  const [lg, setLg] = useState(false)
  const [side, setSide] = useState(false)
  const [theme, setTheme] = useState(localStorage.getItem('vois_theme') || '')
  const nav = useNavigate()
  const loc = useLocation()
  useEffect(() => { if (theme) document.documentElement.dataset.theme = theme; else delete document.documentElement.dataset.theme }, [theme])
  useEffect(() => { setSide(false); window.scrollTo(0, 0) }, [loc.pathname])
  const home = (u: User) => PAGES[NAV[u.role_cd][0][1][0]].to
  const onLogin = (u: User) => { setMe(u); setUser(u); setLg(false); nav(home(u)) }
  if (!user) return <Login onLogin={onLogin} />
  const G = NAV[user.role_cd] || []
  const cur = pageOf(loc.pathname)
  const grp = G.find(([, ps]) => cur && ps.includes(cur))
  const allowed = new Set(G.flatMap(([, ps]) => ps))
  const tabs = grp ? grp[1].filter(p => p !== 'work' || cur === 'work') : []
  const togTheme = () => { const dark = theme ? theme === 'dark' : matchMedia('(prefers-color-scheme: dark)').matches; const t = dark ? 'light' : 'dark'; setTheme(t); localStorage.setItem('vois_theme', t) }
  const nm = user.user_nm || ROLE_NM[user.role_cd]
  const R = (p: P, el: React.ReactNode) => allowed.has(p) ? el : <Navigate to={home(user)} replace />
  return (
    <CallPanelProvider>
      <div className="app">
        <aside className={'side' + (side ? ' open' : '')} id="side"><div className="logo"><b></b>VOIS# <span>TM Insight</span></div>
          <nav className="nav" id="nav"><h6>메뉴</h6>{G.map(([l, ps]) => { const on = grp?.[0] === l; return <Link key={l} to={PAGES[ps[0]].to} className={on ? 'on' : ''} aria-current={on ? 'page' : undefined}><span>{l}</span></Link> })}</nav></aside>
        <div className="main">
          <div className="top"><div className="row" style={{ alignItems: 'center', gap: 8, flexWrap: 'nowrap' }}><button className="btn s menu" onClick={() => setSide(!side)} aria-label="메뉴">메뉴</button>
            <div className="crumb">{grp ? <>{grp[0]} / <b>{cur && PAGES[cur].nm}</b></> : <b>VOIS# TM Insight</b>}</div></div>
            <div className="topr"><span className="tag t-blue nw">AIG손해보험 제안용</span><span className="tag t-good nw" title="화면 동작이 서버 DB(PostgreSQL)에 저장됩니다">DB 연결됨</span>
              <button className="whoB" onClick={() => setLg(true)} title="다른 계정으로 로그인"><span className="av">{String(nm).replace('상담사', '').slice(0, 2)}</span><span>{ROLE_NM[user.role_cd]}{user.user_nm && user.user_nm !== ROLE_NM[user.role_cd] ? ` (${user.user_nm})` : ''}</span></button>
              <button className="btn s" onClick={togTheme} aria-label="화면 테마 바꾸기">테마</button>
              <button className="btn s" onClick={() => { setMe(null); setUser(null); nav('/') }}>로그아웃</button></div></div>
          <div className="content" id="content">
            {tabs.length > 1 && <div className="tabs vtabs" role="tablist">{tabs.map(p => <Link key={p} role="tab" to={p === 'work' ? loc.pathname : PAGES[p].to} className={p === cur ? 'on' : ''} aria-selected={p === cur}>{PAGES[p].nm}</Link>)}</div>}
            <Routes>
              <Route path="/inbox" element={R('inbox', <Inbox user={user} />)} />
              <Route path="/review" element={R('review', <ReviewQueue user={user} />)} />
              <Route path="/calls/:callId" element={<CallReview user={user} />} />
              <Route path="/my" element={R('my', <MyHistory user={user} />)} />
              <Route path="/upload" element={R('upload', <Upload user={user} />)} />
              <Route path="/batch" element={R('batch', <BatchSchedule user={user} />)} />
              <Route path="/dashboard" element={R('dash', <Dashboard user={user} />)} />
              <Route path="/scores" element={R('score', <Scores user={user} />)} />
              <Route path="/coaching" element={R('coach', <Coaching user={user} />)} />
              <Route path="/tutor" element={R('tutor', <Tutor user={user} />)} />
              <Route path="/appeals" element={R('appeal', <Appeals user={user} />)} />
              <Route path="/coverage" element={R('cov', <Coverage user={user} />)} />
              <Route path="/live" element={R('live', <Live user={user} />)} />
              <Route path="/llm" element={R('llm', <LlmCompare user={user} />)} />
              <Route path="/admin-script" element={R('rub', <RubricAdmin user={user} />)} />
              <Route path="*" element={<Navigate to={home(user)} replace />} />
            </Routes>
            <p className="note">VOIS# TM Insight (Powervoice, AIG손해보험 제안용) / 고객, 상담사, 콜, 성과 수치는 가상 데이터이고, 평가 결과는 실제 AI 분석 결과입니다.</p>
          </div>
        </div>
      </div>
      {lg && <Login onLogin={onLogin} onClose={() => setLg(false)} />}
    </CallPanelProvider>
  )
}
