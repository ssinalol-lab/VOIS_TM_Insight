import { useEffect, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { api, fmtDt, type User } from '../api'

const SRC: Record<string, string> = { GW: '녹취 연동', UPLOAD: '파일 분석', SEED: '시연 콜', MOCK: '목업' }

export default function ReviewQueue({ user }: { user: User }) {
  const [rows, setRows] = useState<any[]>([])
  const [mineOnly, setMineOnly] = useState(user.role_cd === 'LEADER')
  const [f, setF] = useState<'all' | 'real' | 'risk' | 'elder'>('all')
  const [err, setErr] = useState('')
  const nav = useNavigate()
  useEffect(() => {
    api<any[]>('/review-queue' + (mineOnly && user.team_id ? `?teamId=${user.team_id}` : '')).then(setRows).catch(e => setErr(e.message))
  }, [mineOnly, user.team_id])
  const list = rows.filter(r => f === 'all' || (f === 'real' ? r.data_src !== 'MOCK' : f === 'risk' ? !!r.risk_nm : r.elder_yn))
  return (
    <section>
      <div className="ph"><h2>검증 대기</h2><span className="muted">{list.length}건</span>
        <div className="chips">{([['all', '전체'], ['real', '실제 분석'], ['risk', '위험 이슈'], ['elder', '고령자']] as const).map(([k, n]) => <button key={k} className={f === k ? 'on' : ''} onClick={() => setF(k)}>{n}</button>)}</div>
        {user.team_id && <label className="chkl"><input type="checkbox" checked={mineOnly} onChange={e => setMineOnly(e.target.checked)} /> 우리 팀만</label>}
      </div>
      {err && <p className="err">{err}</p>}
      <table className="tbl stack">
        <thead><tr><th>콜 ID</th><th>구분</th><th>상담사</th><th>상품</th><th>유형</th><th>통화 시각</th><th>점수</th><th>위험 항목</th><th>신뢰도</th></tr></thead>
        <tbody>{list.map(r => (
          <tr key={r.call_id} onClick={() => nav('/calls/' + r.call_id)} className={r.data_src !== 'MOCK' ? 'real' : ''}>
            <td>{r.call_id}{r.data_src !== 'MOCK' && r.ai_done && <span className="tag">실제 분석</span>}</td>
            <td>{SRC[r.data_src] || r.data_src}</td><td>{r.agent_nm}<small> {r.team_nm}</small></td><td>{r.prod_nm}</td>
            <td>{r.call_type === 'SUB' ? '청약' : '미청약'}{r.elder_yn && <span className="tag warn">고령자</span>}</td>
            <td>{fmtDt(r.call_start_at)}</td><td className="num">{r.score ?? (r.data_src === 'MOCK' ? '' : '분석 전')}</td>
            <td className={r.risk_nm ? 'risk' : ''}>{r.risk_nm}</td><td className="num">{r.conf}</td>
          </tr>))}</tbody>
      </table>
      <p className="muted">목업 콜은 화면 표시용 값이고, 실제 분석 콜(녹취 연동/파일 분석/시연 콜)은 AI 평가 결과입니다.</p>
    </section>
  )
}
