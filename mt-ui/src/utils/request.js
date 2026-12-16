import axios from 'axios'
import { ElMessage, ElMessageBox } from 'element-plus'
import { getSessionId, isSessionEnding } from './auth'
import { requestTenantSwitcher } from './bus'
import { useAppStore } from '@/stores/app'
import { useLockScreenStore } from '@/stores/lockScreen'
import { useUserStore } from '@/stores/user'
import { t, te } from '@/locales'

/**
 * 统一请求封装（F-56、ui-spec §5.3/§5.4）
 * - 统一响应体解包：{ code, msg, data, traceId }
 * - 401（A0230 未登录/过期、A0232 被下线、A0236 账号停用）：清空登录态 → 跳 /login
 * - 403 A0301/A0304/A0305：停留当前页提示，不清状态、不跳转
 * - 403 A0302（跨租户）：停留当前页提示，平台管理员引导「去切换租户」，**不跳登录页**
 * - 403 A0303（租户停用）：不跳登录页、不清状态，顶栏/页面常驻提示（AC-28-2）
 * - 超时 15s，超时按网络异常处理
 * - TraceId 透传：请求带 X-Request-Id，响应 X-Trace-Id 入错误对象并 console.error
 */

const BASE_URL = import.meta.env.VITE_API_BASE_URL || '/api'
const TIMEOUT = 15000
const SUCCESS_CODE = '00000'

/** 客户端兜底文案（getter：切换语言后取到的是当前语言） */
export const CLIENT_MSG = {
  get network() { return t('error.network') },
  get loadFailed() { return t('error.loadFailed') },
  get retry() { return t('common.actions.retry') }
}

/** 从后端中文 msg 里抽取具体原因（用于 A0200/A0202 等模板占位符） */
function extractDetail(msg) {
  const m = /[：:]\s*(.+)$/.exec(msg || '')
  return m ? m[1] : (msg || '')
}

/**
 * 错误文案解析（ui-spec §14）：**优先按 code 取 i18n 文案**，取不到再回退后端 msg
 * - 模板类码（A0200/A0202/A0204/A0210）把后端 msg 的具体原因塞进 {detail}/{reason}
 * - A0235 从后端 msg 抽取锁定分钟数
 */
export function resolveErrorMessage(code, backendMsg) {
  const key = code ? `error.codes.${code}` : ''
  if (key && te(key)) {
    const params = {
      detail: extractDetail(backendMsg),
      reason: extractDetail(backendMsg),
      object: '',
      field: '',
      minutes: (/(\d+)\s*(?:\u5206\u949f|minutes|min)/i.exec(backendMsg || '') || [])[1] || '10'
    }
    return t(key, params)
  }
  return backendMsg || t('error.busy')
}

const service = axios.create({
  baseURL: BASE_URL,
  timeout: TIMEOUT,
  withCredentials: true,
  headers: { 'Content-Type': 'application/json;charset=utf-8' }
})

/* ---------------- 列表刷新钩子（A0203/A0304 后自动刷新当前列表） ---------------- */
const refreshHandlers = new Set()

export function onNeedRefresh(handler) {
  refreshHandlers.add(handler)
  return () => refreshHandlers.delete(handler)
}

function triggerRefresh() {
  refreshHandlers.forEach((fn) => {
    try {
      fn()
    } catch (e) {
      console.error('[request] refresh handler error', e)
    }
  })
}

/* ---------------- 统一错误提示（错误提示不短于 4.5s，§7.2） ---------------- */
let lastMessage = { text: '', time: 0 }

export function notifyError(text) {
  const msg = text || CLIENT_MSG.network
  const now = Date.now()
  if (lastMessage.text === msg && now - lastMessage.time < 800) return
  lastMessage = { text: msg, time: now }
  ElMessage({ message: msg, type: 'error', duration: 4500, showClose: true })
}

export function notifySuccess(text) {
  ElMessage({ message: text, type: 'success', duration: 3000, showClose: true })
}

export function notifyWarning(text) {
  ElMessage({ message: text, type: 'warning', duration: 4500, showClose: true })
}

/* ---------------- 鉴权异常处理 ---------------- */
let redirecting = false

async function handleUnauthorized(code, msg) {
  if (isSessionEnding()) {
    const err = new Error(msg || t('error.sessionExpired'))
    err.code = code || 'A0230'
    err.msg = err.message
    return Promise.reject(err)
  }
  if (redirecting) return
  redirecting = true
  try {
    // 先于 endSession：避免并发请求在锁屏态下误拦登录页验证码等
    try {
      const userStore = useUserStore()
      useLockScreenStore().reset(userStore.userId)
    } catch (e) {
      /* pinia 未就绪时忽略 */
    }

    const routerModule = await import('@/router')
    const router = routerModule.default
    const current = router.currentRoute.value
    const needRedirect = current.path !== '/login'
    const query = code === 'A0230' && needRedirect ? `?redirect=${encodeURIComponent(current.fullPath)}` : ''
    const { endSession } = await import('@/utils/endSession')
    await endSession({
      callLogout: false,
      reason: msg,
      notify: true,
      redirectLogin: true,
      redirectQuery: query,
      router
    })
  } catch (e) {
    console.error('[request] unauthorized handler error', e)
  } finally {
    redirecting = false
  }
}

function handleTenantDisabled(msg) {
  try {
    const appStore = useAppStore()
    appStore.tenantDisabled = true
  } catch (e) {
    /* pinia 未就绪时忽略 */
  }
  // 关键：不清状态、不跳登录页（A0303 与其它 403 的差异）
  notifyError(msg)
}

/**
 * 403 A0302（跨租户访问）——D-B2-01 定稿为**预期行为**，不是缺陷：
 * 平台管理员在平台上下文（currentTenantId=0）查看其它租户的单条详情必然返回 A0302。
 * 处理原则：保留会话、不跳登录页、不当作普通错误一笔带过；
 * 平台管理员给出可操作入口「去切换租户」（触发顶栏 TenantSwitcher 展开）。
 */
let lastCrossTenantTipAt = 0

async function handleCrossTenant(msg) {
  const now = Date.now()
  // 并发请求可能同时返回 A0302，1.5s 内只提示一次
  if (now - lastCrossTenantTipAt < 1500) return
  lastCrossTenantTipAt = now

  let isPlatformAdmin = false
  try {
    const { useUserStore } = await import('@/stores/user')
    isPlatformAdmin = useUserStore().isPlatformAdmin
  } catch (e) {
    /* noop */
  }

  if (!isPlatformAdmin) {
    // 非平台管理员：越权兜底，仅提示（保留会话、不跳转）
    notifyError(msg)
    return
  }

  try {
    await ElMessageBox.confirm(t('error.codes.A0302'), msg, {
      type: 'warning',
      confirmButtonText: t('common.actions.gotoSwithTenant'),
      cancelButtonText: t('common.actions.know'),
      distinguishCancelAndClose: true
    })
    requestTenantSwitcher()
  } catch (e) {
    /* 用户选择「知道了」或关闭弹窗：不做事 */
  }
}

async function goto403() {
  try {
    const routerModule = await import('@/router')
    const router = routerModule.default
    if (router.currentRoute.value.path !== '/403') router.replace('/403')
  } catch (e) {
    console.error('[request] goto403 error', e)
  }
}

async function handleBizError(payload, config) {
  const code = payload?.code || ''
  const msg = resolveErrorMessage(payload?.code, payload?.msg)
  const traceId = payload?.traceId || ''
  const url = config?.url || ''

  // 供 QA 取证：错误提示不展示 traceId，但控制台输出（§8.5 第 4 条）
  console.error('[request]', { code, msg, traceId, url })

  const error = new Error(msg)
  error.code = code
  error.msg = msg
  error.traceId = traceId
  error.url = url

  if (config && config.skipErrorHandler) return Promise.reject(error)

  switch (code) {
    case 'A0230':
    case 'A0232':
    case 'A0236':
      await handleUnauthorized(code, msg)
      break
    case 'A0303':
      handleTenantDisabled(msg)
      break
    case 'A0301':
      notifyError(msg)
      if (config && config.pageLevel) await goto403()
      break
    case 'A0302':
      // 跨租户：保留会话、不跳登录页；平台管理员引导切换租户（FE-1、D-B2-01）
      console.warn('[SECURITY] cross-tenant access blocked', { url, traceId })
      await handleCrossTenant(msg)
      break
    case 'A0304':
      notifyError(msg)
      triggerRefresh()
      break
    case 'A0203':
      notifyError(msg)
      triggerRefresh()
      break
    case 'A0220':
      console.warn('[SECURITY] invalid tenant identifier', { url, traceId })
      notifyError(msg)
      break
    default:
      notifyError(msg)
  }
  return Promise.reject(error)
}

/** 锁屏期间仍允许调用的接口（登出 / 登录页匿名接口） */
function isUrlAllowedWhenLocked(url) {
  if (!url) return false
  const path = String(url).split('?')[0].replace(/^\//, '')
  return path === 'auth/logout' || path === 'auth/captcha' || path === 'auth/login'
}

/**
 * 构造锁屏拦截错误（须挂上 axios config，避免响应拦截器误判为网络异常）
 */
function rejectLockScreen(config) {
  const err = new Error(t('component.lockScreen.requestBlocked'))
  err.code = 'LOCK_SCREEN'
  err.lockScreen = true
  err.msg = err.message
  err.config = config
  return Promise.reject(err)
}

function newRequestId() {
  try {
    if (typeof crypto !== 'undefined' && crypto.randomUUID) return crypto.randomUUID()
  } catch (e) {
    /* noop */
  }
  return `req-${Date.now()}-${Math.random().toString(16).slice(2, 10)}`
}

/* ---------------- 拦截器 ---------------- */
service.interceptors.request.use(
  (config) => {
    if (!(config.skipLockScreenGuard === true)) {
      try {
        const userStore = useUserStore()
        const lockStore = useLockScreenStore()
        if (userStore.isLogged && lockStore.locked && !isUrlAllowedWhenLocked(config.url)) {
          return rejectLockScreen(config)
        }
      } catch (e) {
        if (e?.code === 'LOCK_SCREEN') return Promise.reject(e)
      }
    }
    const sid = getSessionId()
    if (sid) config.headers.Authorization = `Session ${sid}`
    config.headers['X-Request-Id'] = newRequestId()
    return config
  },
  (error) => Promise.reject(error)
)

service.interceptors.response.use(
  (response) => {
    const body = response.data
    // 任意一次请求成功返回 → 清除「租户已停用」常驻提示（§5.4）
    try {
      const appStore = useAppStore()
      if (appStore.tenantDisabled) appStore.tenantDisabled = false
    } catch (e) {
      /* noop */
    }
    if (!body || typeof body.code === 'undefined') return body
    if (body.code === SUCCESS_CODE) return body.data
    return handleBizError(body, response.config)
  },
  (error) => {
    // 请求被取消（切页/关弹窗）：静默
    if (axios.isCancel(error) || error.code === 'ERR_CANCELED') return Promise.reject(error)

    // 锁屏本地拦截：不是网络故障，禁止走 notifyError(network)
    if (error?.code === 'LOCK_SCREEN' || error?.lockScreen) {
      if (!error.msg) error.msg = error.message
      return Promise.reject(error)
    }

    const response = error.response
    if (response && response.data && response.data.code) {
      return handleBizError(response.data, error.config || {})
    }

    const config = error.config || {}
    const isTimeout = error.code === 'ECONNABORTED' || /timeout/i.test(error.message || '')
    let msg = CLIENT_MSG.network
    if (!isTimeout && response) {
      if (response.status === 503) msg = t('error.serviceUnavailable')
      else if (response.status >= 500) msg = t('error.busy')
      else if (response.status === 401) msg = t('error.sessionExpired')
    }

    if (config.skipErrorHandler) {
      const err = new Error(msg)
      err.code = ''
      err.msg = msg
      return Promise.reject(err)
    }

    if (response && response.status === 401) {
      if (isSessionEnding()) {
        const err = new Error(msg)
        err.code = 'A0230'
        err.msg = msg
        return Promise.reject(err)
      }
      return handleUnauthorized('A0230', msg)
    }

    console.error('[request] network error', { url: config.url, status: response?.status, message: error.message })
    notifyError(msg)
    const err = new Error(msg)
    err.code = ''
    err.msg = msg
    err.network = true
    return Promise.reject(err)
  }
)

/* ---------------- 对外方法 ---------------- */
export function get(url, params, config = {}) {
  return service.get(url, { params, ...config })
}

export function post(url, data, config = {}) {
  return service.post(url, data, config)
}

export function put(url, data, config = {}) {
  return service.put(url, data, config)
}

export function del(url, params, config = {}) {
  return service.delete(url, { params, ...config })
}

export { service }
export default service
