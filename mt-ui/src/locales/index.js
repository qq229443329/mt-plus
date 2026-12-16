import { createI18n } from 'vue-i18n'
import dayjs from 'dayjs'
import zhCN from './zh-CN'
import en from './en'
import zhTW from './zh-TW'
import epZhCn from 'element-plus/es/locale/lang/zh-cn.mjs'
import epEn from 'element-plus/es/locale/lang/en.mjs'
import epZhTw from 'element-plus/es/locale/lang/zh-tw.mjs'
import 'dayjs/locale/zh-cn'
import 'dayjs/locale/zh-tw'
import 'dayjs/locale/en'

/**
 * i18n 基础设施（ui-spec §14）
 * - 三语：zh-CN（基准）/ en / zh-TW
 * - 切换语言时同步：vue-i18n、Element Plus（ElConfigProvider 的 locale）、<html lang>、dayjs locale
 * - 初始 locale 从 localStorage 的 mtrb:locale 读取（与 Pinia 持久化 key 一致），避免刷新闪回中文
 */
export const SUPPORTED_LOCALES = ['zh-CN', 'en', 'zh-TW']
export const DEFAULT_LOCALE = 'zh-CN'
export const LOCALE_STORAGE_KEY = 'mtrb:locale'

export const LOCALE_META = {
  'zh-CN': { htmlLang: 'zh-CN', dayjs: 'zh-cn', element: epZhCn },
  en: { htmlLang: 'en', dayjs: 'en', element: epEn },
  'zh-TW': { htmlLang: 'zh-TW', dayjs: 'zh-tw', element: epZhTw }
}

export function readStoredLocale() {
  try {
    const raw = localStorage.getItem(LOCALE_STORAGE_KEY)
    const parsed = raw ? JSON.parse(raw) : null
    const value = parsed?.locale
    return SUPPORTED_LOCALES.includes(value) ? value : DEFAULT_LOCALE
  } catch (e) {
    return DEFAULT_LOCALE
  }
}

export const i18n = createI18n({
  legacy: false,
  globalInjection: true,
  locale: readStoredLocale(),
  fallbackLocale: DEFAULT_LOCALE,
  // 未翻译 key 不刷控制台（漏翻由 .tmp/i18n-scan.mjs 静态扫描兜底）
  missingWarn: false,
  fallbackWarn: false,
  messages: { 'zh-CN': zhCN, en, 'zh-TW': zhTW }
})

/** 非组件环境（utils/store）使用的翻译函数 */
export function t(key, params) {
  return i18n.global.t(key, params)
}

/** key 是否存在（用于"优先按 code 取文案，取不到回退后端 msg"） */
export function te(key) {
  return i18n.global.te(key)
}

export function getElementLocale(locale) {
  return (LOCALE_META[locale] || LOCALE_META[DEFAULT_LOCALE]).element
}

/** 切换语言：vue-i18n + <html lang> + dayjs（Element Plus 由 ElConfigProvider 的 computed 响应） */
export function setI18nLocale(locale) {
  const next = SUPPORTED_LOCALES.includes(locale) ? locale : DEFAULT_LOCALE
  i18n.global.locale.value = next
  const meta = LOCALE_META[next]
  if (typeof document !== 'undefined') document.documentElement.setAttribute('lang', meta.htmlLang)
  try {
    dayjs.locale(meta.dayjs)
  } catch (e) {
    console.warn('[i18n] dayjs locale switch failed', e)
  }
  return next
}
