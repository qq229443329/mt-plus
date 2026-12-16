import { get, put } from '@/utils/request'

/** P1 GET /profile — 查看本人资料（F-17） */
export function getProfile() {
  return get('/profile')
}

/** P2 PUT /profile — 修改本人资料（F-17） */
export function updateProfile(data) {
  return put('/profile', data)
}

/** P3 PUT /profile/password — 修改本人密码（F-16，无权限码） */
export function updatePassword(data) {
  return put('/profile/password', data)
}
