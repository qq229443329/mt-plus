import { get, post, put, del } from '@/utils/request'

/** U1 GET /system/user/page — 用户分页查询（F-21） */
export function pageUser(params, config) {
  return get('/system/user/page', params, config)
}

/** U2 GET /system/user/{userId} — 用户详情（F-28） */
export function getUser(userId) {
  return get(`/system/user/${userId}`)
}

/** U3 POST /system/user — 新增用户（F-22） */
export function createUser(data) {
  return post('/system/user', data)
}

/** U4 PUT /system/user — 编辑用户（F-23） */
export function updateUser(data) {
  return put('/system/user', data)
}

/** U5 PUT /system/user/status — 启用/停用用户（F-24） */
export function updateUserStatus(userId, status) {
  return put('/system/user/status', { userId, status })
}

/** U6 PUT /system/user/{userId}/password — 重置密码（F-25） */
export function resetUserPassword(userId, password) {
  return put(`/system/user/${userId}/password`, { password })
}

/** U7 PUT /system/user/{userId}/roles — 分配角色（F-26，全量覆盖） */
export function assignUserRoles(userId, roleIds) {
  return put(`/system/user/${userId}/roles`, { roleIds })
}

/** U8 DELETE /system/user/{userId} — 逻辑删除用户（F-27） */
export function removeUser(userId) {
  return del(`/system/user/${userId}`)
}
