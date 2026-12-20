import { useEffect, useMemo, useState } from 'react'
import { api, ROLE_NM, type Role, type User } from '../api'

type Opt = { centers: any[]; teams: any[]; users: User[] }

// 역할 → 센터 → 팀 → 사용자 선택 (SSO/MFA 연동 전 시연용)
export default function Login({ onLogin }: { onLogin: (u: User) => void }) {
  const [o, setO] = useState<Opt | null>(null)
  const [role, setRole] = useState<Role>('QA')
  const [center, setCenter] = useState('')
  const [team, setTeam] = useState('')
  const [q, setQ] = useState('')
  const [err, setErr] = useState('')
  useEffect(() => { api<Opt>('/login/options').then(setO).catch(e => setErr(e.message)) }, [])
  const users = useMemo(() => (o?.users || []).filter(u => u.role_cd === role && (!center || u.center_id === center) && (!team || u.team_id === team) && (!q || (u.user_nm + u.user_id).includes(q))), [o, role, center, team, q])
  const needCenter = ['CENTER', 'LEADER', 'AGENT', 'PARTNER'].includes(role)
  const needTeam = ['LEADER', 'AGENT'].includes(role)
  const login = async (u: User) => { try { onLogin(await api<User>('/login', { body: { userId: u.user_id } })) } catch (e: any) { setErr(e.message) } }
  return (
    <div className="login">
      <div className="card">
        <h1>VOIS# TM Insight</h1>
        <p className="muted">SSO(MFA) 연동 전 시연용 로그인입니다.</p>
        {err && <p className="err">{err}</p>}
        <label>역할</label>
        <div className="chips">{(Object.keys(ROLE_NM) as Role[]).map(r => <button key={r} className={r === role ? 'on' : ''} onClick={() => { setRole(r); setCenter(''); setTeam('') }}>{ROLE_NM[r]}</button>)}</div>
        {needCenter && <><label>센터</label>
          <select value={center} onChange={e => { setCenter(e.target.value); setTeam('') }}><option value="">전체</option>{o?.centers.map(c => <option key={c.center_id} value={c.center_id}>{c.center_nm}</option>)}</select></>}
        {needTeam && <><label>팀</label>
          <select value={team} onChange={e => setTeam(e.target.value)}><option value="">전체</option>{o?.teams.filter(t => !center || t.center_id === center).map(t => <option key={t.team_id} value={t.team_id}>{t.team_nm}</option>)}</select></>}
        {role === 'AGENT' && <><label>상담사 검색</label><input value={q} onChange={e => setQ(e.target.value)} placeholder="이름 또는 ID" /></>}
        <div className="ulist">{users.slice(0, 60).map(u => <button key={u.user_id} onClick={() => login(u)}>{u.user_nm}<small>{u.user_id}</small></button>)}
          {o && users.length === 0 && <p className="muted">해당 사용자가 없습니다.</p>}</div>
      </div>
    </div>
  )
}
