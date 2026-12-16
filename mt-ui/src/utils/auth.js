/**
 * 会话与登录辅助（tech-spec §7.3）
 * 约束：会话 ID 不落 localStorage（tech-spec §7.3 禁止项），仅保存在内存；
 *      刷新页面后由 HttpOnly Cookie `MT_SID` 继续维持会话（withCredentials: true）。
 */
const REASON_KEY = 'mtrb:login:reason'
const TENANT_CODE_KEY = 'mtrb:login:tenantCode'

/** 内存中的会话 ID（登录响应 X-Session-Id / body.sessionId） */
let sessionId = null

/** endSession 进行中：避免拆页/401 拦截器重复跳转登录 */
let sessionEnding = false

/** 标记正在结束会话（登出、被踢等统一出口） */
export function markSessionEnding() {
  sessionEnding = true
}

/** 结束会话流程收尾 */
export function clearSessionEnding() {
  sessionEnding = false
}

export function isSessionEnding() {
  return sessionEnding
}

export function setSessionId(id) {
  sessionId = id || null
}

export function getSessionId() {
  return sessionId
}

export function clearSessionId() {
  sessionId = null
}

/** 登录页跳转原因（§4.6 规则 2：被踢下线后登录页 el-alert 展示一次） */
export function setLoginReason(msg) {
  try {
    sessionStorage.setItem(REASON_KEY, msg || '')
  } catch (e) {
    /* 忽略隐私模式下的存储异常 */
  }
}

export function takeLoginReason() {
  try {
    const msg = sessionStorage.getItem(REASON_KEY)
    if (msg) sessionStorage.removeItem(REASON_KEY)
    return msg || ''
  } catch (e) {
    return ''
  }
}

export function clearLoginReason() {
  try {
    sessionStorage.removeItem(REASON_KEY)
  } catch (e) {
    /* noop */
  }
}

/** 「记住租户编码」（P-01） */
export function getRememberedTenantCode() {
  try {
    return localStorage.getItem(TENANT_CODE_KEY) || ''
  } catch (e) {
    return ''
  }
}

export function setRememberedTenantCode(code) {
  try {
    if (code) localStorage.setItem(TENANT_CODE_KEY, code)
    else localStorage.removeItem(TENANT_CODE_KEY)
  } catch (e) {
    /* noop */
  }
}
