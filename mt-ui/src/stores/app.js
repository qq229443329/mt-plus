import { defineStore } from 'pinia'

/**
 * 应用级 UI 状态：侧边栏折叠、表格密度（D-23 紧凑模式）、租户停用提示、keep-alive 缓存
 */
export const useAppStore = defineStore('app', {
  state: () => ({
    /** 侧边栏折叠（220px / 64px） */
    sidebarCollapsed: false,
    /** 表格密度：default(48px) / compact(36px) */
    density: 'default',
    /** 用户页左侧部门树是否折叠（折叠后宽度 220 → 0，把空间让给表格） */
    deptTreeCollapsed: false,
    /** 用户是否手动折叠过（<1440px 自动折叠后不再强制） */
    sidebarTouched: false,
    /** A0303 租户停用常驻提示（不清状态、不跳登录） */
    tenantDisabled: false,
    /** 租户切换中的全屏 loading */
    switchingTenant: false,
    /** keep-alive 缓存的路由 name（上限 10，LRU） */
    cachedViews: [],
    /** 视图版本号：租户切换 / 权限变化时自增，强制页面重建并失效缓存 */
    viewVersion: 0
  }),

  getters: {
    isCompact: (state) => state.density === 'compact',
    sidebarWidth: (state) => (state.sidebarCollapsed ? '64px' : '220px')
  },

  actions: {
    toggleSidebar() {
      this.sidebarCollapsed = !this.sidebarCollapsed
      this.sidebarTouched = true
    },
    setSidebarCollapsed(value) {
      this.sidebarCollapsed = !!value
    },
    /** 紧凑模式开关（行高 48 → 36，localStorage 持久化） */
    toggleDensity() {
      this.density = this.density === 'compact' ? 'default' : 'compact'
      this.applyDensity()
    },
    /** 部门树折叠开关（G5 第三轮：结构性解决用户页列宽不足） */
    toggleDeptTree() {
      this.deptTreeCollapsed = !this.deptTreeCollapsed
    },
    setDeptTreeCollapsed(value) {
      this.deptTreeCollapsed = !!value
    },
    applyDensity() {
      if (typeof document === 'undefined') return
      document.documentElement.classList.toggle('mtr-compact', this.density === 'compact')
    },
    setTenantDisabled(value) {
      this.tenantDisabled = !!value
    },
    /** keep-alive：最近访问 LRU，上限 10（§4.7 第 5 条） */
    addCachedView(name) {
      if (!name) return
      const list = this.cachedViews.filter((item) => item !== name)
      list.push(name)
      while (list.length > 10) list.shift()
      this.cachedViews = list
    },
    removeCachedView(name) {
      this.cachedViews = this.cachedViews.filter((item) => item !== name)
    },
    clearCachedViews() {
      this.cachedViews = []
      this.bumpViewVersion()
    },
    /** 视图版本自增：强制内容区重建（租户切换后数据全部重新查询，§4.2） */
    bumpViewVersion() {
      this.viewVersion += 1
    }
  },

  persist: {
    key: 'mtrb:app',
    paths: ['sidebarCollapsed', 'density', 'deptTreeCollapsed']
  }
})
