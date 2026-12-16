import { get, put } from '@/utils/request'

/**
 * GET /system/settings — 当前租户系统设置
 * @returns {Promise<{ tenantId, systemName, systemLogo, lockScreenEnabled, lockScreenFailMax, defaultLockScreenFailMax }>}
 */
export function getSystemSettings() {
  return get('/system/settings')
}

/**
 * PUT /system/settings — 保存当前租户系统设置
 * @param {object} data 示例：{ systemName: 'Acme', systemLogo: 'https://...', lockScreenEnabled: true, lockScreenFailMax: 5 }
 */
export function saveSystemSettings(data) {
  return put('/system/settings', data)
}

/**
 * GET /auth/branding — 登录页按租户编码拉品牌（免登录）
 * @param {string} tenantCode 示例：platform
 */
export function getTenantBranding(tenantCode) {
  return get('/auth/branding', { tenantCode }, { skipErrorHandler: true })
}