import { useEffect, useRef, useState } from 'react'
import { api, type User } from '../api'

// AI Tutor: 시나리오 생성 → 고객 역할 롤플레이(텍스트/음성) → AI 평가
// 음성은 지금 브라우저 음성(Web Speech)으로, 파워보이스 STT/TTS가 준비되면 같은 자리에 붙인다.
const SR: any = (window as any).SpeechRecognition || (window as any).webkitSpeechRecognition

export default function Tutor({ user }: { user: User }) {
  const [prods, setProds] = useState<any[]>([])
  const [prod, setProd] = useState('')
  const [persona, setPersona] = useState('')
  const [s, setS] = useState<any>(null)
  const [hist, setHist] = useState<any[]>([])
  const [text, setText] = useState('')
  const [tts, setTts] = useState(localStorage.getItem('vois_txm') === 'voice')
  const [err, setErr] = useState('')
  const [listening, setListening] = useState(false)
  const end = useRef<HTMLDivElement>(null)
  const agentId = user.agent_id || ''
  useEffect(() => { api<any[]>('/products').then(p => { setProds(p); setProd(p[0]?.prod_cd || '') }); if (agentId) api<any[]>('/tutor/sessions?agentId=' + agentId).then(setHist) }, [])
  useEffect(() => { end.current?.scrollIntoView({ behavior: 'smooth' }) }, [s])
  const sc = s ? JSON.parse(s.scenario) : null
  const turns: any[] = s ? JSON.parse(s.turns) : []
  const speak = (t: string) => { if (!tts || !window.speechSynthesis) return; const u = new SpeechSynthesisUtterance(t); u.lang = 'ko-KR'; speechSynthesis.cancel(); speechSynthesis.speak(u) }
  const go = async (fn: () => Promise<any>) => { setErr(''); try { const r = await fn(); setS(r); const t = JSON.parse(r.turns); const last = t[t.length - 1]; if (last?.who === 'CUST') speak(last.text); return r } catch (e: any) { setErr(e.message) } }
  const send = async () => { if (!text.trim()) return; const t = text; setText(''); await go(() => api(`/tutor/sessions/${s.session_id}/turn`, { body: { text: t } })) }
  const listen = () => {
    if (!SR) return setErr('이 브라우저는 음성 인식을 지원하지 않습니다.')
    const r = new SR(); r.lang = 'ko-KR'; r.interimResults = false
    r.onresult = (e: any) => setText(e.results[0][0].transcript); r.onend = () => setListening(false); setListening(true); r.start()
  }
  if (!agentId) return <p className="muted">상담사 계정으로 로그인하세요.</p>
  return (
    <section>
      <div className="ph"><h2>AI Tutor 연습</h2>
        <select value={prod} onChange={e => setProd(e.target.value)}>{prods.map(p => <option key={p.prod_cd} value={p.prod_cd}>{p.prod_nm}</option>)}</select>
        <input placeholder="고객 페르소나/난이도 (비우면 자동)" value={persona} onChange={e => setPersona(e.target.value)} style={{ width: 280 }} />
        <button className="pri" onClick={() => go(() => api('/tutor/sessions', { body: { agentId, prodCd: prod, persona, mode: tts ? 'VOICE' : 'TEXT' } }))}>새 시나리오 (AI)</button>
        <label className="chkl"><input type="checkbox" checked={tts} onChange={e => { setTts(e.target.checked); localStorage.setItem('vois_txm', e.target.checked ? 'voice' : 'text') }} /> 음성 대화</label></div>
      {err && <p className="err">{err}</p>}
      {sc && <div className="split">
        <div className="card pane">
          <div className="tx">{turns.map((t, i) => <div key={i} className={`ut ${t.who === 'AGENT' ? 'ag' : 'cu'}`}><small>{t.who === 'AGENT' ? '나' : '고객'}{t.mood ? ` / ${t.mood}` : ''}</small>{t.text}{t.hint && <small className="note">힌트: {t.hint}</small>}</div>)}<div ref={end} /></div>
          {s.score == null && <div className="form">
            <input style={{ flex: 1 }} value={text} onChange={e => setText(e.target.value)} onKeyDown={e => e.key === 'Enter' && !e.nativeEvent.isComposing && send()} placeholder="상담사로서 말할 내용" />
            {tts && <button onClick={listen}>{listening ? '듣는 중…' : '🎤 말하기'}</button>}
            <button className="pri" onClick={send}>보내기</button>
            <button onClick={() => go(() => api(`/tutor/sessions/${s.session_id}/finish`, { method: 'POST' }))}>끝내고 평가</button></div>}
        </div>
        <div className="card pane">
          <h3>{sc.title}</h3>
          <p>고객: {sc.customer?.age}세 {sc.customer?.sex} / {sc.customer?.persona}</p>
          <p className="muted">걱정: {sc.customer?.concern} / 거절: {sc.customer?.objection}</p>
          <p><b>목표</b> {sc.goal}</p>
          <p><b>꼭 안내할 것</b></p><ul>{(sc.must || []).map((m: string, i: number) => <li key={i}>{m}</li>)}</ul>
          {sc.result && <div className="card"><div className="score"><b>{s.score}</b>점</div>
            <p><b>잘한 점</b> {sc.result.good?.join(' / ')}</p><p><b>개선할 점</b> {sc.result.improve?.join(' / ')}</p>
            <ul>{(sc.result.must || []).map((m: any, i: number) => <li key={i}>{m.done ? '✓' : '✗'} {m.item}</li>)}</ul><p className="muted">{sc.result.tip}</p></div>}
        </div>
      </div>}
      {!sc && <><h3>지난 연습</h3><ul className="log">{hist.map(h => <li key={h.session_id}><button className="link" onClick={() => api('/tutor/sessions/' + h.session_id).then(setS)}>{JSON.parse(h.scenario).title}</button> {h.score != null ? h.score + '점' : '진행 중'}</li>)}{hist.length === 0 && <li className="muted">없음</li>}</ul></>}
    </section>
  )
}
