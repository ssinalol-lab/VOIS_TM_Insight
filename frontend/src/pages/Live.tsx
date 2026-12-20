import { useEffect, useRef, useState } from 'react'
import { Link } from 'react-router-dom'
import { api, mmss, type User } from '../api'

// 실시간 상담 가이드 (2단계): 구축 시 실시간 STT 스트림 자리에 지금은 통화 중 콜 전사를 시간순으로 흘림.
// 지식 검색창은 위에 고정, AI 추천 카드는 아래로 누적(먼저 나온 카드 자리 유지, 같은 지식은 횟수만 갱신)
export default function Live({ user }: { user: User }) {
  const [calls, setCalls] = useState<any[]>([])
  const [cid, setCid] = useState('')
  const [c, setC] = useState<any>(null)
  const [n, setN] = useState(-1)
  const [run, setRun] = useState(false)
  const [chk, setChk] = useState<any>(null)
  const [feed, setFeed] = useState<any[]>([])
  const [q, setQ] = useState('')
  const [hits, setHits] = useState<any[]>([])
  const [busy, setBusy] = useState(false)
  const [msg, setMsg] = useState('')
  const kms = useRef<Record<string, any>>({})
  const t0 = useRef(0)
  useEffect(() => { api<any[]>('/live').then(l => { setCalls(l); if (l[0]) setCid(l[0].call_id) }) }, [])
  useEffect(() => { if (cid) api('/calls/' + cid).then(x => { setC(x); setN(-1); setFeed([]); setChk(null) }); api<any[]>('/kms').then(k => k.forEach(d => (kms.current[d.kms_id] = d))) }, [cid])
  // 발화 진행 (실제 통화 시간 기준)
  useEffect(() => {
    if (!run || !c) return
    const t = setInterval(() => {
      const ms = Date.now() - t0.current
      const k = c.utterances.filter((u: any) => (u.start_ms || 0) <= ms).length - 1
      if (k !== n) setN(k)
      if (k >= c.utterances.length - 1) setRun(false)
    }, 300)
    return () => clearInterval(t)
  }, [run, c, n])
  useEffect(() => {
    if (n < 0 || !c) return
    api(`/live/${cid}/check`, { body: { upto: n } }).then(setChk)
    if (c.utterances[n]?.speaker === 'CUST' && !busy) {
      setBusy(true)
      api<any>(`/live/${cid}/assist`, { body: { upto: n } }).then(r => setFeed(f => {
        const out = [...f]
        for (const id of r.kms || []) { const e = out.find(x => x.kms === id); if (e) e.cnt++; else if (kms.current[id]) out.push({ kms: id, cnt: 1, at: n }) }
        if (r.say) out.push({ say: r.say, at: n, emotion: r.emotion })
        return out
      })).catch(e => setMsg(e.message)).finally(() => setBusy(false))
    }
  }, [n])
  const start = () => { t0.current = Date.now() - (n >= 0 ? c.utterances[n].start_ms : 0); setRun(true) }
  const end = async () => { setRun(false); setMsg('AI QA 중…'); const r = await api<any>(`/live/${cid}/end`, { body: { callType: 'SUB' } }); setMsg(r.error || `통화 종료, AI QA ${r.score}점. 검증 대기로 이동했습니다.`) }
  const reset = async () => { await api(`/live/${cid}/reset`, { method: 'POST' }); setMsg('시연 초기화'); api<any[]>('/live').then(setCalls); api('/calls/' + cid).then(setC); setN(-1); setFeed([]) }
  return (
    <section>
      <div className="ph"><h2>실시간 상담 가이드</h2><span className="tag warn">2단계</span>
        <select value={cid} onChange={e => setCid(e.target.value)}>{calls.map(x => <option key={x.call_id} value={x.call_id}>{x.call_id} {x.agent_nm} {x.prod_nm}</option>)}{!calls.length && <option value={cid}>{cid || '통화 중 콜 없음'}</option>}</select>
        <span className="sp" />
        {c && c.call_type === 'LIVE' && <>{run ? <button onClick={() => setRun(false)}>일시 정지</button> : <button className="pri" onClick={start}>{n < 0 ? '통화 시작 (전사 재생)' : '계속'}</button>}<button onClick={end}>통화 종료 → AI QA</button></>}
        {['QA', 'SYSADMIN'].includes(user.role_cd) && cid && <button className="link" onClick={reset}>시연 초기화</button>}
      </div>
      {msg && <p className="ok">{msg} {c?.call_type !== 'LIVE' && cid && <Link to={'/calls/' + cid}>콜 보기</Link>}</p>}
      {c && <div className="split3">
        <div className="card pane"><h3>대화 {n >= 0 && mmss(c.utterances[n]?.start_ms)}</h3>
          {c.utterances.slice(0, n + 1).map((u: any) => <div key={u.seq} className={`ut ${u.speaker === 'AGENT' ? 'ag' : 'cu'}`}><small>#{u.seq} {u.speaker === 'AGENT' ? '상담사' : '고객'}</small>{u.text_masked}</div>)}
          {n < 0 && <p className="muted">통화 시작을 누르면 전사가 실제 시간 순서대로 나옵니다.</p>}</div>
        <div className="card pane">
          <input placeholder="지식 검색" value={q} onChange={e => setQ(e.target.value)} onKeyDown={e => e.key === 'Enter' && api<any[]>('/kms?q=' + encodeURIComponent(q)).then(setHits)} style={{ width: '100%' }} />
          {hits.map(h => <div key={h.kms_id} className="item"><b>{h.title}</b> <small className="muted">{h.src_type}</small><p>{h.body}</p></div>)}
          <h3>AI 추천 {busy && <small className="muted">분석 중…</small>}</h3>
          {feed.map((f, i) => f.kms ? <div key={i} className="item"><b>📘 {kms.current[f.kms].title}</b>{f.cnt > 1 && <span className="tag">×{f.cnt}</span>} <small className="muted">{kms.current[f.kms].src_type}</small><p>{kms.current[f.kms].body.slice(0, 160)}</p></div>
            : <div key={i} className="item"><b>💬 추천 멘트</b> <small className="muted">#{f.at} 고객 {f.emotion}</small><p>{f.say}</p></div>)}
        </div>
        <div className="card pane"><h3>필수 안내 점검</h3>
          {chk?.must.map((m: any) => <div key={m.id} className="chkrow"><span className={'v ' + (m.done ? 'vY' : 'vN')}>{m.done ? '안내함' : '아직'}</span><span className="nm">{m.nm}{m.seq != null && <small> #{m.seq}</small>}</span></div>)}
          <h3>감독자 알림</h3>
          {chk?.alerts.map((a: any) => <div key={a.alert_id} className="chkrow"><span className={'v ' + (a.status === 'OPEN' ? 'vN' : 'vNA')}>{a.kind === 'BANWORD' ? '금지어' : 'AI 주의'}</span><span className="nm">{a.msg} <small>#{a.utt_seq}</small></span></div>)}
          {chk && chk.alerts.length === 0 && <p className="muted">알림 없음</p>}
        </div>
      </div>}
    </section>
  )
}
