import { get, del } from '@/utils/request'

/** O1 GET /monitor/session/page — 在线会话查询（F-13） */
export function pageSession(params, config) {
  return get('/monitor/session/page', params, config)
}

/** O2 DELETE /monitor/session/{sessionKey} — 强制下线（F-14） */
export function forceLogout(sessionKey) {
  return del(`/monitor/session/${sessionKey}`)
}
