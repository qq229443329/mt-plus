import { defineStore } from 'pinia'
import { getRouters } from '@/api/auth'
import { buildRoutes, flattenMenus, firstLeafPath, ROOT_ROUTE_NAME } from '@/router/dynamic'

/**
 * 动态菜单与路由（F-40、F-54）
 * 菜单树来自 GET /auth/routers（仅 M/C 节点，绝不含 F）
 */
export const usePermissionStore = defineStore('permission', {
  state: () => ({
    /** 后端下发的 M/C 菜单树 */
    menus: [],
    /** 由菜单树转换出的路由记录 */
    routes: [],
    /** 是否已完成动态路由注册（守卫据此决定是否重放导航） */
    isRoutesLoaded: false,
    /** 已注册的动态路由 name（用于重置） */
    addedNames: []
  }),

  getters: {
    /** 扁平菜单（带 fullPath） */
    flatMenus: (state) => flattenMenus(state.menus),
    /** 侧边栏可见菜单（hidden=false） */
    visibleMenus: (state) => state.menus.filter((node) => !(node.meta?.hidden === true || node.visible === '1')),
    /** 已授权菜单数（C 节点，工作台权限概览） */
    leafCount() {
      return this.flatMenus.filter((item) => item.isLeaf).length
    },
    /** 快捷入口：按 orderNum 取前 6 个可见 C 节点（P-02） */
    quickEntries() {
      return this.flatMenus
        .filter((item) => item.isLeaf && !item.hidden)
        .sort((a, b) => a.orderNum - b.orderNum || a.menuId - b.menuId)
        .slice(0, 6)
    },
    landingPath: (state) => firstLeafPath(state.menus)
  },

  actions: {
    /** 拉取菜单树（租户切换后必须重新拉取） */
    async loadMenus() {
      const data = await getRouters()
      this.menus = Array.isArray(data) ? data : []
      this.routes = buildRoutes(this.menus)
      return this.routes
    },

    /** 注册动态路由（挂在 Root 下） */
    async generateRoutes(router) {
      await this.loadMenus()
      this.registerRoutes(router)
      this.isRoutesLoaded = true
      return this.routes
    },

    registerRoutes(router) {
      this.addedNames = []
      this.routes.forEach((route) => {
        router.addRoute(ROOT_ROUTE_NAME, route)
        if (route.name) this.addedNames.push(route.name)
      })
    },

    /** 移除已注册的动态路由（租户切换 / 登出） */
    resetRoutes(router) {
      if (router) {
        this.addedNames.forEach((name) => {
          if (router.hasRoute(name)) router.removeRoute(name)
        })
      }
      this.addedNames = []
    },

    resetState() {
      this.menus = []
      this.routes = []
      this.isRoutesLoaded = false
      this.addedNames = []
    }
  }
})
