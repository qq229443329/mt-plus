import { get, post, put, del } from '@/utils/request'

/* ===== 字典类型（C1~C4） ===== */

/** C1 GET /system/dict/type/page — 字典类型分页 */
export function pageDictType(params, config) {
  return get('/system/dict/type/page', params, config)
}

/** C2 POST /system/dict/type — 新增字典类型 */
export function createDictType(data) {
  return post('/system/dict/type', data)
}

/** C3 PUT /system/dict/type — 编辑字典类型 */
export function updateDictType(data) {
  return put('/system/dict/type', data)
}

/** C4 DELETE /system/dict/type/{dictTypeId} — 删除字典类型 */
export function removeDictType(dictTypeId) {
  return del(`/system/dict/type/${dictTypeId}`)
}

/* ===== 字典项（C5~C8） ===== */

/** C5 GET /system/dict/data/list — 字典项列表（按 dictType，仅 status=0，供下拉） */
export function listDictData(dictType, params) {
  return get('/system/dict/data/list', { dictType, ...(params || {}) })
}

/**
 * C9 GET /system/dict/data/page — 字典项分页（管理页：含停用项，支持 dictLabel/status 筛选）
 * @param {object} params dictType(必填)、dictLabel、status、pageNum、pageSize、orderBy、orderDirection
 */
export function pageDictData(params, config) {
  return get('/system/dict/data/page', params, config)
}

/** C6 POST /system/dict/data — 新增字典项 */
export function createDictData(data) {
  return post('/system/dict/data', data)
}

/** C7 PUT /system/dict/data — 编辑字典项 */
export function updateDictData(data) {
  return put('/system/dict/data', data)
}

/** C8 DELETE /system/dict/data/{dictDataId} — 删除字典项 */
export function removeDictData(dictDataId) {
  return del(`/system/dict/data/${dictDataId}`)
}
