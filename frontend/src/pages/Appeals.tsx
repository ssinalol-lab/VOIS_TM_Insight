import { useEffect, useState } from 'react'
import { api, fmtDt, type User } from '../api'
import { useCallPanel } from '../ui/CallPanel'

const VN: Record<string, string> = { Y: '이행', P: '부분', N: '미이행', NA: '해당 없음' }

// 재평가 요청: 상담사(내 요청, 반려 시 QA 재평가 1회) / 팀장(1차, 기한 3일) / QA(2차, 최종)
export default function Appeals({ user }: { user: User }) {
  const open = useCallPanel()
  const [rows, setRows] = useState<any[]>([])
  const [form, setForm] = useState<Record<string, { verdict: string; memo: string }>>({})
  const [err, setErr] = useState('')
  const [msg, setMsg] = useState('')
  const q = user.role_cd === 'AGENT' ? `?agentId=${user.agent_id}` : user.role_cd === 'LEADER' ? `?teamId=${user.team_id}` : ''
  const load = () => api<any[]>('/appeals' + q).then(setRows)
  useEffect(() => { load() }, [])
  const myStage = user.role_cd === 'QA' ? 'QA 재평가' : ['LEADER', 'CENTER'].includes(user.role_cd) ? '팀장 재평가' : null
  const act = async (fn: () => Promise<any>, ok: string) => { setErr(''); setMsg(''); try { await fn(); setMsg(ok); load() } catch (e: any) { setErr(e.message) } }
  const todo = rows.filter(r => r.stage === myStage)
  return (
    <section>
      <div className="ph"><h2>재평가 요청</h2><span className="muted">{myStage ? `처리할 요청 ${todo.length}건` : `내 요청 ${rows.length}건`}</span></div>
      {err && <p className="err">{err}</p>}{msg && <p className="ok">{msg}</p>}
      <table className="tbl stack"><thead><tr><th>요청</th><th>콜</th><th>상담사</th><th>체크 포인트</th><th>판정</th><th>이의 사유</th><th>단계</th><th>기한</th><th>처리</th></tr></thead>
        <tbody>{rows.map(r => {
          const f = form[r.appeal_id] || { verdict: r.want_verdict, memo: '' }
          const set = (x: any) => setForm({ ...form, [r.appeal_id]: { ...f, ...x } })
          return <tr key={r.appeal_id} className={r.stage === myStage ? 'real' : ''}>
            <td>{r.appeal_id}<small className="note">{fmtDt(r.created_at)}</small></td><td><button className="link" onClick={() => open(r.call_id, '평가')}>{r.call_id}</button></td><td>{r.agent_nm}<small> {r.team_nm}</small></td>
            <td>{r.item_nm}<small className="note">{r.check_nm}</small></td><td>{VN[r.ai_verdict]} → 요청 {VN[r.want_verdict]}{r.lead_verdict && <small className="note">결과 {VN[r.lead_verdict]}</small>}</td>
            <td>{r.reason}{r.lv2_reason && <small className="note">추가: {r.lv2_reason}</small>}{r.lead_memo && <small className="note">팀장: {r.lead_memo}</small>}{r.qa_memo && <small className="note">QA: {r.qa_memo}</small>}</td>
            <td><span className={'tag ' + (r.stage.includes('반려') ? 'warn' : '')}>{r.stage}</span></td><td>{r.final_yn ? '' : fmtDt(r.due_at)}</td>
            <td>{r.stage === myStage && <div className="adj" style={{ paddingLeft: 0 }}>
                <select value={f.verdict} onChange={e => set({ verdict: e.target.value })}>{Object.keys(VN).map(v => <option key={v} value={v}>{VN[v]}</option>)}</select>
                <input placeholder="의견 (필수)" value={f.memo} onChange={e => set({ memo: e.target.value })} />
                <button className="pri" onClick={() => act(() => api(`/appeals/${r.appeal_id}/decide`, { body: f }), f.verdict === r.ai_verdict ? '원판정을 유지했습니다.' : '재평가를 반영해 점수를 다시 계산했습니다.')}>결정</button></div>}
              {user.role_cd === 'AGENT' && r.stage === '반려' && !r.lv2_reason && <div className="adj" style={{ paddingLeft: 0 }}>
                <input placeholder="QA 재평가 요청 사유" value={f.memo} onChange={e => set({ memo: e.target.value })} />
                <button onClick={() => act(() => api(`/appeals/${r.appeal_id}/escalate`, { body: { reason: f.memo } }), 'QA 재평가를 요청했습니다.')}>QA 재평가 요청 (1회)</button></div>}
            </td></tr>
        })}{rows.length === 0 && <tr><td colSpan={9} className="muted">요청이 없습니다.</td></tr>}</tbody></table>
      <p className="muted">결과와 다른 판정으로 결정하면 평가자 조정으로 반영되어 점수가 다시 계산되고, AI 원판정은 그대로 남습니다. 규칙: 평가 후 7일 이내, 콜당 최대 3건, 팀장 3일, QA 5일.</p>
    </section>
  )
}
