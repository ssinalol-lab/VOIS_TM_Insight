import { useEffect, useState } from 'react'
import { api, fmtDt, type User } from '../api'
import { useCallPanel } from '../ui/CallPanel'

// 상담사 본인의 평가 완료 콜 목록 (기준 점수 미달 표시)
export default function MyHistory({ user }: { user: User }) {
  const [rows, setRows] = useState<any[]>([])
  const [th, setTh] = useState(Number(localStorage.getItem('vois_hth') || 80))
  const [err, setErr] = useState('')
  const open = useCallPanel()
  useEffect(() => { if (user.agent_id) api<any[]>(`/agents/${user.agent_id}/calls`).then(setRows).catch(e => setErr(e.message)) }, [user.agent_id])
  const done = rows.filter(r => r.ai_done)
  const avg = done.length ? (done.reduce((s, r) => s + Number(r.score || 0), 0) / done.length).toFixed(1) : '-'
  return (
    <section>
      <div className="ph"><h2>내 상담이력</h2><span className="muted">평가 완료 {done.length}건 / 평균 {avg}점</span><span className="sp" />
        <label>기준 점수 <input type="number" className="w4" value={th} onChange={e => { setTh(Number(e.target.value)); localStorage.setItem('vois_hth', e.target.value) }} /></label></div>
      {err && <p className="err">{err}</p>}
      {!user.agent_id && <p className="muted">상담사 계정으로 로그인하세요.</p>}
      <table className="tbl stack"><thead><tr><th>콜 ID</th><th>상품</th><th>유형</th><th>통화 시각</th><th>점수</th><th>위험 항목</th><th>상태</th></tr></thead>
        <tbody>{rows.map(r => <tr key={r.call_id} onClick={() => open(r.call_id, r.ai_done ? '평가' : '대화·녹취')} className={r.ai_done && Number(r.score) < th ? 'low' : ''}>
          <td>{r.call_id}</td><td>{r.prod_nm}</td><td>{r.call_type === 'SUB' ? '청약' : '미청약'}</td><td>{fmtDt(r.call_start_at)}</td>
          <td className="num">{r.ai_done ? r.score : '평가 전'}</td><td className="risk">{r.risk_nm}</td><td>{r.review ? '확정' : r.ai_done ? '검증 대기' : r.status}</td></tr>)}
          {rows.length === 0 && <tr><td colSpan={7} className="muted">콜이 없습니다.</td></tr>}</tbody></table>
    </section>
  )
}
