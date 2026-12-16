import { get, post, put, del } from '@/utils/request'

/** R1 GET /system/role/page — 角色分页查询（F-29） */
export function pageRole(params, config) {
  return get('/system/role/page', params, config)
}

/** R2 GET /system/role/options — 角色下拉 */
export function roleOptions() {
  return get('/system/role/options')
}

/** R3 GET /system/role/{roleId} — 角色详情（F-31 回显） */
export function getRole(roleId) {
  return get(`/system/role/${roleId}`)
}

/** R4 POST /system/role — 新增角色（F-30） */
export function createRole(data) {
  return post('/system/role', data)
}

/** R5 PUT /system/role — 编辑角色（F-31） */
export function updateRole(data) {
  return put('/system/role', data)
}

/** R6 PUT /system/role/status — 启用/停用角色（F-35） */
export function updateRoleStatus(roleId, status) {
  return put('/system/role/status', { roleId, status })
}

/** R7 DELETE /system/role/{roleId} — 删除角色（F-32） */
export function removeRole(roleId) {
  return del(`/system/role/${roleId}`)
}

/** R8 GET /system/role/{roleId}/menus — 角色已授权菜单（F-33 回显） */
export function getRoleMenus(roleId) {
  return get(`/system/role/${roleId}/menus`)
}

/** R9 PUT /system/role/{roleId}/menus — 角色菜单与按钮授权（F-33，全量覆盖） */
export function saveRoleMenus(roleId, menuIds) {
  return put(`/system/role/${roleId}/menus`, { menuIds })
}

/** R10 GET /system/role/{roleId}/data-scope — 读取数据范围（F-34 回显） */
export function getRoleDataScope(roleId) {
  return get(`/system/role/${roleId}/data-scope`)
}

/** R11 PUT /system/role/{roleId}/data-scope — 设置数据范围（F-34） */
export function saveRoleDataScope(roleId, dataScope, deptIds) {
  return put(`/system/role/${roleId}/data-scope`, { dataScope, deptIds })
}
