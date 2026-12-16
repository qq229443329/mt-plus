import { get, post, put, del } from '@/utils/request'

/** T1 GET /system/tenant/page — 租户分页查询（F-01） */
export function pageTenant(params, config) {
  return get('/system/tenant/page', params, config)
}

/** T2 GET /system/tenant/options — 可切换租户下拉（F-07 辅助） */
export function tenantOptions() {
  return get('/system/tenant/options')
}

/** T3 GET /system/tenant/{tenantId} — 租户详情（F-08） */
export function getTenant(tenantId) {
  return get(`/system/tenant/${tenantId}`)
}

/** T4 POST /system/tenant — 新增租户（F-02） */
export function createTenant(data) {
  return post('/system/tenant', data)
}

/** T5 PUT /system/tenant — 编辑租户（F-03） */
export function updateTenant(data) {
  return put('/system/tenant', data)
}

/** T6 PUT /system/tenant/status — 启用/停用租户（F-04） */
export function updateTenantStatus(tenantId, status) {
  return put('/system/tenant/status', { tenantId, status })
}

/** T7 DELETE /system/tenant/{tenantId} — 逻辑删除租户（F-05） */
export function removeTenant(tenantId) {
  return del(`/system/tenant/${tenantId}`)
}

/** T8 GET /system/tenant/{tenantId}/config — 读取租户参数（F-06） */
export function getTenantConfig(tenantId) {
  return get(`/system/tenant/${tenantId}/config`)
}

/** T9 PUT /system/tenant/{tenantId}/config — 保存租户参数（F-06） */
export function saveTenantConfig(tenantId, values) {
  return put(`/system/tenant/${tenantId}/config`, { values })
}

/** T10 GET /system/tenant/{tenantId}/menu-sync/preview — 预览平台模板与租户菜单差异 */
export function getTenantMenuSyncPreview(tenantId) {
  return get(`/system/tenant/${tenantId}/menu-sync/preview`)
}

/** T11 POST /system/tenant/{tenantId}/menu-sync — 按勾选的模板节点同步到租户 */
export function applyTenantMenuSync(tenantId, data) {
  return post(`/system/tenant/${tenantId}/menu-sync`, data)
}
