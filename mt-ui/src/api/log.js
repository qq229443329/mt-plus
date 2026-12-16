import { get } from '@/utils/request'

/** O3 GET /monitor/login-log/page — 登录日志查询（F-52） */
export function pageLoginLog(params, config) {
  return get('/monitor/login-log/page', params, config)
}

/** O4 GET /monitor/oper-log/page — 操作日志查询（F-52） */
export function pageOperLog(params, config) {
  return get('/monitor/oper-log/page', params, config)
}
