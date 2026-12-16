import { get, post, put, del } from '@/utils/request'

/** D1 GET /system/dept/tree — 部门树查询（F-18） */
export function deptTree(params, config) {
  return get('/system/dept/tree', params, config)
}

/** D2 GET /system/dept/{deptId} — 部门详情（F-19 回显） */
export function getDept(deptId) {
  return get(`/system/dept/${deptId}`)
}

/** D3 POST /system/dept — 新增部门（F-19） */
export function createDept(data) {
  return post('/system/dept', data)
}

/** D4 PUT /system/dept — 编辑部门（F-19） */
export function updateDept(data) {
  return put('/system/dept', data)
}

/** D5 DELETE /system/dept/{deptId} — 删除部门（F-20） */
export function removeDept(deptId) {
  return del(`/system/dept/${deptId}`)
}
