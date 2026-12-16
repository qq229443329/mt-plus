import { get, post, put, del } from '@/utils/request'

/** M1 GET /system/menu/tree — 菜单树查询（F-36，含 F 节点） */
export function menuTree(params, config) {
  return get('/system/menu/tree', params, config)
}

/** M2 GET /system/menu/{menuId} — 菜单详情 */
export function getMenu(menuId) {
  return get(`/system/menu/${menuId}`)
}

/** M3 POST /system/menu — 新增菜单（F-37） */
export function createMenu(data) {
  return post('/system/menu', data)
}

/** M4 PUT /system/menu — 编辑菜单（F-38） */
export function updateMenu(data) {
  return put('/system/menu', data)
}

/** M5 DELETE /system/menu/{menuId} — 删除菜单（F-39） */
export function removeMenu(menuId) {
  return del(`/system/menu/${menuId}`)
}
