import { defineStore } from 'pinia'
import { t } from '@/locales'
import { getSystemSettings, getTenantBranding, saveSystemSettings } from '@/api/systemSettings'

/**
 * 当前租户系统展示与锁屏策略（每租户一份，来自 ext_json.config）
 */
export const useTenantSettingsStore = defineStore('tenantSettings', {
  state: () => ({
    /** @type {number|null} */
    tenantId: null,
    systemName: '',
    systemLogo: '',
    lockScreenEnabled: true,
    lockScreenFailMax: 5,
    defaultLockScreenFailMax: 5,
    loading: false
  }),

  getters: {
    /** 侧边栏/标签短标题 */
    displayNameShort: (state) => state.systemName || t('common.appNameShort'),
    /** 完整系统名称（document.title 等） */
    displayNameFull: (state) => state.systemName || t('common.appName'),
    hasCustomLogo: (state) => !!state.systemLogo,
    maxLockFailAttempts: (state) => {
      const n = Number(state.lockScreenFailMax)
      return Number.isFinite(n) && n > 0 ? n : state.defaultLockScreenFailMax || 5
    }
  },

  actions: {
    /**
     * 登录后加载当前操作租户设置
     */
    async loadForCurrentTenant() {
      this.loading = true
      try {
        const data = await getSystemSettings()
        this.applyPayload(data)
        return data
      } finally {
        this.loading = false
      }
    },

    /**
     * 登录页按租户编码预拉品牌（免会话）
     * @param {string} tenantCode
     */
    async loadBrandingByCode(tenantCode) {
      if (!tenantCode || !String(tenantCode).trim()) {
        this.clearBrandingOnly()
        return
      }
      try {
        const data = await getTenantBranding(String(tenantCode).trim())
        this.systemName = data?.systemName || ''
        this.systemLogo = data?.systemLogo || ''
      } catch (e) {
        this.clearBrandingOnly()
      }
    },

    /**
     * 保存并刷新本地状态
     */
    async save(payload) {
      const data = await saveSystemSettings(payload)
      this.applyPayload(data)
      return data
    },

    applyPayload(data) {
      if (!data) return
      this.tenantId = data.tenantId ?? this.tenantId
      if (data.systemName !== undefined) this.systemName = data.systemName || ''
      if (data.systemLogo !== undefined) this.systemLogo = data.systemLogo || ''
      if (data.lockScreenEnabled !== undefined) this.lockScreenEnabled = !!data.lockScreenEnabled
      if (data.lockScreenFailMax !== undefined) this.lockScreenFailMax = data.lockScreenFailMax
      if (data.defaultLockScreenFailMax !== undefined) {
        this.defaultLockScreenFailMax = data.defaultLockScreenFailMax
      }
    },

    clearBrandingOnly() {
      this.systemName = ''
      this.systemLogo = ''
    },

    reset() {
      this.tenantId = null
      this.systemName = ''
      this.systemLogo = ''
      this.lockScreenEnabled = true
      this.lockScreenFailMax = 5
      this.defaultLockScreenFailMax = 5
      this.loading = false
    }
  }
})