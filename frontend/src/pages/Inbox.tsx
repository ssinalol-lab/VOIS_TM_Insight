import { useEffect, useState, type ReactNode } from 'react'
import { useNavigate } from 'react-router-dom'
import { api, fmtDt, ROLE_NM, type User } from '../api'
import { useCallPanel } from '../ui/CallPanel'

// HTML 데모의 첫 화면 '오늘 할 일': 역할별로 지금 처리할 일만 카드로 모은다 (모두 서버 실제 데이터)
function Card({ title, n, more, children }: { title: string; n?: number | null; more?: string; children: ReactNode }) {
  return <div className="card" style={{ margin: 0 }}><h3><span className="row" style={{ gap: 6, alignItems: 'center' }}>{title}{n != null && <span className={'tag ' + (n ? 't-warn' : 't-gray')}>{n}</span>}</span>{more && <small>{more}</small>}</h3>{children}</div>
}
const Row = ({ l, r }: { l: ReactNode; r: ReactNode }) => <div className="ibrow"><span>{l}</span><span className="row" style={{ gap: 6, alignItems: 'center' }}>{r}</span></div>
const None = ({ t }: { t: string }) => <p className="hint">{t}</p>

export default function Inbox({ user }: { user: User }) {
  const nav = useNavigate()
  const open = useCallPanel()
  const [d, setD] = useState<any>(null)
  const role = user.role_cd
  useEffect(() => {
    const team = role === 'LEADER' && user.team_id ? `?teamId=${user.team_id}` : ''
    const P: Record<string, Promise<any>> = {
      queue: role === 'AGENT' ? Promise.resolve([]) : api<any[]>('/review-queue' + team).catch(() => []),
      appeals: api<any[]>('/appeals' + (role === 'AGENT' ? `?agentId=${user.agent_id}` : team)).catch(() => []),
      calls: role === 'AGENT' && user.agent_id ? api<any[]>(`/agents/${user.agent_id}/calls`).catch(() => []) : Promise.resolve([]),
      coach: role === 'AGENT' && user.agent_id ? api('/coaching/daily/' + user.agent_id).catch(() => null) : Promise.resolve(null),
      dash: ['QA', 'CENTER', 'PARTNER', 'LEADER'].includes(role) ? api('/dashboard' + (team || (['CENTER', 'PARTNER'].includes(role) && user.center_id ? `?centerId=${user.center_id}` : ''))).catch(() => null) : Promise.resolve(null),
      batch: role === 'QA' ? api('/batch/queue').catch(() => null) : Promise.resolve(null),
    }
    Promise.all(Object.entries(P).map(([k, p]) => p.then(v => [k, v]))).then(e => setD(Object.fromEntries(e)))
  }, [user.user_id])
  if (!d) return <p className="hint">불러오는 중…</p>
  const q: any[] = d.queue || []
  const realQ = q.filter(r => r.data_src !== 'MOCK')
  const stage = role === 'QA' ? 'QA 재평가' : ['LEADER', 'CENTER'].includes(role) ? '팀장 재평가' : ''
  const apTodo = (d.appeals || []).filter((a: any) => a.stage === stage)
  const cards: ReactNode[] = []
  if (role === 'AGENT') {
    const calls: any[] = d.calls || []
    const ev = calls.filter(c => c.ai_done)
    const wait = calls.filter(c => !c.ai_done)
    const mine = (d.appeals || []).filter((a: any) => !a.final_yn)
    const lc = d.coach?.latest?.[0]; const cc = lc ? JSON.parse(lc.content) : null
    cards.push(<Card key="ev" title="평가 결과 확인" n={ev.filter(c => !c.review).length} more="이의가 있으면 평가 보기에서 신청">
      {ev.length ? ev.slice(0, 5).map(c => <Row key={c.call_id} l={<>{c.call_id} <span className={'tag ' + (Number(c.score) < 80 ? 't-bad' : 't-good')}>{c.score}점</span></>} r={<><button className="btn s" onClick={() => open(c.call_id, '평가')}>평가 보기</button></>} />) : <None t="확인할 평가가 없습니다." />}</Card>)
    cards.push(<Card key="ap" title="재평가 진행" n={mine.length}>{mine.length ? mine.map((a: any) => <Row key={a.appeal_id} l={<>{a.appeal_id} {a.check_nm}</>} r={<><span className="tag t-blue">{a.stage}</span><button className="btn s" onClick={() => nav('/appeals')}>보기</button></>} />) : <None t="진행 중인 재평가 요청이 없습니다." />}</Card>)
    cards.push(<Card key="co" title="오늘의 코칭"><p className="why">{cc ? cc.headline : '전날까지의 AI 평가로 오늘의 코칭을 만듭니다.'}</p>
      <div className="row" style={{ gap: 6 }}>{lc && (lc.ack_at ? <span className="tag t-good">확인 완료</span> : <span className="tag t-warn">확인 전</span>)}<button className={'btn s' + (lc && !lc.ack_at ? ' p' : '')} onClick={() => nav('/coaching')}>코칭 보기</button><button className="btn s" onClick={() => nav('/tutor')}>AI Tutor로 연습</button></div></Card>)
    cards.push(<Card key="wt" title="평가 대기 콜" n={wait.length} more="통화 종료 후 배치에서 자동 평가">{wait.length ? wait.slice(0, 5).map(c => <Row key={c.call_id} l={<>{c.call_id} {c.prod_nm}</>} r={<span className="hint">{c.status}</span>} />) : <None t="평가를 기다리는 콜이 없습니다." />}</Card>)
  } else {
    if (role !== 'CENTER') cards.push(<Card key="q" title={role === 'LEADER' ? '우리 팀 검증 대기' : '검증 대기'} n={q.length} more={`실제 분석 ${realQ.length}건`}>
      <p className="why">AI가 확신하지 못한 항목과 위험 이슈 콜입니다.</p>
      {realQ.slice(0, 4).map(r => <Row key={r.call_id} l={<>{r.call_id} {r.risk_nm && <span className="tag t-bad">{r.risk_nm}</span>}</>} r={<><span className="hint">{r.score ?? '분석 전'}</span><button className="btn s" onClick={() => open(r.call_id)}>보기</button></>} />)}
      <div className="row" style={{ marginTop: 8 }}><button className="btn s p" onClick={() => nav('/review')}>검증 시작</button></div></Card>)
    if (stage) cards.push(<Card key="ap" title={role === 'QA' ? '재평가 처리 (QA 2차)' : '처리할 재평가 요청'} n={apTodo.length}>
      {apTodo.length ? apTodo.map((a: any) => <Row key={a.appeal_id} l={<>{a.appeal_id} {a.agent_nm} / {a.check_nm}</>} r={<>{a.due_at && <span className="hint">기한 {fmtDt(a.due_at)}</span>}<button className="btn s" onClick={() => open(a.call_id, '평가')}>근거 보기</button><button className="btn s p" onClick={() => nav('/appeals')}>처리하기</button></>} />) : <None t="처리할 요청이 없습니다." />}</Card>)
    if (d.dash) cards.push(<Card key="rk" title="위험 이슈 콜" n={d.dash.risks.length} more="실제 분석 먼저">
      {d.dash.risks.slice(0, 5).map((r: any) => <Row key={r.call_id} l={<>{r.call_id} {r.agent_nm} <span className="tag t-bad">{r.risk_nm}</span></>} r={<button className="btn s" onClick={() => open(r.call_id)}>보기</button>} />)}
      <div className="row" style={{ marginTop: 8 }}><button className="btn s" onClick={() => nav('/dashboard')}>대시보드 →</button></div></Card>)
    if (role === 'LEADER' || role === 'CENTER') cards.push(<Card key="co" title="데일리 코칭"><p className="why">상담사별 전날까지의 AI 평가로 오늘의 코칭을 만들고 확인 여부를 봅니다.</p><button className="btn s p" onClick={() => nav('/coaching')}>코칭 보기</button></Card>)
    if (d.batch) { const c = d.batch.counts || {}; const bad = Number(c.FAILED || 0) + Number(c.HOLD || 0)
      cards.push(<Card key="bt" title="배치 처리" n={bad} more={`대기 ${d.batch.waiting}건`}><p className="why">{Object.entries(c).map(([k, v]) => `${k} ${v}`).join(' / ') || '처리 이력이 없습니다.'}</p><button className="btn s" onClick={() => nav('/batch')}>배치 스케줄</button></Card>) }
  }
  return (
    <section>
      <h1>오늘 할 일</h1>
      <p className="sub">{ROLE_NM[role]} {user.user_nm}님, 지금 처리할 일만 모았습니다. 콜은 화면 이동 없이 오른쪽 패널에서 열립니다.</p>
      <div className="grid g2" style={{ alignItems: 'start', gap: 12 }}>{cards}</div>
      {d.dash && <div className="grid g4" style={{ marginTop: 12 }}>
        {[['분석 콜', d.dash.kpi.calls], ['평균 점수', d.dash.kpi.avg_score], ['위험 이슈', d.dash.kpi.risk], ['실제 AI 평가', d.dash.kpi.real_eval]].map(([l, v]) =>
          <div key={l} className="card kpi click" onClick={() => nav('/dashboard')}><div className="l">{l}</div><div className="v">{v}</div></div>)}</div>}
    </section>
  )
}
