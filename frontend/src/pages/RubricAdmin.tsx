import { useEffect, useRef, useState, type ReactNode } from 'react'
import { api, fmtDt, type User } from '../api'

// 평가 기준/스크립트 관리 (HTML 데모 admin-script 화면과 같은 구성)
// 초안 작성 → 승인 요청 → 승인(게시) 또는 반려. 게시된 버전부터 AI 평가 프롬프트와 실시간 필수 안내 점검에 쓰인다.
type Chk = { id: string; l: string; p: number }
type Item = { id: string; n: string; b: string; crit: boolean; c: Chk[] }
type Must = { id?: string; n: string; prod?: string | null; p: string }
type Sec = { t: string; d: string; x: string }
type Script = { sid: string; nm: string; prod: string; prodNm?: string; sec: Sec[] }
type Doc = { sale: Item[]; tm: Item[]; must: Must[]; scripts: Script[] }
type Set_ = {
  set_id: string; ver: string; set_nm: string; status: string; status_nm: string; base_ver?: string; note?: string; doc: Doc
  created_by: string; created_at: string; req_by?: string; req_at?: string; approver?: string; decided_by?: string; decided_at?: string; published_at?: string; reject_reason?: string
}
type Edit = { set_id: string; ver: string; name: string; note: string; doc: Doc }
type Prev = { id: string; rows: { call_id: string; old: number; old_rubric: string; new?: number; err?: string }[]; at: string }

const clone = <T,>(o: T): T => JSON.parse(JSON.stringify(o))
const total = (R: Item[]) => R.reduce((s, I) => s + I.c.reduce((t, x) => t + (+x.p || 0), 0), 0)
const TAG: Record<string, string> = { ACTIVE: 'good', PENDING: 'warn', REJECTED: 'bad', DRAFT: 'gray', ARCHIVED: 'gray' }
const Tag = ({ t, c = 'gray' }: { t: string; c?: string }) => <span className={'tag t-' + c}>{t}</span>
const Card = ({ h, children, style }: { h?: ReactNode; children: ReactNode; style?: React.CSSProperties }) => <div className="card" style={style}>{h && <h3>{h}</h3>}{children}</div>
function Tbl({ h, children }: { h: string[]; children: ReactNode[] }) {
  return <div className="scroll"><table className="stack"><thead><tr>{h.map(x => <th key={x} className={x.startsWith('>') ? 'r' : undefined}>{x.replace(/^>/, '')}</th>)}</tr></thead>
    <tbody>{children.length ? children : <tr><td colSpan={h.length} className="c" style={{ color: 'var(--mut)' }}>해당 데이터가 없습니다.</td></tr>}</tbody></table></div>
}
const reOk = (p: string) => { try { new RegExp(p); return true } catch { return false } }

/** 게시 버전 대비 바뀐 내용 (HTML 데모와 같은 문구) */
function diff(a: Doc, b: Doc): string[] {
  const out: string[] = []
  const cmp = (k: 'sale' | 'tm', lab: string) => {
    const A = a[k], B = b[k]
    B.forEach(I => {
      const J = A.find(x => x.id === I.id); if (!J) { out.push(lab + ' 항목 추가: ' + I.n); return }
      if (J.n !== I.n || J.b !== I.b || !!J.crit !== !!I.crit) out.push(lab + ' 항목 변경: ' + I.n)
      I.c.forEach(x => { const y = J.c.find(z => z.id === x.id); if (!y) out.push(lab + ' ' + I.n + ' / 체크 포인트 추가: ' + x.l); else if (y.l !== x.l || +y.p !== +x.p) out.push(lab + ' ' + I.n + ' / ' + x.l + (+y.p !== +x.p ? ` (${y.p}→${x.p}점)` : ' 문구 변경')) })
      J.c.forEach(y => { if (!I.c.find(z => z.id === y.id)) out.push(lab + ' ' + I.n + ' / 체크 포인트 삭제: ' + y.l) })
    })
    A.forEach(J => { if (!B.find(x => x.id === J.id)) out.push(lab + ' 항목 삭제: ' + J.n) })
  }
  cmp('sale', '청약'); cmp('tm', '미청약')
  b.must.forEach(m => { const o = a.must.find(x => x.n === m.n); if (!o) out.push('필수 안내 추가: ' + m.n); else if (o.p !== m.p) out.push('필수 안내 인식 표현 변경: ' + m.n) })
  a.must.forEach(o => { if (!b.must.find(x => x.n === o.n)) out.push('필수 안내 삭제: ' + o.n) })
  ;(b.scripts || []).forEach(s => { const o = (a.scripts || []).find(x => x.sid === s.sid); if (JSON.stringify(o?.sec) !== JSON.stringify(s.sec)) out.push('스크립트 변경: ' + s.nm) })
  return out
}
const uid = (arr: { id: string }[], pre: string) => { let i = arr.length + 1; while (arr.some(x => x.id === pre + i)) i++; return pre + i }

const TABS: [string, string][] = [['sale', '청약 콜 평가 기준'], ['tm', '미청약 콜 평가 기준'], ['must', '실시간 필수 안내'], ['script', '표준 스크립트']]
const G = (cols: string, extra: React.CSSProperties = {}): React.CSSProperties => ({ display: 'grid', gap: 6, alignItems: 'center', marginTop: 6, gridTemplateColumns: cols, ...extra })

export default function RubricAdmin({ user }: { user: User }) {
  const [data, setData] = useState<{ sets: Set_[]; active: string; evaluated: number } | null>(null)
  const [edit, setEdit] = useState<Edit | null>(null)
  const [tab, setTab] = useState('sale')
  const [prev, setPrev] = useState<Prev | null>(null)
  const [busy, setBusy] = useState(false)
  const [toast, setToast] = useState('')
  const [dec, setDec] = useState<Record<string, { ap: string; rj: string }>>({})
  const tm = useRef<number>(0)
  const canEdit = ['QA', 'SYSADMIN'].includes(user.role_cd)
  const say = (t: string) => { setToast(t); clearTimeout(tm.current); tm.current = window.setTimeout(() => setToast(''), 3500) }
  const load = () => api('/rubric-sets').then(setData).catch(e => say(e.message))
  useEffect(() => { load() }, [])
  const run = async (fn: () => Promise<any>, ok?: string) => { try { const r = await fn(); if (ok) say(ok); await load(); return r } catch (e: any) { say(e.message); return null } }
  if (!data) return <p className="hint">불러오는 중…</p>

  const L = data.sets
  const P = L.find(x => x.set_id === data.active) || L[L.length - 1]
  const pend = L.filter(x => x.status === 'PENDING')
  const drafts = L.filter(x => x.status === 'DRAFT')
  const open = (s: Set_) => { setEdit({ set_id: s.set_id, ver: s.ver, name: s.set_nm, note: s.note || '', doc: clone(s.doc) }); setTab('sale'); setPrev(null) }
  const upd = (f: (d: Edit) => void) => setEdit(e => { if (!e) return e; const n = clone(e); f(n); return n })
  const body = (e: Edit) => ({ ver: e.ver, name: e.name, note: e.note, doc: e.doc })

  const newDraft = (from?: string) => run(async () => { const s = await api<Set_>('/rubric-sets', { body: from ? { from } : {} }); open(s); return s })
  const saveDraft = () => edit && run(() => api(`/rubric-sets/${edit.set_id}`, { method: 'PUT', body: body(edit) }), '초안을 저장했습니다.')
  const discard = () => edit && run(async () => { await api(`/rubric-sets/${edit.set_id}`, { method: 'DELETE' }); setEdit(null); setPrev(null) }, '초안을 삭제했습니다.')
  const request = () => {
    if (!edit) return
    const v = edit.doc, err: string[] = []
    if (!edit.note.trim()) err.push('변경 사유를 적어 주세요.')
    if (total(v.sale) !== 100) err.push(`청약 콜 기준 합계가 100점이 아닙니다 (${total(v.sale)}점).`)
    if (total(v.tm) !== 100) err.push(`미청약 콜 기준 합계가 100점이 아닙니다 (${total(v.tm)}점).`)
    if ([...v.sale, ...v.tm].some(I => !I.n.trim() || !I.c.length || I.c.some(x => !x.l.trim()))) err.push('비어 있는 항목명/체크 포인트가 있습니다.')
    v.must.forEach(m => { if (!reOk(m.p)) err.push('필수 안내 인식 표현 형식 오류: ' + m.n) })
    if (!diff(P.doc, v).length) err.push('바뀐 내용이 없습니다.')
    if (err.length) { say(err[0]); return }
    run(async () => { await api(`/rubric-sets/${edit.set_id}/request`, { body: body(edit) }); setEdit(null); setPrev(null) }, edit.ver + ' 승인을 요청했습니다.')
  }
  const decide = (x: Set_, ok: boolean) => {
    const d = dec[x.set_id] || { ap: 'QA 팀장', rj: '' }
    if (!ok && !d.rj.trim()) { say('반려 사유를 적어 주세요.'); return }
    run(() => api(`/rubric-sets/${x.set_id}/${ok ? 'approve' : 'reject'}`, { body: { approver: d.ap, reason: d.rj } }),
      ok ? x.ver + '를 게시했습니다. 지금부터 AI 평가와 실시간 점검에 적용됩니다.' : x.ver + '를 반려했습니다.')
  }
  const preview = async () => {
    if (!edit || busy) return
    setBusy(true); setPrev({ id: edit.set_id, rows: [], at: '' })
    try { const r = await api<{ rows: Prev['rows']; at: string }>(`/rubric-sets/${edit.set_id}/preview`, { body: body(edit) }); setPrev({ id: edit.set_id, rows: r.rows, at: r.at }) }
    catch (e: any) { say(e.message); setPrev(null) } finally { setBusy(false) }
  }

  // ---------- 편집기 ----------
  const rubEditor = (R: Item[], k: 'sale' | 'tm', ro: boolean) => {
    const tt = total(R)
    const sum = <p className="hint">합계 <b className={tt === 100 ? 'g' : 'r'} style={{ color: tt === 100 ? 'var(--good)' : 'var(--bad)' }}>{tt}점</b> / 100점 {tt === 100 ? '' : '(게시하려면 100점이어야 합니다)'} / 항목 {R.length}개 / 체크 포인트 {R.reduce((s, I) => s + I.c.length, 0)}개</p>
    if (ro) return <>{sum}<Tbl h={['평가 항목', '근거', '체크 포인트', '>배점']}>{R.flatMap(I => I.c.map((x, j) => <tr key={I.id + x.id}><td>{j ? '' : <><b>{I.n}</b>{I.crit && <> <Tag t="중대" c="warn" /></>}</>}</td><td>{j ? '' : I.b}</td><td>{x.l}</td><td className="r">{+x.p || 0}</td></tr>))}</Tbl></>
    return <>{sum}
      {R.map((I, i) => <div className="item" key={I.id} style={{ marginBottom: 8, cursor: 'default' }}>
        <div style={G('2fr 1fr auto auto auto')}>
          <input className="inp" aria-label="항목명" value={I.n} onChange={e => upd(d => { d.doc[k][i].n = e.target.value })} />
          <input className="inp" aria-label="근거" placeholder="근거 (가이드)" value={I.b} onChange={e => upd(d => { d.doc[k][i].b = e.target.value })} />
          <label className="hint" style={{ whiteSpace: 'nowrap' }}><input type="checkbox" checked={I.crit} onChange={e => upd(d => { d.doc[k][i].crit = e.target.checked })} /> 중대 항목</label>
          <b className="hint" style={{ whiteSpace: 'nowrap' }}>{I.c.reduce((s, x) => s + (+x.p || 0), 0)}점</b>
          <button className="btn s" onClick={() => upd(d => { d.doc[k].splice(i, 1) })}>항목 삭제</button>
        </div>
        {I.c.map((x, j) => <div key={x.id} style={G('36px 1fr 80px auto', { paddingLeft: 8 })}>
          <span className="hint">{x.id}</span>
          <input className="inp" aria-label="체크 포인트" value={x.l} onChange={e => upd(d => { d.doc[k][i].c[j].l = e.target.value })} />
          <input className="inp" type="number" min={0} max={50} aria-label="배점" value={+x.p || 0} onChange={e => upd(d => { d.doc[k][i].c[j].p = +e.target.value || 0 })} />
          <button className="btn s" onClick={() => upd(d => { d.doc[k][i].c.splice(j, 1) })}>삭제</button>
        </div>)}
        <button className="btn s" style={{ margin: '6px 0 0 8px' }} onClick={() => upd(d => { const C = d.doc[k][i].c; let n = C.length + 1; while (C.some(x => x.id === 'c' + n)) n++; C.push({ id: 'c' + n, l: '새 체크 포인트', p: 5 }) })}>+ 체크 포인트</button>
      </div>)}
      <button className="btn" onClick={() => upd(d => { const R2 = d.doc[k]; R2.push({ id: uid(R2, 'it'), n: '새 평가 항목', b: '', crit: false, c: [{ id: 'c1', l: '새 체크 포인트', p: 5 }] }) })}>+ 평가 항목 추가</button>
    </>
  }
  const mustEditor = (M: Must[], ro: boolean) => {
    const hd = <p className="hint">실시간 상담 화면의 '필수 안내 점검'에 쓰입니다. 상담사 발화에 인식 표현 중 하나가 나오면 '안내함'으로 표시합니다. 표현은 | 로 구분합니다.</p>
    if (ro) return <>{hd}<Tbl h={['필수 안내', '인식 표현', '상품']}>{M.map((m, i) => <tr key={i}><td>{m.n}</td><td><code>{m.p}</code></td><td>{m.prod ? (P.doc.scripts.find(s => s.prod === m.prod)?.prodNm || m.prod) : '전체'}</td></tr>)}</Tbl></>
    return <>{hd}{M.map((m, i) => <div key={i} style={G('220px 1fr auto')}>
      <input className="inp" aria-label="필수 안내" value={m.n} onChange={e => upd(d => { d.doc.must[i].n = e.target.value })} />
      <input className="inp" aria-label="인식 표현" value={m.p} style={reOk(m.p) ? undefined : { borderColor: 'var(--bad)' }} onChange={e => upd(d => { d.doc.must[i].p = e.target.value })} />
      <button className="btn s" onClick={() => upd(d => { d.doc.must.splice(i, 1) })}>삭제</button>
    </div>)}
      <button className="btn s" style={{ marginTop: 8 }} onClick={() => upd(d => { d.doc.must.push({ n: '새 필수 안내', p: '표현1|표현2', prod: null }) })}>+ 필수 안내 추가</button></>
  }
  const scriptEditor = (S: Script[], ro: boolean) => <>
    <p className="hint">상품별 청약 표준 스크립트입니다. AI 평가 때 '같은 뜻으로 안내했는지' 판단하는 참고 문구로 프롬프트에 들어갑니다.</p>
    {S.map((s, si) => <details className="item" key={s.sid} open={si === 0} style={{ marginBottom: 8, cursor: 'default' }}>
      <summary style={{ cursor: 'pointer' }}><b>{s.nm}</b> <span className="hint">{s.prodNm || s.prod} / 구간 {s.sec.length}개</span></summary>
      {s.sec.map((x, j) => <div key={j} style={{ margin: '8px 0' }}>
        <div className="row" style={{ gap: 6 }}>
          <input className="inp" style={{ width: 120 }} aria-label="구간" value={x.t} disabled={ro} onChange={e => upd(d => { d.doc.scripts[si].sec[j].t = e.target.value })} />
          <input className="inp" style={{ flex: 1 }} aria-label="안내 내용" value={x.d} disabled={ro} onChange={e => upd(d => { d.doc.scripts[si].sec[j].d = e.target.value })} />
          {!ro && <button className="btn s" onClick={() => upd(d => { d.doc.scripts[si].sec.splice(j, 1) })}>삭제</button>}
        </div>
        <textarea className="inp" style={{ width: '100%', minHeight: 54, marginTop: 4 }} aria-label="표준 문구" value={x.x} disabled={ro} onChange={e => upd(d => { d.doc.scripts[si].sec[j].x = e.target.value })} />
      </div>)}
      {!ro && <button className="btn s" onClick={() => upd(d => { d.doc.scripts[si].sec.push({ t: '새 구간', d: '', x: '' }) })}>+ 구간 추가</button>}
    </details>)}</>
  const editor = (doc: Doc, ro: boolean) => tab === 'must' ? mustEditor(doc.must, ro) : tab === 'script' ? scriptEditor(doc.scripts, ro) : rubEditor(doc[tab as 'sale' | 'tm'], tab as 'sale' | 'tm', ro)
  const tabs = <div className="row" style={{ gap: 4, marginBottom: 10 }}>{TABS.map(([k, t]) => <button key={k} className={'btn s' + (tab === k ? ' p' : '')} onClick={() => setTab(k)}>{t}</button>)}</div>

  const prevBox = () => {
    const pv = prev && edit && prev.id === edit.set_id ? prev : null
    return <>
      <p className="hint">이 초안 기준으로, 이미 AI 평가된 콜을 실제 AI로 다시 평가해 점수가 어떻게 바뀌는지 봅니다. 저장된 평가 결과는 바꾸지 않습니다.</p>
      {!data.evaluated ? <p className="hint">아직 AI 평가된 콜이 없습니다. 검증 화면에서 먼저 AI 평가를 실행해 주세요.</p> : <>
        <button className="btn" disabled={busy} onClick={preview}>{busy ? '미리 재평가 중…' : `평가된 콜 ${Math.min(data.evaluated, 5)}건 미리 재평가 (실제 AI)`}</button>
        {pv && pv.at && <><Tbl h={['콜', '현재 점수 (기준)', '새 기준 점수', '차이']}>{pv.rows.map(r => <tr key={r.call_id}><td>{r.call_id}</td><td>{r.old}점 <span className="hint">{r.old_rubric}</span></td>
          <td>{r.err ? <span style={{ color: 'var(--bad)' }}>{r.err}</span> : r.new + '점'}</td><td>{r.err || r.new == null ? '' : (r.new - r.old > 0 ? '+' : '') + Math.round((r.new - r.old) * 10) / 10}</td></tr>)}</Tbl>
          <p className="hint">{fmtDt(pv.at)} 실행 / 실제 AI 결과</p></>}
      </>}
    </>
  }

  const sub = `청약 ${P.doc.sale.length}항목 ${total(P.doc.sale)}점 / 미청약 ${P.doc.tm.length}항목 ${total(P.doc.tm)}점 / 필수 안내 ${P.doc.must.length}개. 이미 평가된 콜은 평가 당시 기준 버전으로 점수가 유지됩니다.`
  const d = edit ? diff(P.doc, edit.doc) : []
  return (
    <section>
      <div className="ph"><h2>평가 기준/스크립트</h2></div>
      <p className="sub">AI 평가 기준(항목/체크 포인트/배점), 실시간 필수 안내, 상품별 표준 스크립트를 버전으로 관리합니다. 초안 작성 → 승인 요청 → 승인/게시 순서로 바뀌고, 게시된 버전부터 AI 평가와 실시간 점검에 적용됩니다.</p>

      <Card h="현재 적용 중">
        <div className="row" style={{ gap: 8, alignItems: 'center', flexWrap: 'wrap' }}><b>{P.ver}</b><Tag t="게시" c="good" />
          <span className="hint">{P.set_nm} / 게시 {fmtDt(P.published_at) || '-'} / 작성 {P.created_by} / 승인 {P.approver || '-'}</span></div>
        <p className="hint" style={{ margin: '6px 0 0' }}>{sub}</p>
        <div className="row" style={{ gap: 6, marginTop: 8 }}>
          {canEdit && !edit && <button className="btn p" onClick={() => newDraft()}>새 버전 만들기</button>}
          {!canEdit && <span className="hint">QA/컴플라이언스 관리자와 시스템 관리자만 바꿀 수 있습니다.</span>}
        </div>
      </Card>

      {pend.length > 0 && <Card h="승인 대기" style={{ marginTop: 12 }}>{pend.map(x => {
        const dd = diff(P.doc, x.doc), v = dec[x.set_id] || { ap: 'QA 팀장', rj: '' }
        const setV = (o: Partial<typeof v>) => setDec({ ...dec, [x.set_id]: { ...v, ...o } })
        return <div className="item low" key={x.set_id} style={{ cursor: 'default' }}>
          <div className="ih"><b>{x.ver}</b><Tag t="승인 대기" c="warn" /><span className="hint">요청 {x.req_by || x.created_by} / {fmtDt(x.req_at)}</span></div>
          <p className="why">{x.note}</p>
          <ul className="hint" style={{ margin: '4px 0 6px 18px' }}>{dd.slice(0, 12).map((t, i) => <li key={i}>{t}</li>)}{dd.length > 12 && <li>외 {dd.length - 12}건</li>}</ul>
          {canEdit && <div className="row" style={{ gap: 6, alignItems: 'center', flexWrap: 'wrap' }}>
            <label className="hint" htmlFor={'rbap_' + x.set_id}>승인자</label>
            <select id={'rbap_' + x.set_id} className="inp" value={v.ap} onChange={e => setV({ ap: e.target.value })}><option>QA 팀장</option><option>컴플라이언스 팀장</option></select>
            <input className="inp" placeholder="반려 사유 (반려 시 필수)" style={{ flex: 1, minWidth: 160 }} value={v.rj} onChange={e => setV({ rj: e.target.value })} />
            <button className="btn s p" onClick={() => decide(x, true)}>승인 후 게시</button>
            <button className="btn s" onClick={() => decide(x, false)}>반려</button>
          </div>}
        </div>
      })}</Card>}

      {edit ? <>
        <Card h={'초안 편집 / ' + edit.ver} style={{ marginTop: 12 }}>
          <div className="row" style={{ gap: 6, flexWrap: 'wrap', marginBottom: 8 }}>
            <label className="hint" htmlFor="rbver">버전</label><input id="rbver" className="inp" style={{ width: 150 }} value={edit.ver} onChange={e => upd(x => { x.ver = e.target.value })} />
            <label className="hint" htmlFor="rbname">기준 이름</label><input id="rbname" className="inp" style={{ flex: 1, minWidth: 220 }} value={edit.name} onChange={e => upd(x => { x.name = e.target.value })} />
          </div>
          {tabs}{editor(edit.doc, false)}
        </Card>
        <div className="split" style={{ marginTop: 12 }}>
          <Card h={`변경 내용 (${d.length}건)`}>{d.length ? <ul className="hint" style={{ margin: '0 0 0 18px' }}>{d.map((t, i) => <li key={i}>{t}</li>)}</ul> : <p className="hint">아직 바뀐 내용이 없습니다.</p>}</Card>
          <Card h="미리 재평가">{prevBox()}</Card>
        </div>
        <Card h="승인 요청" style={{ marginTop: 12 }}>
          <div className="field"><label htmlFor="rbnote">변경 사유 (필수)</label>
            <textarea id="rbnote" className="inp" style={{ width: '100%' }} placeholder="예: 면책 안내 체크 포인트 배점 상향 (금감원 TM 가이드 개정 반영)" value={edit.note} onChange={e => upd(x => { x.note = e.target.value })} /></div>
          <div className="row" style={{ gap: 6 }}>
            <button className="btn" onClick={saveDraft}>초안 저장</button>
            <button className="btn p" onClick={request}>승인 요청</button>
            <button className="btn" onClick={discard}>초안 삭제</button>
            <button className="btn" onClick={() => { setEdit(null); setPrev(null) }}>닫기</button>
          </div>
        </Card>
      </> : <>
        <Card h={'기준 보기 / ' + P.ver} style={{ marginTop: 12 }}>{tabs}{editor(P.doc, true)}</Card>
        {drafts.length > 0 && canEdit && <Card h="작성 중인 초안" style={{ marginTop: 12 }}>{drafts.map(x => <div className="row" key={x.set_id} style={{ gap: 6, alignItems: 'center' }}>
          <b>{x.ver}</b><span className="hint">{x.created_by} / {fmtDt(x.created_at)}</span><button className="btn s" onClick={() => open(x)}>이어서 편집</button></div>)}</Card>}
      </>}

      <Card h="버전 이력" style={{ marginTop: 12 }}>
        <Tbl h={['버전', '상태', '변경 사유', '작성', '승인/반려', '게시', '']}>{L.map(x => <tr key={x.set_id}>
          <td>{x.ver}</td><td><Tag t={x.status_nm} c={TAG[x.status]} /></td>
          <td>{x.note}{x.reject_reason && <><br /><span className="hint">반려: {x.reject_reason}</span></>}</td>
          <td>{x.created_by}<br /><span className="hint">{fmtDt(x.created_at)}</span></td>
          <td>{x.approver || '-'}{x.decided_at && <><br /><span className="hint">{fmtDt(x.decided_at)}</span></>}</td>
          <td>{fmtDt(x.published_at) || '-'}</td>
          <td>{canEdit && !edit && <button className="btn s" onClick={() => newDraft(x.set_id)}>이 버전으로 초안</button>}</td>
        </tr>)}</Tbl>
      </Card>
      {toast && <div className="toast" role="status">{toast}</div>}
    </section>
  )
}
