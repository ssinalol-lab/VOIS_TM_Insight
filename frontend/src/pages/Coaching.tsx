import { useEffect, useState } from 'react'
import { api, fmtDt, type User } from '../api'
import { useCallPanel } from '../ui/CallPanel'

// 데일리 코칭: 상담사별로 전날까지의 AI 평가 결과(조정 반영)로 AI가 작성, 상담사가 확인
export default function Coaching({ user }: { user: User }) {
  const open = useCallPanel()
  const [agents, setAgents] = useState<any[]>([])
  const [agentId, setAgentId] = useState(user.agent_id || '')
  const [d, setD] = useState<any>(null)
  const [err, setErr] = useState('')
  useEffect(() => { if (user.role_cd !== 'AGENT') api<any[]>('/agents' + (user.team_id ? `?teamId=${user.team_id}` : '')).then(a => { setAgents(a); if (!agentId) setAgentId(a[0]?.agent_id || '') }) }, [])
  useEffect(() => { if (agentId) { setD(null); api('/coaching/daily/' + agentId).then(setD).catch(e => setErr(e.message)) } }, [agentId])
  const make = async () => { setErr(''); try { setD(await api('/coaching/daily/' + agentId, { method: 'POST' })) } catch (e: any) { setErr(e.message) } }
  const ack = async (dt: string) => { setD(await api(`/coaching/daily/${agentId}/${dt}/ack`, { method: 'POST' })) }
  const latest = d?.latest?.[0]
  const c = latest ? JSON.parse(latest.content) : null
  const isToday = latest && latest.coach_dt === d.today
  return (
    <section>
      <div className="ph"><h2>데일리 코칭</h2>
        {user.role_cd !== 'AGENT' && <select value={agentId} onChange={e => setAgentId(e.target.value)}>{agents.map(a => <option key={a.agent_id} value={a.agent_id}>{a.display_nm} ({a.team_nm})</option>)}</select>}
        <span className="muted">{d && `전날까지 AI 평가 콜 ${d.basisPreview.calls}건 기준 (오늘 콜은 내일 반영)`}</span><span className="sp" />
        {d && <button className="pri" onClick={make}>{isToday ? '오늘 코칭 다시 작성' : '오늘의 코칭 작성 (AI)'}</button>}</div>
      {err && <p className="err">{err}</p>}
      {c && <div className="card">
        <div className="ph"><h3>{latest.coach_dt} {c.headline}</h3><span className="sp" />
          {latest.ack_at ? <span className="tag">확인 {fmtDt(latest.ack_at)}</span> : user.agent_id === agentId && <button className="pri" onClick={() => ack(latest.coach_dt)}>확인했습니다</button>}</div>
        <h4>잘한 점</h4><ul>{(c.strengths || []).map((s: string, i: number) => <li key={i}>{s}</li>)}</ul>
        <h4>오늘 집중할 점</h4>
        {(c.focus || []).map((f: any, i: number) => <div key={i} className="item"><b>{f.point}</b><p className="muted">{f.why}</p><p>💬 {f.say}</p></div>)}
        <h4>오늘 연습</h4><p>{c.practice}</p>
      </div>}
      {d && !c && <p className="muted">아직 작성된 코칭이 없습니다.</p>}
      {d && d.basisPreview.callList.length > 0 && <details><summary>근거 콜 {d.basisPreview.callList.length}건</summary>
        <ul className="log">{d.basisPreview.callList.map((x: any) => <li key={x.call_id}><button className="link" onClick={() => open(x.call_id, '평가')}>{x.call_id}</button> {x.score}점 {x.risk_nm && <span className="risk">{x.risk_nm}</span>}</li>)}</ul></details>}
    </section>
  )
}
