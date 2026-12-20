import { useEffect, useMemo, useState } from 'react'
import { api, type User } from '../api'

const COLS: [string, string][] = [['qa_blend', 'QA'], ['conv_rate', '전환율'], ['wd_rate', '철회율'], ['keep_rate', '유지율'], ['later_rate', '미청약 후속 계약율'], ['eff_score', '효율 점수']]

// 상담사 스코어: 전체 표시 + 센터/팀 필터, 열 클릭 정렬
export default function Scores({ user }: { user: User }) {
  const [rows, setRows] = useState<any[]>([])
  const [center, setCenter] = useState(user.role_cd === 'CENTER' ? user.center_id || '' : '')
  const [team, setTeam] = useState(user.role_cd === 'LEADER' ? user.team_id || '' : '')
  const [sort, setSort] = useState('eff_score')
  useEffect(() => { api<any[]>('/scores').then(setRows) }, [])
  const centers = [...new Map(rows.map(r => [r.center_id, r.center_nm])).entries()]
  const teams = [...new Map(rows.filter(r => !center || r.center_id === center).map(r => [r.team_id, r.team_nm])).entries()]
  const list = useMemo(() => rows.filter(r => (!center || r.center_id === center) && (!team || r.team_id === team)).sort((a, b) => Number(b[sort] ?? -1) - Number(a[sort] ?? -1)), [rows, center, team, sort])
  return (
    <section>
      <div className="ph"><h2>상담사 스코어</h2><span className="muted">{list.length}명</span>
        <select value={center} onChange={e => { setCenter(e.target.value); setTeam('') }}><option value="">전체 센터</option>{centers.map(([id, nm]) => <option key={id} value={id}>{nm}</option>)}</select>
        <select value={team} onChange={e => setTeam(e.target.value)}><option value="">전체 팀</option>{teams.map(([id, nm]) => <option key={id} value={id}>{nm}</option>)}</select></div>
      <table className="tbl stack"><thead><tr><th>#</th><th>상담사</th><th>팀</th>{COLS.map(([k, nm]) => <th key={k} onClick={() => setSort(k)} className="sortable">{nm}{sort === k && ' ▼'}</th>)}</tr></thead>
        <tbody>{list.map((r, i) => <tr key={r.agent_id} className={r.agent_id === user.agent_id ? 'real' : ''}><td>{i + 1}</td><td>{r.agent_nm}</td><td>{r.team_nm}</td>
          <td className="num">{r.qa_blend}{r.real_n > 0 && <small className="tag">+{r.real_n}</small>}</td><td className="num">{r.conv_rate}%</td><td className="num">{r.wd_rate}%</td>
          <td className="num">{r.keep_rate}%</td><td className="num">{r.later_rate}%</td><td className="num">{r.eff_score}</td></tr>)}</tbody></table>
      <p className="muted">QA의 +n은 반영된 실제 AI 평가 콜 수입니다. 전환율/철회율/유지율/후속 계약율은 시연용 가상 값입니다.</p>
    </section>
  )
}
