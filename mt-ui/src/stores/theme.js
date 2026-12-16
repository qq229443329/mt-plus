import { defineStore } from 'pinia'
import { deriveBrand, normalizeHex, contrastRatio } from '@/utils/color'
import { t } from '@/locales'

/** 预设配色（与 themes.scss 的 data-palette 一一对应） */
export const PRESET_PALETTES = [
  { key: 'blue', brand: '#2563eb', get name() { return t('component.palette.blue') } },
  { key: 'graphite', brand: '#475569', get name() { return t('component.palette.graphite') } },
  { key: 'jade', brand: '#0d9488', get name() { return t('component.palette.jade') } },
  { key: 'violet', brand: '#7c3aed', get name() { return t('component.palette.violet') } },
  { key: 'amber', brand: '#d97706', get name() { return t('component.palette.amber') } }
]

export const THEME_MODES = [
  { key: 'light', get name() { return t('component.themeMode.light') } },
  { key: 'dark', get name() { return t('component.themeMode.dark') } },
  { key: 'system', get name() { return t('component.themeMode.system') } }
]

/** 自定义主色在 <html> 上内联设置的变量名 */
const BRAND_VARS = [
  'mtr-brand-50',
  'mtr-brand-200',
  'mtr-brand-500',
  'mtr-brand-600',
  'mtr-brand-700',
  'mtr-on-brand',
  'el-color-primary',
  'el-color-primary-light-3',
  'el-color-primary-light-5',
  'el-color-primary-light-7',
  'el-color-primary-light-8',
  'el-color-primary-light-9',
  'el-color-primary-dark-2'
]

const media = () => (typeof window !== 'undefined' && window.matchMedia ? window.matchMedia('(prefers-color-scheme: dark)') : null)

export const useThemeStore = defineStore('theme', {
  state: () => ({
    /** light | dark | system */
    mode: 'system',
    /** blue | graphite | jade | violet | amber */
    palette: 'blue',
    /** 自定义主色（空字符串 = 未启用） */
    customBrand: '',
    /** 登录页布局：left 表单居左 | right 表单居右 | center 居中（默认 left） */
    loginLayout: 'left'
  }),

  getters: {
    /** 解析后的实际模式：system → 跟随系统 */
    resolvedMode(state) {
      if (state.mode === 'dark' || state.mode === 'light') return state.mode
      return media()?.matches ? 'dark' : 'light'
    },
    isDark() {
      return this.resolvedMode === 'dark'
    },
    /** 当前生效的主色（自定义优先） */
    activeBrand(state) {
      if (state.customBrand) return normalizeHex(state.customBrand) || '#2563eb'
      return PRESET_PALETTES.find((p) => p.key === state.palette)?.brand || '#2563eb'
    },
    /** 自定义主色是否因对比度不足被压暗 */
    customAdjusted(state) {
      if (!state.customBrand) return false
      return deriveBrand(state.customBrand, { dark: this.resolvedMode === 'dark' }).adjusted
    },
    /** 自定义主色（最终生效值） */
    customResolved(state) {
      if (!state.customBrand) return ''
      return deriveBrand(state.customBrand, { dark: this.resolvedMode === 'dark' }).base
    },
    /** 自定义主色与白底对比度（给 UI 提示用） */
    customContrast(state) {
      if (!state.customBrand) return 0
      return Number(contrastRatio(normalizeHex(state.customBrand) || '#2563eb', '#ffffff').toFixed(2))
    }
  },

  actions: {
    /** 把当前状态写到 <html>：data-theme（我们的令牌）+ dark class（Element Plus）+ data-palette + 自定义内联变量 */
    apply() {
      if (typeof document === 'undefined') return
      const html = document.documentElement
      const mode = this.resolvedMode

      html.setAttribute('data-theme', mode)
      html.classList.toggle('dark', mode === 'dark')
      html.setAttribute('data-palette', this.customBrand ? 'custom' : this.palette)

      // 自定义主色：内联变量（优先级最高，切回预设时清除）
      if (this.customBrand) {
        const ladder = deriveBrand(this.customBrand, { dark: mode === 'dark' })
        BRAND_VARS.forEach((name) => {
          if (ladder[name]) html.style.setProperty(`--${name}`, ladder[name])
        })
      } else {
        BRAND_VARS.forEach((name) => html.style.removeProperty(`--${name}`))
      }
    },

    setMode(mode) {
      this.mode = mode
      this.apply()
    },

    setPalette(palette) {
      this.palette = palette
      this.customBrand = ''
      this.apply()
    },

    setLoginLayout(layout) {
      this.loginLayout = ['left', 'right', 'center'].includes(layout) ? layout : 'left'
    },

    setCustomBrand(hex) {
      this.customBrand = normalizeHex(hex) || ''
      this.apply()
    },

    /** 恢复默认配色（清掉自定义） */
    resetBrand() {
      this.customBrand = ''
      this.palette = 'blue'
      this.apply()
    },

    /** 重置全部（模式回跟随系统 + 默认配色） */
    resetAll() {
      this.mode = 'system'
      this.palette = 'blue'
      this.customBrand = ''
      this.apply()
    },

    /** 监听系统明暗变化（仅 system 模式生效），返回取消函数 */
    watchSystem() {
      const mq = media()
      if (!mq) return () => {}
      const handler = () => {
        if (this.mode === 'system') this.apply()
      }
      if (mq.addEventListener) mq.addEventListener('change', handler)
      else if (mq.addListener) mq.addListener(handler)
      return () => {
        if (mq.removeEventListener) mq.removeEventListener('change', handler)
        else if (mq.removeListener) mq.removeListener(handler)
      }
    }
  },

  persist: {
    key: 'mtrb:theme',
    paths: ['mode', 'palette', 'customBrand', 'loginLayout']
  }
})
