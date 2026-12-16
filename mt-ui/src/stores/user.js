import { defineStore } from 'pinia'
import { t } from '@/locales'
import { DATA_SCOPE_MAP } from '@/utils/constants'
import { login as loginApi, logout as logoutApi, getMe, getPerms } from '@/api/auth'
import { clearSessionId, getSessionId, setSessionId } from '@/utils/auth'
import { clearLockAuthMarker, getLockAuthMarker, setLockAuthMarker } from '@/utils/lockScreen'

/**
 * 用户会话与权限码集合（F-10/F-11/F-41/F-54）
 * 说明：会话 ID 仅存内存 + HttpOnly Cookie（tech-spec §7.3），不落 localStorage
 * 字段区分：tenantId/tenantName = 用户归属租户（owner）；currentTenantId/currentTenantName = 当前操作租户
 */
export const useUserStore = defineStore('user', {
  state: () => ({
    /** 登录响应 + /auth/me 合并后的用户信息 */
    info: null,
    /** 权限码集合（GET /auth/perms） */
    perms: [],
    /** 当前会话剩余 TTL（秒） */
    expireSeconds: 0
  }),

  getters: {
    isLogged: (state) => !!state.info,
    isPlatformAdmin: (state) => !!state.info?.isPlatformAdmin,
    userId: (state) => state.info?.userId ?? null,
    username: (state) => state.info?.username || '',
    nickname: (state) => state.info?.nickname || '',
    /** 用户归属租户（ownerTenantId） */
    ownerTenantId: (state) => state.info?.tenantId ?? null,
    ownerTenantName: (state) => state.info?.ownerTenantName || state.info?.currentTenantName || '',
    ownerTenantCode: (state) => state.info?.ownerTenantCode || state.info?.currentTenantCode || '',
    /** 当前操作租户（平台管理员切换后变化） */
    currentTenantId: (state) => state.info?.currentTenantId ?? state.info?.tenantId ?? null,
    currentTenantName: (state) => state.info?.currentTenantName || state.info?.ownerTenantName || '',
    currentTenantCode: (state) => state.info?.currentTenantCode || state.info?.ownerTenantCode || '',
    deptName: (state) => state.info?.deptName || '',
    /** 平台上下文（平台管理员且 currentTenantId === 0） */
    isPlatformContext() {
      return this.isPlatformAdmin && Number(this.currentTenantId) === 0
    },
    /** 身份文案（工作台 P-02） */
    identityText() {
      if (this.isPlatformAdmin) return t('status.userType.platformAdmin')
      if (Number(this.currentTenantId) === 0) return t('status.userType.platformUser')
      return t('status.userType.tenantUser')
    },
    /** 当前启用角色名称（GET /auth/me roleNames，例：['租户管理员','运营']） */
    roleNames(state) {
      const names = state.info?.roleNames
      return Array.isArray(names) ? names : []
    },
    /** 合并后的数据范围码 1–5 或 null（GET /auth/me dataScope） */
    dataScope(state) {
      const raw = state.info?.dataScope
      if (raw == null || raw === '') return null
      return String(raw)
    },
    /** 工作台「数据可见范围」展示文案（契约 v1.3 dataScope 口径） */
    dataScopeLabel() {
      if (this.isPlatformAdmin) return t('dashboard.scopeAll')
      const code = this.dataScope
      if (code && DATA_SCOPE_MAP[code]) return DATA_SCOPE_MAP[code]
      if (code === null) return t('dashboard.scopeNone')
      return t('dashboard.scopeTenant')
    }
  },

  actions: {
    /** 登录：写会话 + 用户信息（F-10） */
    async login(form) {
      const data = await loginApi(form)
      setSessionId(data?.sessionId)
      setLockAuthMarker(data?.sessionId)
      this.expireSeconds = data?.expireSeconds || 0
      this.info = {
        userId: data?.userId,
        username: data?.username,
        nickname: data?.nickname,
        avatar: data?.avatar || '',
        tenantId: data?.tenantId,
        ownerTenantCode: data?.tenantCode,
        ownerTenantName: data?.tenantName,
        currentTenantId: data?.currentTenantId ?? data?.tenantId,
        currentTenantCode: data?.tenantCode,
        currentTenantName: data?.tenantName,
        isPlatformAdmin: !!data?.isPlatformAdmin,
        expireSeconds: data?.expireSeconds || 0,
        roleNames: Array.isArray(data?.roleNames) ? data.roleNames : [],
        dataScope: data?.dataScope != null && data?.dataScope !== '' ? String(data.dataScope) : null
      }
      return data
    },

    /** 刷新页面后按 Cookie 会话恢复用户信息（F-54） */
    async fetchMe() {
      const data = await getMe()
      const prev = this.info || {}
      const sameTenant = String(data?.currentTenantId) === String(data?.ownerTenantId)
      this.info = {
        ...prev,
        userId: data?.userId,
        username: data?.username,
        nickname: data?.nickname,
        avatar: data?.avatar ?? prev.avatar ?? '',
        tenantId: data?.ownerTenantId,
        ownerTenantName: prev.ownerTenantName || (sameTenant ? data?.tenantName : ''),
        ownerTenantCode: prev.ownerTenantCode || (sameTenant ? data?.tenantCode : ''),
        currentTenantId: data?.currentTenantId,
        currentTenantCode: data?.tenantCode,
        currentTenantName: data?.tenantName,
        deptId: data?.deptId,
        deptName: data?.deptName,
        isPlatformAdmin: !!data?.isPlatformAdmin,
        loginIp: data?.loginIp,
        loginTime: data?.loginTime,
        lastAccessTime: data?.lastAccessTime,
        roleNames: Array.isArray(data?.roleNames) ? data.roleNames : [],
        dataScope: data?.dataScope != null && data?.dataScope !== '' ? String(data.dataScope) : null
      }
      this.expireSeconds = data?.expireSeconds || 0
      if (!getLockAuthMarker() && data?.userId != null) {
        const sid = getSessionId()
        setLockAuthMarker(sid || `me:${data.userId}`)
      }
      return this.info
    },

    /** 拉取权限码集合（F-41） */
    async fetchPerms() {
      const data = await getPerms()
      this.perms = Array.isArray(data) ? data : []
      return this.perms
    },

    /** 租户切换后更新当前上下文（F-07） */
    applyTenantSwitch(data) {
      if (!this.info) this.info = {}
      this.info.currentTenantId = data?.currentTenantId ?? 0
      this.info.currentTenantCode = data?.tenantCode || ''
      this.info.currentTenantName = data?.tenantName || ''
      if (data?.ownerTenantId !== undefined) this.info.tenantId = data.ownerTenantId
    },

    /** 更新昵称等资料后同步顶栏显示（P-15） */
    patchInfo(patch) {
      if (!this.info) return
      this.info = { ...this.info, ...(patch || {}) }
    },

    /** 按钮级权限判定（F-41）；后端对 super_admin 短路返回全部 45 个码（AC-23-4） */
    hasPerm(code) {
      if (!code) return true
      return this.perms.includes(code)
    },

    hasAnyPerm(codes) {
      if (!Array.isArray(codes) || codes.length === 0) return true
      return codes.some((code) => this.hasPerm(code))
    },

    resetState() {
      this.info = null
      this.perms = []
      this.expireSeconds = 0
      clearSessionId()
      clearLockAuthMarker()
    },

    /** 登出（F-12，幂等；失败不阻塞前端清理） */
    async logout() {
      try {
        await logoutApi()
      } catch (e) {
        console.warn('[logout] logout API failed, cleaning up locally', e)
      } finally {
        this.resetState()
      }
    }
  }
})
