import { createContext, useContext, useEffect, useRef, useState, type ReactNode } from 'react'
import { useNavigate } from 'react-router-dom'
import { api, fmtDt, mmss } from '../api'

// HTML 데모의 '오른쪽 콜 상세 패널': 화면 이동 없이 어디서나 콜을 열어 대화·녹취/평가/이력을 본다
const VN: Record<string, string> = { Y: '이행', P: '부분', N: '미이행', NA: '해당 없음' }
const TABS = ['대화·녹취', '평가', '이력'] as const
type Tab = typeof TABS[number]
const Ctx = createContext<(callId: string, tab?: Tab) => void>(() => {})
export const useCallPanel = () => useContext(Ctx)

export function CallPanelProvider({ children }: { children: ReactNode }) {
  const [id, setId] = useState<string | null>(null)
  const [tab, setTab] = useState<Tab>('대화·녹취')
  const [c, setC] = useState<any>(null)
  const [err, setErr] = useState('')
  const [cur, setCur] = useState(-1)
  const [hl, setHl] = useState<number[]>([])
  const au = useRef<HTMLAudioElement>(null)
  const nav = useNavigate()
  const open = (callId: string, t: Tab = '대화·녹취') => { setId(callId); setTab(t); setHl([]) }
  const close = () => { au.current?.pause(); setId(null) }
  useEffect(() => { if (!id) return; setC(null); setErr(''); api('/calls/' + id).then(setC).catch(e => setErr(e.message)) }, [id])
  useEffect(() => { const k = (e: KeyboardEvent) => { if (e.key === 'Escape') close() }; window.addEventListener('keydown', k); return () => window.removeEventListener('keydown', k) }, [])
  const seek = (seq: number) => {
    setTab('대화·녹취')
    const u = c?.utterances.find((x: any) => x.seq === seq)
    setTimeout(() => { if (u && au.current) { au.current.currentTime = (u.start_ms || 0) / 1000; au.current.play().catch(() => {}) } document.getElementById('dwu' + seq)?.scrollIntoView({ block: 'center', behavior: 'smooth' }) }, 50)
  }
  const onTime = () => { const t = (au.current?.currentTime || 0) * 1000; const u = c?.utterances.findLast?.((x: any) => (x.start_ms || 0) <= t); setCur(u ? u.seq : -1) }
  const e = c?.eval
  const hasAudio = c?.recordings?.some((r: any) => r.rec_role === 'ORIGINAL')
  return (
    <Ctx.Provider value={open}>
      {children}
      {id && <div className="dwbg" onClick={close} />}
      <aside id="dw" className={id ? 'on' : ''} aria-hidden={!id} role="dialog" aria-label="콜 상세">
        {id && <>
          <div className="dwh">
            <div className="ih"><b>{id}</b><button className="btn s" onClick={close} aria-label="닫기">닫기 (Esc)</button></div>
            {c && <div className="hint">{c.agent_nm} / {c.team_nm} / {c.prod_nm} / {c.call_type === 'SUB' ? '청약' : '미청약'} / {fmtDt(c.call_start_at)}</div>}
            {c && <div className="row" style={{ gap: 6, marginTop: 6, alignItems: 'center' }}>
              {e ? <span className={'tag ' + (Number(c.score) < 80 ? 't-bad' : 't-good')}>{c.score}점</span> : <span className="tag t-gray">AI 평가 전</span>}
              {c.risk_nm && <span className="tag t-bad">{c.risk_nm}</span>}{c.review && <span className="tag t-blue">확정</span>}</div>}
            <div className="tabs">{TABS.map(t => <a key={t} className={t === tab ? 'on' : ''} onClick={() => setTab(t)}>{t}</a>)}</div>
          </div>
          <div className="dwb">
            {err && <p className="err">{err}</p>}
            {!c && !err && <p className="hint">불러오는 중…</p>}
            {c && tab === '대화·녹취' && <>
              {hasAudio && <audio ref={au} controls preload="metadata" style={{ width: '100%' }} src={`/api/v1/calls/${id}/recordings/ORIGINAL/content`} onTimeUpdate={onTime} />}
              {c.utterances.length === 0 && <p className="hint">전사가 없습니다.</p>}
              {c.utterances.map((u: any) => <div key={u.seq} id={'dwu' + u.seq} className={`ln ${u.speaker === 'AGENT' ? 'dwA' : ''} ${cur === u.seq ? 'dwcur' : ''} ${hl.includes(u.seq) ? 'dwev' : ''}`} onClick={() => seek(u.seq)}>
                <span className="dwT">{mmss(u.start_ms)}</span><span className="dwS">{u.speaker === 'AGENT' ? '상담사' : '고객'}</span><span>{u.text_masked}</span></div>)}
            </>}
            {c && tab === '평가' && (!e ? <p className="hint">아직 AI 평가 결과가 없습니다.</p> : <>
              <p className="why">{e.summary}</p>
              {e.items.map((it: any) => <div key={it.item_id} className="item" style={{ cursor: 'default' }}>
                <div className="ih"><b>{it.item_nm}{it.critical_yn && <span className="tag t-warn" style={{ marginLeft: 6 }}>중대</span>}</b><span className="hint">{it.max_pts}점</span></div>
                {it.checks.map((k: any) => { const v = k.adj_verdict || k.ai_verdict; return <div key={k.check_id} className="chkrow">
                  <span className={'v v' + v}>{VN[v] || '-'}</span><span className="nm">{k.check_nm}{k.adj_verdict && <small> (AI {VN[k.ai_verdict]} → 조정)</small>}{k.note && <small className="note">{k.note}</small>}
                    {k.evidence.length > 0 && <small> 근거 {k.evidence.map((s: number) => <a key={s} onClick={() => { setHl(k.evidence); seek(s) }}>#{s}</a>)}</small>}</span></div> })}
              </div>)}
            </>)}
            {c && tab === '이력' && <>
              <h4 style={{ margin: '4px 0' }}>조정 이력</h4>
              {e?.adjustHist?.length ? <ul className="log">{e.adjustHist.map((h: any, i: number) => <li key={i}>{fmtDt(h.adjusted_at)} {h.adjusted_by} {h.item_id}/{h.check_id} {VN[h.from_verdict]} → {VN[h.to_verdict]}: {h.reason}</li>)}</ul> : <p className="hint">조정 이력이 없습니다.</p>}
              <h4 style={{ margin: '10px 0 4px' }}>처리 이력</h4>
              {c.jobLog?.length ? <ul className="log">{c.jobLog.map((l: any, i: number) => <li key={i} className={l.level}>{fmtDt(l.at)} [{l.stage}] {l.msg}</li>)}</ul> : <p className="hint">처리 이력이 없습니다.</p>}
            </>}
          </div>
          <div className="dwf"><span className="hint">근거 번호를 누르면 그 발화부터 재생합니다.</span><button className="btn s p" onClick={() => { close(); nav('/calls/' + id) }}>검증 화면에서 열기</button></div>
        </>}
      </aside>
    </Ctx.Provider>
  )
}
