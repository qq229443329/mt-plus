import { getSessionId } from '@/utils/auth'

const LOCK_HASH_PREFIX = 'mtrb:lockScreen:hash:'
const LOCK_MARKER_PREFIX = 'mtrb:lockScreen:marker:'
const LOCK_AUTH_MARKER_KEY = 'mtrb:lockScreen:authMarker'

/** 解锁失败上限（与后端 default-login-fail-max 对齐，仅前端锁屏口令） */
export const LOCK_MAX_FAIL_ATTEMPTS = 5

/**
 * 将锁屏密码与用户 ID、会话标记组合后做 SHA-256（仅前端会话内校验，不替代登录密码）
 * @param {string|number} userId 用户 ID
 * @param {string} password 锁屏口令
 * @param {string} sessionMarker 会话标记（登录 sessionId 或占位）
 */
export async function hashLockPassword(userId, password, sessionMarker = '') {
  const text = `${userId}:${sessionMarker}:${password}`
  const data = new TextEncoder().encode(text)
  const digest = await crypto.subtle.digest('SHA-256', data)
  return Array.from(new Uint8Array(digest))
    .map((b) => b.toString(16).padStart(2, '0'))
    .join('')
}

/**
 * 登录成功后写入会话标记，锁屏摘要与此绑定；换会话或登出后旧摘要失效
 * @param {string} sessionId 登录返回的 sessionId
 */
export function setLockAuthMarker(sessionId) {
  if (!sessionId) return
  try {
    sessionStorage.setItem(LOCK_AUTH_MARKER_KEY, sessionId)
  } catch (e) {
    console.warn('[lockScreen] failed to persist auth marker', e)
  }
}

/**
 * 读取当前用于锁屏校验的会话标记
 */
export function getLockAuthMarker() {
  const sid = getSessionId()
  if (sid) return sid
  try {
    return sessionStorage.getItem(LOCK_AUTH_MARKER_KEY) || ''
  } catch {
    return ''
  }
}

/**
 * 会话结束时清除全局会话标记
 */
export function clearLockAuthMarker() {
  try {
    sessionStorage.removeItem(LOCK_AUTH_MARKER_KEY)
  } catch {
    /* ignore */
  }
}

function hashStorageKey(userId) {
  return `${LOCK_HASH_PREFIX}${userId}`
}

function markerStorageKey(userId) {
  return `${LOCK_MARKER_PREFIX}${userId}`
}

/**
 * 读取锁屏校验材料（摘要 + 锁定时会话标记）；当前会话标记不一致时返回 null
 */
export function readLockScreenVerifier(userId) {
  if (!userId) return null
  try {
    const marker = sessionStorage.getItem(markerStorageKey(userId))
    const current = getLockAuthMarker()
    if (!marker || !current || marker !== current) return null
    const hash = sessionStorage.getItem(hashStorageKey(userId)) || ''
    if (!hash) return null
    return { hash, marker }
  } catch {
    return null
  }
}

/**
 * 读取当前用户已保存的锁屏密码摘要（会话标记须一致）
 */
export function readLockPasswordHash(userId) {
  return readLockScreenVerifier(userId)?.hash || ''
}

/**
 * 写入锁屏密码摘要及对应会话标记
 */
export function writeLockPasswordHash(userId, hash) {
  if (!userId || !hash) return
  const marker = getLockAuthMarker()
  if (!marker) return
  try {
    sessionStorage.setItem(hashStorageKey(userId), hash)
    sessionStorage.setItem(markerStorageKey(userId), marker)
  } catch (e) {
    console.warn('[lockScreen] failed to persist hash', e)
  }
}

/**
 * 清除指定用户的锁屏相关 session 数据
 */
export function clearLockScreenStorage(userId) {
  try {
    if (userId) {
      sessionStorage.removeItem(hashStorageKey(userId))
      sessionStorage.removeItem(markerStorageKey(userId))
    }
  } catch {
    /* ignore */
  }
}

/**
 * 登出时清理锁屏存储（含会话标记）
 */
export function clearAllLockScreenStorage(userId) {
  clearLockScreenStorage(userId)
  clearLockAuthMarker()
}