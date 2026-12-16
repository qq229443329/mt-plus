import dayjs from 'dayjs'
import { t } from '@/locales'

/** 空值统一占位符（§3.0(3)：U+2014，不用空白、不用 null） */
export const EMPTY_TEXT = '—'

export function formatDateTime(value) {
  if (!value) return EMPTY_TEXT
  const d = dayjs(value)
  return d.isValid() ? d.format('YYYY-MM-DD HH:mm:ss') : EMPTY_TEXT
}

export function formatDate(value) {
  if (!value) return EMPTY_TEXT
  const d = dayjs(value)
  return d.isValid() ? d.format('YYYY-MM-DD') : EMPTY_TEXT
}

/** 计数字段千分位（§3.0(3)） */
export function toThousands(value) {
  if (value === null || value === undefined || value === '') return EMPTY_TEXT
  const n = Number(value)
  if (Number.isNaN(n)) return String(value)
  return n.toLocaleString('zh-CN')
}

/** 金额：千分位 + 2 位小数（P-16） */
export function formatPrice(value) {
  if (value === null || value === undefined || value === '') return EMPTY_TEXT
  const n = Number(value)
  if (Number.isNaN(n)) return String(value)
  return `¥ ${n.toLocaleString('zh-CN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })}`
}

/** 剩余有效期人类可读（P-12） */
export function formatExpireSeconds(seconds) {
  const s = Number(seconds)
  if (Number.isNaN(s)) return EMPTY_TEXT
  if (s <= 0) return t('common.unit.expired')
  if (s >= 60) {
    const m = Math.floor(s / 60)
    const rest = s % 60
    return `${m}${t('common.unit.minute')} ${rest}${t('common.unit.second')}`
  }
  return `${s}${t('common.unit.second')}`
}

/** JSON 美化（操作日志详情，解析失败原样返回） */
export function prettyJson(text) {
  if (!text) return EMPTY_TEXT
  try {
    return JSON.stringify(JSON.parse(text), null, 2)
  } catch (e) {
    return String(text)
  }
}

export function nowText() {
  return dayjs().format('YYYY-MM-DD HH:mm:ss')
}

/** 最近 7 天（日志页默认时间范围） */
export function defaultLogRange() {
  // daterange 控件 value-format 为 YYYY-MM-DD（G5 第七轮：日期范围控件改 date-only）
  return [
    dayjs().subtract(7, 'day').format('YYYY-MM-DD'),
    dayjs().format('YYYY-MM-DD')
  ]
}

/** 日志查询最早可选日期（今天 - 90 天） */
export function logDisabledDate(date) {
  return dayjs(date).isBefore(dayjs().subtract(90, 'day').startOf('day'))
}
