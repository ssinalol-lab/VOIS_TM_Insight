import { useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { api, fmtDt, type User } from '../api'

const VN: Record<string, string> = { Y: '이행', P: '부분', N: '미이행', NA: '해당 없음' }

// LLM 엔진 비교: 같은 콜을 두 엔진으로 판정 → 체크 포인트 일치율, 중대 항목 일치율, 점수 차이, (검증 확정 콜) 정답 일치율
export default function LlmCompare({ user }: { user: User }) {
  const [info, setInfo] = useState<any>(null)
  const [runs, setRuns] = useState<any[]>([])
  const [sel, setSel] = useState<string[]>([])
  const [f, setF] = useState({ a: '', b: '', splitA: false, splitB: true })
  const [cur, setCur] = useState<any>(null)
  const [err, setErr] = useState('')
  const load = () => api<any[]>('/llm/compare').then(setRuns)
  useEffect(() => { api('/llm/engines').then((x: any) => { setInfo(x); setF(v => ({ ...v, a: x.engines[0] || '', b: x.engines[1] || x.engines[0] || '' })); setSel(x.candidates.slice(0, 7).map((c: any) => c.call_id)) }); load() }, [])
  useEffect(() => { if (!cur || cur.status !== 'RUNNING') return; const t = setTimeout(() => api('/llm/compare/' + cur.run_id).then(x => { setCur(x); load() }), 3000); return () => clearTimeout(t) }, [cur])
  const start = async () => { setErr(''); try { const r = await api<any>('/llm/compare', { body: { ...f, callIds: sel } }); setCur(await api('/llm/compare/' + r.runId)); load() } catch (e: any) { setErr(e.message) } }
  if (!info) return <p className="muted">불러오는 중…</p>
  const S = cur?.summary ? JSON.parse(cur.summary) : null
  const D = cur?.detail ? JSON.parse(cur.detail) : []
  const canRun = ['QA', 'SYSADMIN'].includes(user.role_cd)
  return (
    <section>
      <div className="ph"><h2>LLM 엔진 비교</h2><span className="muted">운영 엔진: {info.active} / QA 분할: {info.qaSplit === 'item' ? '항목별' : '한 번에'} / 설정된 엔진: {info.engines.join(', ') || '없음'}</span></div>
      {err && <p className="err">{err}</p>}
      {canRun && <div className="card form">
        <label>엔진 A <select value={f.a} onChange={e => setF({ ...f, a: e.target.value })}>{info.engines.map((x: string) => <option key={x}>{x}</option>)}</select></label>
        <label className="chkl"><input type="checkbox" checked={f.splitA} onChange={e => setF({ ...f, splitA: e.target.checked })} /> A 항목별 분할</label>
        <label>엔진 B <select value={f.b} onChange={e => setF({ ...f, b: e.target.value })}>{info.engines.map((x: string) => <option key={x}>{x}</option>)}</select></label>
        <label className="chkl"><input type="checkbox" checked={f.splitB} onChange={e => setF({ ...f, splitB: e.target.checked })} /> B 항목별 분할</label>
        <button className="pri" disabled={!sel.length || info.engines.length === 0} onClick={start}>비교 실행 ({sel.length}건)</button>
        <div style={{ width: '100%' }} className="chips">{info.candidates.map((c: any) => <button key={c.call_id} className={sel.includes(c.call_id) ? 'on' : ''} onClick={() => setSel(sel.includes(c.call_id) ? sel.filter(x => x !== c.call_id) : [...sel, c.call_id])}>{c.call_id}{c.confirmed && ' ✓'}</button>)}</div>
        <p className="muted">✓는 검증 확정 콜로, 사람이 확정한 판정을 정답으로 두고 엔진별 일치율을 함께 계산합니다. 비교는 AI 평가 결과를 바꾸지 않습니다.</p>
      </div>}
      {cur && <div className="card">
        <div className="ph"><h3>{cur.run_id} {cur.engine_a}{cur.split_a && ' (분할)'} vs {cur.engine_b}{cur.split_b && ' (분할)'}</h3><span className={'tag ' + (cur.status === 'DONE' ? '' : 'warn')}>{cur.status === 'RUNNING' ? '진행 중…' : cur.status}</span></div>
        {S && !S.error && <div className="kpis">
          <div><small>판정 일치율</small><b>{S.agree_rate}%</b></div><div><small>중대 항목 일치율</small><b>{S.crit_agree_rate}%</b></div><div><small>평균 점수 차이</small><b>{S.score_mae}</b></div>
          {S.gold_checks && <><div><small>정답 일치 A</small><b>{S.gold_rate_a}%</b></div><div><small>정답 일치 B</small><b>{S.gold_rate_b}%</b></div></>}</div>}
        {S?.error && <p className="err">{S.error}</p>}
        <table className="tbl stack"><thead><tr><th>콜</th><th>A 점수</th><th>B 점수</th><th>일치</th><th>다른 판정</th></tr></thead>
          <tbody>{D.map((d: any) => <tr key={d.call_id}><td><Link to={'/calls/' + d.call_id}>{d.call_id}</Link>{d.gold && <span className="tag">확정</span>}</td><td className="num">{d.score_a ?? d.err_a}</td><td className="num">{d.score_b ?? d.err_b}</td>
            <td className="num">{d.total ? `${d.agree}/${d.total}` : ''}</td>
            <td>{(d.diffs || []).slice(0, 6).map((x: any, i: number) => <small key={i} className="note">{x.crit && '★ '}{x.item} / {x.check}: A {VN[x.a]} B {VN[x.b]}</small>)}{(d.diffs || []).length > 6 && <small className="note">외 {d.diffs.length - 6}건</small>}</td></tr>)}</tbody></table>
      </div>}
      <h3>지난 비교</h3>
      <table className="tbl stack"><thead><tr><th>실행</th><th>엔진</th><th>콜</th><th>상태</th><th>일치율</th><th>점수 차이</th><th>시각</th></tr></thead>
        <tbody>{runs.map(r => { const s = r.summary ? JSON.parse(r.summary) : {}; return <tr key={r.run_id} onClick={() => api('/llm/compare/' + r.run_id).then(setCur)}><td>{r.run_id}</td><td>{r.engine_a} vs {r.engine_b}</td><td className="num">{r.n}</td><td>{r.status}</td><td className="num">{s.agree_rate}</td><td className="num">{s.score_mae}</td><td>{fmtDt(r.created_at)}</td></tr> })}</tbody></table>
    </section>
  )
}
