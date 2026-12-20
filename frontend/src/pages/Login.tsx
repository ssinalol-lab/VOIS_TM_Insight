import { useEffect, useMemo, useState } from 'react'
import { api, ROLE_NM, type Role, type User } from '../api'

type Opt = { centers: any[]; teams: any[]; users: User[] }
const RD: Record<Role, string> = { QA: '검증 대기와 위험 콜을 처리하고 평가 기준을 관리합니다.', CENTER: '센터 전체 성과와 품질을 봅니다.', LEADER: '우리 팀 상담사 순위와 코칭, 재평가를 처리합니다.', AGENT: '내 평가 결과와 코칭을 확인하고 연습합니다.', PARTNER: '소속 협력사 센터의 품질을 봅니다.', SYSADMIN: '배치/연동 상태와 엔진을 관리합니다.' }

// HTML 데모의 로그인 창: 역할 → 센터 → 팀 → 사용자 (SSO/MFA 연동 전 시연용)
export default function Login({ onLogin, onClose }: { onLogin: (u: User) => void; onClose?: () => void }) {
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
  const box = (
    <div className="lgbox" onClick={e => e.stopPropagation()}>
      <div className="ih"><h2>VOIS# TM Insight 로그인</h2>{onClose && <button className="btn s" onClick={onClose}>닫기</button>}</div>
      <p className="hint" style={{ margin: '0 0 8px' }}>사내 SSO(MFA) 연동 전 시연용 로그인입니다.</p>
      {err && <p className="err">{err}</p>}
      <div className="field"><label>1. 역할</label>
        <div className="lg lg2">{(Object.keys(ROLE_NM) as Role[]).map(r => <label key={r}><input type="radio" name="lgr" checked={r === role} onChange={() => { setRole(r); setCenter(''); setTeam('') }} /><b>{ROLE_NM[r]}</b><small>{RD[r]}</small></label>)}</div></div>
      {needCenter && <div className="field"><label htmlFor="lgc">2. 센터</label>
        <select id="lgc" className="inp" style={{ width: '100%' }} value={center} onChange={e => { setCenter(e.target.value); setTeam('') }}><option value="">전체</option>{o?.centers.map(c => <option key={c.center_id} value={c.center_id}>{c.center_nm}</option>)}</select></div>}
      {needTeam && <div className="field"><label htmlFor="lgt">3. 팀</label>
        <select id="lgt" className="inp" style={{ width: '100%' }} value={team} onChange={e => setTeam(e.target.value)}><option value="">전체</option>{o?.teams.filter(t => !center || t.center_id === center).map(t => <option key={t.team_id} value={t.team_id}>{t.team_nm}</option>)}</select></div>}
      {role === 'AGENT' && <div className="field"><label htmlFor="lgq">상담사 검색</label><input id="lgq" className="inp" style={{ width: '100%' }} value={q} onChange={e => setQ(e.target.value)} placeholder="이름 또는 ID" /></div>}
      <div className="field"><label>사용자 선택 ({users.length}명)</label>
        <div className="ulist">{users.slice(0, 60).map(u => <button key={u.user_id} onClick={() => login(u)}><b>{u.user_nm}</b><small>{u.user_id}</small></button>)}
          {o && users.length === 0 && <p className="hint">해당 사용자가 없습니다.</p>}</div></div>
    </div>)
  return onClose ? <div className="lgx" onClick={onClose}>{box}</div> : <div className="lgwrap">{box}</div>
}
