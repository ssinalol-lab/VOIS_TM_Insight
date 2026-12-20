// 백엔드 API 호출. 인증 연동 전까지 로그인 사용자를 X-User / X-Role 헤더로 보낸다.
export type User = { user_id: string; user_nm: string; role_cd: Role; center_id?: string; team_id?: string; agent_id?: string; center_nm?: string; team_nm?: string }
export type Role = 'QA' | 'CENTER' | 'LEADER' | 'AGENT' | 'PARTNER' | 'SYSADMIN'
export const ROLE_NM: Record<Role, string> = { QA: 'QA/컴플라이언스 관리자', CENTER: '센터장', LEADER: '팀장', AGENT: '상담사', PARTNER: '협력사 관리자', SYSADMIN: '시스템 관리자' }

const KEY = 'vois_login'
export const me = (): User | null => { try { return JSON.parse(localStorage.getItem(KEY) || 'null') } catch { return null } }
export const setMe = (u: User | null) => (u ? localStorage.setItem(KEY, JSON.stringify(u)) : localStorage.removeItem(KEY))

export class ApiError extends Error { constructor(public status: number, msg: string) { super(msg) } }

export async function api<T = any>(path: string, opt: { method?: string; body?: any; form?: FormData } = {}): Promise<T> {
  const u = me()
  const h: Record<string, string> = {}
  if (u) { h['X-User'] = u.user_id; h['X-Role'] = u.role_cd }
  let body: BodyInit | undefined
  if (opt.form) body = opt.form
  else if (opt.body !== undefined) { h['Content-Type'] = 'application/json'; body = JSON.stringify(opt.body) }
  document.body.classList.add('busy')
  try {
    const r = await fetch('/api/v1' + path, { method: opt.method || (body ? 'POST' : 'GET'), headers: h, body })
    const t = await r.text()
    const j = t ? JSON.parse(t) : null
    if (!r.ok) throw new ApiError(r.status, j?.error || `HTTP ${r.status}`)
    return j as T
  } finally { document.body.classList.remove('busy') }
}

export const fmtDt = (s?: string) => (s ? new Date(s).toLocaleString('ko-KR', { timeZone: 'Asia/Seoul', month: '2-digit', day: '2-digit', hour: '2-digit', minute: '2-digit' }) : '')
export const mmss = (ms?: number) => { const s = Math.floor((ms || 0) / 1000); return `${String(Math.floor(s / 60)).padStart(2, '0')}:${String(s % 60).padStart(2, '0')}` }
