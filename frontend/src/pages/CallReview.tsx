import { useEffect, useRef, useState } from 'react'
import { useNavigate, useParams } from 'react-router-dom'
import { api, fmtDt, mmss, type User } from '../api'

const VN: Record<string, string> = { Y: '이행', P: '부분', N: '미이행', NA: '해당 없음' }
const CAN_EDIT = ['QA', 'LEADER', 'CENTER', 'SYSADMIN']

// 검증 화면: 녹취 재생 + 전사 동기화, 체크 포인트별 AI 판정/근거, 평가자 조정(사유 필수), 확정
export default function CallReview({ user }: { user: User }) {
  const { callId = '' } = useParams()
  const [c, setC] = useState<any>(null)
  const [err, setErr] = useState('')
  const [msg, setMsg] = useState('')
  const [cur, setCur] = useState(-1)
  const [hl, setHl] = useState<number[]>([])
  const [edit, setEdit] = useState<{ itemId: string; checkId: string; verdict: string; reason: string } | null>(null)
  const [ap, setAp] = useState<{ itemId: string; checkId: string; want: string; reason: string; evidence: number[] } | null>(null)
  const au = useRef<HTMLAudioElement>(null)
  const nav = useNavigate()
  const load = () => api('/calls/' + callId).then(setC).catch(e => setErr(e.message))
  useEffect(() => { load() }, [callId])
  const canEdit = CAN_EDIT.includes(user.role_cd)
  const mine = user.role_cd === 'AGENT' && c?.agent_id === user.agent_id

  const seek = (seq: number) => {
    const u = c.utterances.find((x: any) => x.seq === seq)
    if (u && au.current) { au.current.currentTime = (u.start_ms || 0) / 1000; au.current.play().catch(() => {}) }
    document.getElementById('u' + seq)?.scrollIntoView({ block: 'center', behavior: 'smooth' })
  }
  const onTime = () => {
    const t = (au.current?.currentTime || 0) * 1000
    const u = c?.utterances.findLast?.((x: any) => (x.start_ms || 0) <= t)
    setCur(u ? u.seq : -1)
  }
  const run = async (fn: () => Promise<any>, ok: string) => { setErr(''); setMsg(''); try { await fn(); await load(); setMsg(ok); return true } catch (e: any) { setErr(e.message); return false } }

  if (err && !c) return <p className="err">{err}</p>
  if (!c) return <p className="muted">불러오는 중…</p>
  const e = c.eval
  const hasAudio = c.recordings.some((r: any) => r.rec_role === 'ORIGINAL')
  return (
    <section>
      <div className="ph"><button className="link" onClick={() => nav(-1)}>← 이전 화면으로 돌아가기</button>
        <h2>{c.call_id}</h2><span className="muted">{c.agent_nm} / {c.team_nm} / {c.prod_nm} / {c.call_type === 'SUB' ? '청약' : '미청약'} / {fmtDt(c.call_start_at)} / {c.rec_layout || ''}</span>
        <span className="sp" />
        {canEdit && c.utterances.length > 0 && <button onClick={() => run(() => api(`/calls/${callId}/evaluate`, { method: 'POST' }), 'AI 평가를 마쳤습니다.')}>{e ? 'AI 다시 평가' : 'AI 평가 실행'}</button>}
        {canEdit && e && !c.review && <button className="pri" onClick={() => run(() => api(`/calls/${callId}/review`, { body: { result: 'CONFIRMED' } }), '검증을 확정했습니다.')}>검증 확정</button>}
        {c.review && <span className="tag">확정 {c.review.reviewed_by}</span>}
        {mine && e && <button onClick={() => run(() => api(`/calls/${callId}/ack`, { method: 'POST' }), '평가를 확인했습니다 (이의 없음).')}>평가 확인 (이의 없음)</button>}
      </div>
      {err && <p className="err">{err}</p>}{msg && <p className="ok">{msg}</p>}
      {c.data_src === 'MOCK' && <p className="muted">목업 콜입니다. 녹취와 전사가 없어 AI 평가를 할 수 없습니다.</p>}
      <div className="split">
        <div className="card pane">
          {hasAudio && <audio ref={au} controls preload="metadata" src={`/api/v1/calls/${callId}/recordings/ORIGINAL/content`} onTimeUpdate={onTime} />}
          <div className="tx">{c.utterances.length === 0 && <p className="muted">전사가 없습니다. 배치 처리(STT) 상태를 확인하세요.</p>}
            {c.utterances.map((u: any) => (
              <div key={u.seq} id={'u' + u.seq} className={`ut ${u.speaker === 'AGENT' ? 'ag' : 'cu'} ${cur === u.seq ? 'cur' : ''} ${hl.includes(u.seq) ? 'hl' : ''}`} onClick={() => seek(u.seq)}>
                <small>#{u.seq} {u.speaker === 'AGENT' ? '상담사' : '고객'} {mmss(u.start_ms)}{u.syl_rate ? ` / ${u.syl_rate}음절/초` : ''}</small>{u.text_masked}
              </div>))}
          </div>
          {c.jobLog.length > 0 && <details><summary>처리 이력 ({c.jobs[0]?.status})</summary>
            <ul className="log">{c.jobLog.map((l: any, i: number) => <li key={i} className={l.level}>{fmtDt(l.at)} [{l.stage}] {l.msg}</li>)}</ul></details>}
        </div>
        <div className="card pane">
          {!e && <p className="muted">AI 평가 결과가 없습니다.</p>}
          {e && <>
            <div className="score"><b>{c.score}</b>점 <small>AI 원점수 {e.ai_total} / 신뢰도 {e.conf} / {e.engine} {e.model}</small></div>
            <p>{e.summary}</p>
            {c.risk_nm && <p className="risk">위험: {c.risk_nm}</p>}
            {e.items.map((it: any) => (
              <div key={it.item_id} className="item">
                <h4>{it.item_nm}{it.critical_yn && <span className="tag warn">중대</span>}<small> {it.max_pts}점</small></h4>
                {it.checks.map((k: any) => {
                  const v = k.adj_verdict || k.ai_verdict
                  const editing = edit && edit.itemId === it.item_id && edit.checkId === k.check_id
                  return (
                    <div key={k.check_id} className="chkrow">
                      <span className={'v v' + v}>{VN[v] || '-'}</span>
                      <span className="nm">{k.check_nm}{k.adj_verdict && <small> (AI {VN[k.ai_verdict]} → 조정)</small>}
                        {k.note && <small className="note">{k.note}</small>}
                        {k.evidence.length > 0 && <small> 근거 {k.evidence.map((s: number) => <a key={s} onClick={() => { setHl(k.evidence); seek(s) }}>#{s}</a>)}</small>}</span>
                      {canEdit && !c.review && !editing && <button className="link" onClick={() => setEdit({ itemId: it.item_id, checkId: k.check_id, verdict: v, reason: '' })}>조정</button>}
                      {mine && ['N', 'P'].includes(v) && !(ap && ap.checkId === k.check_id && ap.itemId === it.item_id) && <button className="link" onClick={() => setAp({ itemId: it.item_id, checkId: k.check_id, want: 'Y', reason: '', evidence: k.evidence })}>이의 있음: 재평가 요청</button>}
                      {ap && ap.itemId === it.item_id && ap.checkId === k.check_id && <div className="adj">
                        <select value={ap.want} onChange={x => setAp({ ...ap, want: x.target.value })}><option value="Y">이행</option><option value="P">부분</option></select>
                        <input placeholder="이의 사유 (필수)" value={ap.reason} onChange={x => setAp({ ...ap, reason: x.target.value })} />
                        <button className="pri" onClick={() => run(() => api('/appeals', { body: { callId, ...ap } }), '재평가를 요청했습니다. 팀장 재평가로 넘어갑니다.').then(ok => ok && setAp(null))}>요청</button>
                        <button className="link" onClick={() => setAp(null)}>취소</button></div>}
                      {editing && <div className="adj">
                        <select value={edit.verdict} onChange={x => setEdit({ ...edit, verdict: x.target.value })}>{Object.keys(VN).map(o => <option key={o} value={o}>{VN[o]}</option>)}</select>
                        <input placeholder="수정 사유 (필수)" value={edit.reason} onChange={x => setEdit({ ...edit, reason: x.target.value })} />
                        <button className="pri" onClick={() => run(() => api(`/calls/${callId}/adjust`, { body: edit }), '조정을 반영했습니다.').then(ok => ok && setEdit(null))}>반영</button>
                        <button className="link" onClick={() => setEdit(null)}>취소</button></div>}
                    </div>)
                })}
              </div>))}
            {e.adjustHist.length > 0 && <details><summary>조정 이력 {e.adjustHist.length}건</summary>
              <ul className="log">{e.adjustHist.map((h: any, i: number) => <li key={i}>{fmtDt(h.adjusted_at)} {h.adjusted_by} {h.item_id}/{h.check_id} {VN[h.from_verdict]} → {VN[h.to_verdict]}: {h.reason}{!h.current_yn && ' (이전)'}</li>)}</ul></details>}
            {e.cust && <details><summary>고객 프로필 (AI)</summary><p>{e.cust.persona}</p><p className="muted">관심: {e.cust.interest.join(', ')} / 걱정: {e.cust.pain.join(', ')} / 거절: {e.cust.objection.join(', ')}</p></details>}
          </>}
        </div>
      </div>
    </section>
  )
}
