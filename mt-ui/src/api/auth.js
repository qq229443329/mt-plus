import { get, post } from '@/utils/request'

/** A1 GET /auth/captcha — 获取图形验证码（F-09） */
export function getCaptcha() {
  return get('/auth/captcha', null, { skipErrorHandler: true })
}

/** A2 POST /auth/login — 账号密码登录（F-10） */
export function login(data) {
  return post('/auth/login', data, { skipErrorHandler: true })
}

/** A3 POST /auth/logout — 登出（F-12，幂等） */
export function logout() {
  return post('/auth/logout')
}

/** A4 GET /auth/me — 当前用户与租户信息（F-11、F-54） */
export function getMe() {
  return get('/auth/me')
}

/** A5 GET /auth/routers — 动态路由树（F-40，仅 M/C） */
export function getRouters() {
  return get('/auth/routers')
}

/** A6 GET /auth/perms — 权限码集合（F-41） */
export function getPerms() {
  return get('/auth/perms')
}

/** A7 POST /auth/tenant/switch — 跨租户切换（F-07） */
export function switchTenant(tenantId) {
  return post('/auth/tenant/switch', { tenantId })
}

/** A8 POST /auth/tenant/switch/exit — 退出切换回平台上下文（F-07） */
export function exitTenantSwitch() {
  return post('/auth/tenant/switch/exit')
}
