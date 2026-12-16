import { defineStore } from 'pinia'
import { setI18nLocale, getElementLocale, readStoredLocale, SUPPORTED_LOCALES } from '@/locales'

/** 语言选项（供工具栏/顶栏下拉使用） */
export const LOCALE_OPTIONS = SUPPORTED_LOCALES.map((key) => ({ key }))

/**
 * 语言 store（ui-spec §14）
 * persist key `mtrb:locale`；setLocale 同时切换 vue-i18n / Element Plus / <html lang> / dayjs
 */
export const useLocaleStore = defineStore('locale', {
  state: () => ({
    locale: readStoredLocale()
  }),

  getters: {
    /** 供 App.vue 的 <el-config-provider :locale> 使用（computed 绑定，不 reload） */
    elementLocale: (state) => getElementLocale(state.locale)
  },

  actions: {
    setLocale(locale) {
      this.locale = setI18nLocale(locale)
    },
    /** 应用启动时调用一次（把持久化的 locale 同步到 i18n / html / dayjs） */
    init() {
      this.setLocale(this.locale)
    }
  },

  persist: {
    key: 'mtrb:locale',
    paths: ['locale']
  }
})
