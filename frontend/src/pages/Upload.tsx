import { useEffect, useRef, useState } from 'react'
import { Link } from 'react-router-dom'
import { api, fmtDt, type User } from '../api'

const ST: Record<string, string> = { RECEIVED: '수신', PROCESSING: '처리 중', RETRY: '재시도 대기', HOLD: '보류(엔진 미연결)', DONE: '완료', FAILED: '실패' }

// 녹취 파일 분석: 고객사에서 받은 녹취를 올리면 GW 수신과 같은 큐로 들어가 정규화 → STT → AI QA → 저장
export default function Upload({ user }: { user: User }) {
  const [agents, setAgents] = useState<any[]>([])
  const [prods, setProds] = useState<any[]>([])
  const [f, setF] = useState({ agentId: '', prodCd: '', callType: 'SUB', custAge: '' })
  const [file, setFile] = useState<File | null>(null)
  const [jobs, setJobs] = useState<any[]>([])
  const [err, setErr] = useState('')
  const timer = useRef<number>(0)
  const loadJobs = () => api<any>('/batch/queue').then(q => setJobs(q.jobs.filter((j: any) => j.channel === 'UPLOAD' || j.channel === 'GW'))).catch(() => {})
  useEffect(() => {
    api<any[]>('/agents' + (user.role_cd === 'LEADER' && user.team_id ? `?teamId=${user.team_id}` : '')).then(a => { setAgents(a); setF(x => ({ ...x, agentId: a[0]?.agent_id || '' })) })
    api<any[]>('/products').then(p => { setProds(p); setF(x => ({ ...x, prodCd: p[0]?.prod_cd || '' })) })
    loadJobs(); timer.current = window.setInterval(loadJobs, 5000)
    return () => clearInterval(timer.current)
  }, [])
  const send = async () => {
    if (!file) return setErr('녹취 파일을 고르세요.')
    setErr('')
    const fd = new FormData(); fd.append('file', file)
    Object.entries(f).forEach(([k, v]) => v && fd.append(k, v))
    try { await api('/uploads', { form: fd }); setFile(null); loadJobs() } catch (e: any) { setErr(e.message) }
  }
  return (
    <section>
      <div className="ph"><h2>녹취 업로드 분석</h2><span className="muted">wav / mp3 / m4a / ogg / flac / webm, 스테레오/모노 자동 판단</span></div>
      <div className="card form">
        <input type="file" accept="audio/*,.wav,.mp3,.m4a,.ogg,.flac,.webm" onChange={e => setFile(e.target.files?.[0] || null)} />
        <label>상담사 <select value={f.agentId} onChange={e => setF({ ...f, agentId: e.target.value })}>{agents.map(a => <option key={a.agent_id} value={a.agent_id}>{a.display_nm} ({a.team_nm})</option>)}</select></label>
        <label>상품 <select value={f.prodCd} onChange={e => setF({ ...f, prodCd: e.target.value })}>{prods.map(p => <option key={p.prod_cd} value={p.prod_cd}>{p.prod_nm}</option>)}</select></label>
        <label>콜 유형 <select value={f.callType} onChange={e => setF({ ...f, callType: e.target.value })}><option value="SUB">청약</option><option value="NONSUB">미청약</option></select></label>
        <label>고객 나이 <input className="w4" value={f.custAge} onChange={e => setF({ ...f, custAge: e.target.value.replace(/\D/g, '') })} /></label>
        <button className="pri" onClick={send}>분석 요청</button>
        {err && <p className="err">{err}</p>}
        <p className="muted">올린 파일은 배치 스케줄의 수시 처리 주기에 맞춰 처리됩니다. 바로 처리하려면 시스템 관리자가 배치 스케줄에서 '지금 실행'을 누릅니다.</p>
      </div>
      <h3>최근 처리 작업</h3>
      <table className="tbl stack"><thead><tr><th>콜 ID</th><th>경로</th><th>상태</th><th>단계</th><th>수신</th><th>처리 시간</th><th>점수</th><th>오류</th></tr></thead>
        <tbody>{jobs.map(j => <tr key={j.job_id}><td><Link to={'/calls/' + j.call_id}>{j.call_id}</Link></td><td>{j.channel === 'GW' ? '녹취 연동' : '파일 분석'}</td>
          <td className={'st ' + j.status}>{ST[j.status] || j.status}</td><td>{j.stage}</td><td>{fmtDt(j.received_at)}</td>
          <td className="num">{j.elapsed_ms ? (j.elapsed_ms / 1000).toFixed(1) + '초' : ''}</td><td className="num">{j.score}</td><td className="muted">{j.err_msg}</td></tr>)}</tbody></table>
    </section>
  )
}
