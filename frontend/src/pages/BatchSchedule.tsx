import { useEffect, useState } from 'react'
import { api, fmtDt, type User } from '../api'

const F: [string, string, 'time' | 'num' | 'bool' | 'hol'][] = [
  ['night_start', '정기 배치 시작', 'time'], ['night_end', '정기 배치 종료', 'time'], ['goal_time', '완료 목표', 'time'],
  ['micro_every_min', '수시 처리 주기(분)', 'num'], ['day_from', '수시 처리 시작', 'time'], ['day_to', '수시 처리 종료', 'time'],
  ['par_day', '동시 처리 수(상담 시간)', 'num'], ['par_night', '동시 처리 수(야간)', 'num'],
  ['prio_sub', '청약 우선', 'bool'], ['prio_elder', '고령자 우선', 'bool'], ['retry_max', '재시도 횟수', 'num'], ['retry_gap_min', '재시도 간격(분)', 'num'],
  ['holiday_mode', '휴일 처리', 'hol'],
]

// 배치 스케줄: 시스템 관리자만 변경(사유 필수, 이력/감사 로그), 다른 역할은 조회
export default function BatchSchedule({ user }: { user: User }) {
  const [s, setS] = useState<any>(null)
  const [d, setD] = useState<any>({})
  const [q, setQ] = useState<any>(null)
  const [reason, setReason] = useState('')
  const [err, setErr] = useState('')
  const [msg, setMsg] = useState('')
  const admin = user.role_cd === 'SYSADMIN'
  const load = () => { api('/batch/schedule').then(x => { setS(x); setD({}) }); api('/batch/queue').then(setQ) }
  useEffect(() => { load(); const t = setInterval(() => api('/batch/queue').then(setQ).catch(() => {}), 5000); return () => clearInterval(t) }, [])
  const val = (k: string) => (k in d ? d[k] : s?.[k])
  const act = async (fn: () => Promise<any>, ok: string) => { setErr(''); setMsg(''); try { await fn(); setMsg(ok); setReason(''); load() } catch (e: any) { setErr(e.message) } }
  if (!s) return <p className="muted">불러오는 중…</p>
  const t5 = (v: string) => (v || '').slice(0, 5)
  return (
    <section>
      <div className="ph"><h2>배치 스케줄</h2>
        <span className={'tag ' + (s.active_yn ? '' : 'warn')}>{s.active_yn ? '운영 중' : '일시 정지'}</span>
        {!admin && <span className="muted">조회 전용 (변경은 시스템 관리자)</span>}<span className="sp" />
        {admin && <button onClick={() => act(() => api('/batch/run', { method: 'POST' }), '수동 실행을 요청했습니다. 다음 점검 주기에 대기 작업을 처리합니다.')}>지금 실행</button>}
      </div>
      {err && <p className="err">{err}</p>}{msg && <p className="ok">{msg}</p>}
      {q && <div className="kpis">{Object.entries(q.counts).map(([k, v]) => <div key={k}><small>{k}</small><b>{String(v)}</b></div>)}<div><small>대기</small><b>{q.waiting}</b></div></div>}
      <div className="card form grid2">
        {F.map(([k, nm, ty]) => <label key={k}>{nm}
          {ty === 'time' && <input type="time" disabled={!admin} value={t5(val(k))} onChange={e => setD({ ...d, [k]: e.target.value })} />}
          {ty === 'num' && <input type="number" min={1} disabled={!admin} value={val(k)} onChange={e => setD({ ...d, [k]: Number(e.target.value) })} />}
          {ty === 'bool' && <input type="checkbox" disabled={!admin} checked={!!val(k)} onChange={e => setD({ ...d, [k]: e.target.checked })} />}
          {ty === 'hol' && <select disabled={!admin} value={val(k)} onChange={e => setD({ ...d, [k]: e.target.value })}><option value="PROCESS">처리</option><option value="SKIP">건너뜀</option></select>}
        </label>)}
      </div>
      {admin && <div className="card form">
        <input placeholder="변경 사유 (필수)" value={reason} onChange={e => setReason(e.target.value)} />
        <button className="pri" disabled={!Object.keys(d).length} onClick={() => act(() => api('/batch/schedule', { method: 'PUT', body: { changes: d, reason } }), '저장했습니다.')}>저장</button>
        <button onClick={() => act(() => api(s.active_yn ? '/batch/pause' : '/batch/resume', { body: { reason } }), s.active_yn ? '일시 정지했습니다.' : '재개했습니다.')}>{s.active_yn ? '일시 정지' : '재개'}</button>
      </div>}
      <h3>변경 이력</h3>
      <ul className="log">{s.hist.map((h: any, i: number) => <li key={i}>{fmtDt(h.changed_at)} {h.changed_by}: {h.diff} / 사유: {h.reason}</li>)}{s.hist.length === 0 && <li className="muted">없음</li>}</ul>
      {q && <><h3>최근 작업</h3><table className="tbl stack"><thead><tr><th>콜 ID</th><th>경로</th><th>우선순위</th><th>상태</th><th>단계</th><th>재시도</th><th>수신</th><th>오류</th></tr></thead>
        <tbody>{q.jobs.slice(0, 30).map((j: any) => <tr key={j.job_id}><td>{j.call_id}</td><td>{j.channel}</td><td>{j.priority}</td><td className={'st ' + j.status}>{j.status}</td><td>{j.stage}</td><td>{j.retry_cnt}</td><td>{fmtDt(j.received_at)}</td>
          <td className="muted">{j.err_msg}{admin && ['FAILED', 'HOLD'].includes(j.status) && <button className="link" onClick={() => act(() => api(`/batch/jobs/${j.job_id}/retry`, { method: 'POST' }), '다시 넣었습니다.')}>재처리</button>}</td></tr>)}</tbody></table></>}
    </section>
  )
}
