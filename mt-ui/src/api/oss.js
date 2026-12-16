import { get, post, put, del, service } from '@/utils/request'

/** 文件分页 */
export function pageOss(params, config) {
  return get('/system/oss/page', params, config)
}

/** 上传（kind: file | image） */
export function uploadOss(file, kind = 'file') {
  const form = new FormData()
  form.append('file', file)
  return post('/system/oss/upload', form, {
    params: { kind },
    headers: { 'Content-Type': 'multipart/form-data' }
  })
}

/** 批量删除 */
export function batchRemoveOss(ossIds) {
  return post('/system/oss/batch-remove', { ossIds })
}

/** 删除单条 */
export function removeOss(ossId) {
  return del(`/system/oss/${ossId}`)
}

/** 下载（带会话，返回 Blob） */
export function downloadOss(ossId) {
  return service.get(`/system/oss/${ossId}/download`, { responseType: 'blob' })
}

/** 存储配置分页 */
export function pageOssConfig(params, config) {
  return get('/system/oss/config/page', params, config)
}

/** 存储配置详情 */
export function getOssConfig(configId) {
  return get(`/system/oss/config/${configId}`)
}

/** 新增存储配置 */
export function createOssConfig(data) {
  return post('/system/oss/config', data)
}

/** 修改存储配置 */
export function updateOssConfig(data) {
  return put('/system/oss/config', data)
}

/** 删除存储配置 */
export function removeOssConfig(configId) {
  return del(`/system/oss/config/${configId}`)
}

/** 测试存储连接 */
export function testOssConfig(configId) {
  return post(`/system/oss/config/${configId}/test`)
}

/** 在对象存储上创建桶 */
export function createOssConfigBucket(configId) {
  return post(`/system/oss/config/${configId}/create-bucket`)
}