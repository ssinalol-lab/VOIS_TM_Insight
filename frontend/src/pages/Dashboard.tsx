import { useEffect, useState } from 'react'
import { api, fmtDt, type User } from '../api'
import { useCallPanel } from '../ui/CallPanel'

// 대시보드: 목업 표시값 + 실제 AI 분석 콜 합산. 팀장은 자기 팀, 센터장은 자기 센터 기준
export default function Dashboard({ user }: { user: User }) {
  const [d, setD] = useState<any>(null)
  const open = useCallPanel()
  const scope = user.role_cd === 'LEADER' ? `?teamId=${user.team_id}` : ['CENTER', 'PARTNER'].includes(user.role_cd) && user.center_id ? `?centerId=${user.center_id}` : ''
  useEffect(() => { api('/dashboard' + scope).then(setD) }, [scope])
  if (!d) return <p className="muted">불러오는 중…</p>
  const k = d.kpi
  const maxN = Math.max(1, ...d.dist.map((x: any) => Number(x.n)))
  const B = ['50 미만', '50~59', '60~69', '70~79', '80~89', '90~99', '100']
  return (
    <section>
      <div className="ph"><h2>통합 대시보드</h2><span className="muted">{user.role_cd === 'LEADER' ? user.team_nm : user.center_nm || '전체'} 기준</span></div>
      <div className="kpis">
        <div><small>분석 콜</small><b>{k.calls}</b></div><div><small>청약</small><b>{k.sub}</b></div><div><small>미청약</small><b>{k.nonsub}</b></div>
        <div><small>평균 점수</small><b>{k.avg_score}</b></div><div><small>위험 이슈</small><b className="risk">{k.risk}</b></div>
        <div><small>고령자 콜</small><b>{k.elder}</b></div><div><small>실제 AI 평가</small><b>{k.real_eval}</b></div>
      </div>
      <div className="split">
        <div className="card pane">
          <h3>위험 이슈 (실제 분석 먼저)</h3>
          <table className="tbl stack"><tbody>{d.risks.map((r: any) => <tr key={r.call_id} onClick={() => open(r.call_id)}>
            <td>{r.call_id}{r.data_src !== 'MOCK' && <span className="tag">실제 분석</span>}</td><td>{r.agent_nm} <small>{r.team_nm}</small></td><td className="risk">{r.risk_nm}</td><td className="num">{r.score}</td><td>{fmtDt(r.call_start_at)}</td></tr>)}</tbody></table>
          <h3>위험 항목 순위</h3>
          {d.riskTop.map((r: any) => <div key={r.risk_nm} className="barrow"><span>{r.risk_nm}</span><i style={{ width: `${(r.n / d.riskTop[0].n) * 100}%` }} /><b>{r.n}</b></div>)}
        </div>
        <div className="card pane">
          <h3>점수 분포</h3>
          {d.dist.map((x: any) => <div key={x.b} className="barrow"><span>{B[x.b] || x.b}</span><i style={{ width: `${(x.n / maxN) * 100}%` }} /><b>{x.n}</b></div>)}
          <h3>팀 현황</h3>
          <table className="tbl stack"><thead><tr><th>센터</th><th>팀</th><th>상담사</th><th>QA 평균</th><th>전환율</th><th>실제 분석 콜</th></tr></thead>
            <tbody>{d.teams.map((t: any) => <tr key={t.team_id}><td>{t.center_nm}</td><td>{t.team_nm}</td><td className="num">{t.agent_cnt}</td><td className="num">{t.qa_avg}</td><td className="num">{t.conv_avg}%</td><td className="num">{t.real_calls}</td></tr>)}</tbody></table>
          <h3>배치 처리</h3>
          <p>{d.pipeline.map((p: any) => `${p.status} ${p.n}`).join(' / ')}</p>
        </div>
      </div>
      <p className="muted">목업 콜은 화면 표시용 값이며, 실제 분석 콜은 AI 평가 결과(조정 반영)입니다. 상담사 QA는 목업 기준값(상담사당 20건 가정)과 실제 평가를 가중 평균합니다.</p>
    </section>
  )
}
