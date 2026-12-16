import { createRouter, createWebHistory } from 'vue-router'
import NProgress from 'nprogress'
import Layout from '@/layout/index.vue'
import { useUserStore } from '@/stores/user'
import { usePermissionStore } from '@/stores/permission'
import { useAppStore } from '@/stores/app'
import { useLockScreenStore } from '@/stores/lockScreen'
import { useTenantSettingsStore } from '@/stores/tenantSettings'
import { ALL_PAGE_PATHS, WHITE_LIST, getSystemTitle } from '@/utils/constants'
import { translateMenuTitle } from '@/router/dynamic'
import { t } from '@/locales'

NProgress.configure({ showSpinner: false, minimum: 0.2, trickleSpeed: 120 })

/** 无任何授权菜单时仍可访问的静态页（顶栏保留，便于登出/切换租户） */
const NO_MENU_PASSTHROUGH = ['/no-menu', '/dashboard', '/403']

/**
 * 静态路由（P-01~P-05）：无需权限码，登录页 / 工作台 / 无授权菜单 / 403 / 404
 * 动态路由（P-06~P-16）由 permission store 在守卫中注册到 Root 之下
 */
export const staticRoutes = [
  {
    path: '/login',
    name: 'Login',
    component: () => import('@/views/login/index.vue'),
    meta: { titleKey: 'route.login', hidden: true }
  },
  {
    path: '/',
    name: 'Root',
    component: Layout,
    redirect: '/dashboard',
    children: [
      {
        path: 'dashboard',
        name: 'Dashboard',
        component: () => import('@/views/dashboard/index.vue'),
        meta: { titleKey: 'route.dashboard', icon: 'Odometer', keepAlive: true }
      },
      {
        path: '/no-menu',
        name: 'NoMenu',
        component: () => import('@/views/error/no-menu.vue'),
        meta: { titleKey: 'route.noMenu', hidden: true }
      },
      {
        path: '/403',
        name: 'Forbidden',
        component: () => import('@/views/error/403.vue'),
        meta: { titleKey: 'route.forbidden', hidden: true }
      }
    ]
  },
  {
    path: '/:pathMatch(.*)*',
    name: 'NotFound',
    component: () => import('@/views/error/404.vue'),
    meta: { titleKey: 'route.notFound', hidden: true }
  }
]

const router = createRouter({
  history: createWebHistory(import.meta.env.BASE_URL || '/'),
  routes: staticRoutes,
  scrollBehavior: () => ({ top: 0 })
})

router.beforeEach(async (to, from, next) => {
  NProgress.start()
  const userStore = useUserStore()
  const permissionStore = usePermissionStore()
  const appStore = useAppStore()

  // 1. 白名单：/login
  if (WHITE_LIST.includes(to.path)) {
    useLockScreenStore().reset(userStore.userId)
    if (userStore.isLogged) {
      const target = permissionStore.isRoutesLoaded ? permissionStore.landingPath : '/dashboard'
      next(target || '/dashboard')
      return
    }
    next()
    return
  }

  // 2. 会话恢复（F-54）：刷新页面后先调 /auth/me + /auth/perms 校验会话
  if (!userStore.isLogged) {
    try {
      await userStore.fetchMe()
      await userStore.fetchPerms()
      try {
        await useTenantSettingsStore().loadForCurrentTenant()
      } catch (settingsErr) {
        console.warn('[router] load tenant settings failed', settingsErr)
      }
    } catch (e) {
      const redirect = to.fullPath && to.fullPath !== '/' ? `?redirect=${encodeURIComponent(to.fullPath)}` : ''
      next(`/login${redirect}`)
      return
    }
  }

  // 3. 动态路由注册（首次进入 / F5 刷新 / 租户切换后）
  if (!permissionStore.isRoutesLoaded) {
    try {
      await permissionStore.generateRoutes(router)
    } catch (e) {
      console.error('[router] dynamic route loading failed', e)
      next('/login')
      return
    }
    // 关键：重放当前导航，保证目标路由已注册（否则 F5 必然 404）
    // 注意：不能直接展开 `...to`——首轮导航命中的是静态兜底路由 `NotFound`，
    // 展开后会把 `name:'NotFound'` 一起带过去，vue-router 优先按 name 解析 → 又落回 404。
    // 故只按 path/query/hash 重放。
    next({ path: to.path, query: to.query, hash: to.hash, replace: true })
    return
  }

  // 3.5 无任何授权菜单（F-40 规则 3 / AC-23-3）：
  //     `/auth/routers` 返回空数组时，除静态页（工作台/403/无菜单页）外一律落到 /no-menu，
  //     保证 F5 刷新或直接输入 URL 时也展示「当前账号未分配任何菜单权限，请联系管理员」，
  //     而不是误判成 403/404。
  if (permissionStore.menus.length === 0 && !NO_MENU_PASSTHROUGH.includes(to.path)) {
    next('/no-menu')
    return
  }

  // 4. 路由存在性：已知页面但未注册 → 403（存在但未授权）；未知 → 404
  const notMatched = to.matched.length === 0 || to.name === 'NotFound'
  if (notMatched) {
    if (ALL_PAGE_PATHS.includes(to.path)) {
      next('/403')
      return
    }
    next()
    return
  }

  // 5. 页面级权限（meta.perms 存在且不在权限码集合内 → 403）
  //    后端 /auth/perms 返回 C+F 全部权限码，因此菜单码同样可判定；
  //    perms 为空（无角色/未取到）时跳过，避免误判导致整站不可用。
  const pagePerm = to.meta?.perms
  if (pagePerm && userStore.perms.length > 0 && !userStore.hasPerm(pagePerm)) {
    next('/403')
    return
  }

  // 6. keep-alive 缓存（上限 10，LRU）
  if (to.meta?.keepAlive && to.name) appStore.addCachedView(to.name)

  next()
})

/**
 * 页面标题：静态路由用 titleKey 走 i18n，动态菜单用菜单字典（回退 DB 名）
 * 语言切换后由 App.vue 的 watch 重新调用本函数（无需刷新）
 */
export function applyDocumentTitle(route) {
  if (!route) {
    document.title = getSystemTitle()
    return
  }
  if (route.path === '/login') {
    document.title = getSystemTitle()
    return
  }
  const fallback = route.meta?.titleKey ? t(route.meta.titleKey) : route.meta?.title || ''
  const pageTitle = translateMenuTitle(route.path, fallback)
  document.title = pageTitle ? `${pageTitle} - ${getSystemTitle()}` : getSystemTitle()
}

router.afterEach((to) => {
  NProgress.done()
  applyDocumentTitle(to)
})

router.onError(() => {
  NProgress.done()
})

export default router
