import { useEffect, useState } from 'react'
import { api, fmtDt, type User } from '../api'

const won = (v: number) => v === 1 ? '가입' : v >= 100000000 ? `${v / 100000000}억 원` : v >= 10000 ? `${(v / 10000).toLocaleString()}만 원` : v ? `${v.toLocaleString()}원` : '-'
const ST: Record<string, string> = { 충분: '', 부족: 'warn', 없음: 'bad' }

// 보장분석: 조회 동의 → 마이데이터 조회(지금은 가상 응답 게이트웨이) → 공백 계산(규칙) → AI 설명/상품 제안 → 셀프 URL
export default function Coverage({ user }: { user: User }) {
  const [custs, setCusts] = useState<any[]>([])
  const [cid, setCid] = useState('K1')
  const [d, setD] = useState<any>(null)
  const [ren, setRen] = useState<any[]>([])
  const [eps, setEps] = useState<any[]>([])
  const [err, setErr] = useState('')
  const [wait, setWait] = useState('')
  useEffect(() => { api<any[]>('/coverage/customers').then(setCusts); api<any[]>('/coverage/renewals').then(setRen); api<any[]>('/coverage/endpoints').then(setEps) }, [])
  useEffect(() => { api('/coverage/' + cid).then(setD) }, [cid])
  const act = async (path: string, label: string) => { setErr(''); setWait(label); try { setD(await api(`/coverage/${cid}/${path}`, { method: 'POST' })); api<any[]>('/coverage/renewals').then(setRen) } catch (e: any) { setErr(e.message) } finally { setWait('') } }
  if (!d) return <p className="muted">불러오는 중…</p>
  const snap = d.snapshot
  const pol = snap ? JSON.parse(snap.contracts) : []
  const gaps = snap ? JSON.parse(snap.gaps) : []
  const A = snap?.ai_result ? JSON.parse(snap.ai_result) : null
  return (
    <section>
      <div className="ph"><h2>보장분석</h2>
        <select value={cid} onChange={e => setCid(e.target.value)}>{custs.map(c => <option key={c.cust_id} value={c.cust_id}>{c.cust_id} {c.cust_label}</option>)}</select>
        <span className="muted">연동: {d.gateway === 'MOCK' ? '가상 응답 (구축 시 마이데이터/AIG API로 교체)' : d.gateway}</span><span className="sp" />
        {!d.consent ? <button className="pri" onClick={() => act('consent', '동의 기록 중')}>고객 조회 동의 받기</button>
          : <><span className="tag">동의 ~{fmtDt(d.consent.expire_at)}</span><button className="pri" onClick={() => act('fetch', '데이터 조회 중 (API 연동)')}>보험 조회</button></>}
        {snap && <button onClick={() => act('ai', 'AI 분석 중')}>AI 설명/상품 제안</button>}
        {snap && <button onClick={() => act('link', 'URL 만드는 중')}>셀프 URL 보내기</button>}</div>
      {wait && <p className="muted">⏳ {wait}…</p>}{err && <p className="err">{err}</p>}
      {snap && <div className="split">
        <div className="card pane">
          <h3>가입 보험 {pol.length}건 <small className="muted">{fmtDt(snap.created_at)} 조회</small></h3>
          <table className="tbl stack"><thead><tr><th>보험사</th><th>상품</th><th>기간</th><th>월 보험료</th><th>담보</th></tr></thead>
            <tbody>{pol.map((p: any) => <tr key={p.no}><td>{p.insurer}</td><td>{p.prod}{p.renew && <span className="tag">갱신형</span>}</td><td>{p.start} ~ {p.end}</td><td className="num">{p.pay.toLocaleString()}원</td>
              <td>{p.cov.map((c: any) => `${c.name} ${won(c.amt)}`).join(', ')}</td></tr>)}</tbody></table>
          <h3>보장 공백 (권장 기준 대비)</h3>
          <table className="tbl stack"><thead><tr><th>보장</th><th>현재</th><th>권장</th><th>상태</th></tr></thead>
            <tbody>{gaps.map((g: any) => <tr key={g.k}><td>{g.name}</td><td>{won(g.amt)}</td><td>{won(g.need)}</td><td><span className={'tag ' + ST[g.st]}>{g.st}</span></td></tr>)}</tbody></table>
          <p className="muted">권장 기준은 연령대별 예시 값이며 관리자 설정(cov.std)에서 바꿉니다. 공백 판정은 규칙으로 계산합니다.</p>
        </div>
        <div className="card pane">
          {A ? <><h3>AI 설명</h3><p>{A.explain}</p>
            <h3>AIG 상품 제안</h3><ul>{(A.proposals || []).map((p: any, i: number) => <li key={i}><b>{p.prod_cd}</b> {p.why} <small className="muted">보험료: {p.premium}</small></li>)}</ul>
            <p><b>기존 보험과 비교</b> {A.compare}</p><p className="risk">{A.caution}</p>
            <p className="muted">기존 보험 해지/전환 권유는 하지 않습니다. 보험료는 청약시스템 계산 값(지금은 공시 예시만)입니다.</p></>
            : <p className="muted">AI 설명을 실행하면 공백과 상품 담보를 근거로 설명/제안을 만듭니다.</p>}
          <h3>셀프 URL</h3><ul className="log">{d.links.map((l: any) => <li key={l.link_id}>/coverage/self/{l.link_id} ~{fmtDt(l.expire_at)} / 열람 {JSON.parse(l.views || '[]').length}회</li>)}{d.links.length === 0 && <li className="muted">없음</li>}</ul>
        </div>
      </div>}
      <div className="split">
        <div className="card pane"><h3>90일 내 만기/갱신</h3><ul className="log">{ren.map((r, i) => <li key={i}>{r.cust_id} {r.prod} {r.kind} {r.end} (D-{r.days})</li>)}{ren.length === 0 && <li className="muted">조회한 고객 중 없음</li>}</ul></div>
        <div className="card pane"><details><summary>API 연동 규격과 호출 로그</summary>
          <table className="tbl stack"><tbody>{eps.map(e => <tr key={e.path}><td>{e.m}</td><td>{e.path}</td><td>{e.nm}</td><td className="muted">{e.src}</td></tr>)}</tbody></table>
          <ul className="log">{d.apiLog.map((l: any, i: number) => <li key={i}>{fmtDt(l.created_at)} {l.endpoint} {l.status_code} {l.elapsed_ms}ms</li>)}</ul></details></div>
      </div>
    </section>
  )
}
