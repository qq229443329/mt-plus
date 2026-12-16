import { ElMessage } from 'element-plus'
import { clearLoginReason, clearSessionEnding, markSessionEnding, setLoginReason } from '@/utils/auth'
import { t } from '@/locales'

/**
 * 结束本地会话：登出 / 被踢 / 返回登录等统一出口（清用户、路由、锁屏、布局缓存）
 * @param {object} options
 * @param {import('vue-router').Router} [options.router] 路由实例（未传则动态 import）
 * @param {boolean} [options.callLogout=true] 是否调用 POST /auth/logout（401 时可为 false）
 * @param {string} [options.reason] 跳转登录页后展示一次的提示（setLoginReason）
 * @param {boolean} [options.notify=true] 是否 ElMessage 提示 reason
 * @param {boolean} [options.redirectLogin=true] 是否 replace 到 /login
 * @param {string} [options.redirectQuery] 登录页 query，如 ?redirect=...
 */
export async function endSession(options = {}) {
  const {
    router: routerOpt,
    callLogout = true,
    reason = '',
    notify = true,
    redirectLogin = true,
    redirectQuery = ''
  } = options

  const [
    { useUserStore },
    { usePermissionStore },
    { useLockScreenStore },
    { useAppStore },
    { useTenantSettingsStore },
    routerModule
  ] = await Promise.all([
    import('@/stores/user'),
    import('@/stores/permission'),
    import('@/stores/lockScreen'),
    import('@/stores/app'),
    import('@/stores/tenantSettings'),
    options.router ? Promise.resolve({ default: options.router }) : import('@/router')
  ])

  const router = routerOpt || routerModule.default
  const userStore = useUserStore()
  const permissionStore = usePermissionStore()
  const lockScreenStore = useLockScreenStore()
  const appStore = useAppStore()
  const tenantSettingsStore = useTenantSettingsStore()

  const userId = userStore.userId

  markSessionEnding()
  try {
    if (callLogout) {
      try {
        await userStore.logout()
      } catch (e) {
        console.warn('[endSession] logout failed, cleaning up locally', e)
        userStore.resetState()
      }
    } else {
      userStore.resetState()
    }

    lockScreenStore.reset(userId)
    tenantSettingsStore.reset()
    clearLoginReason()

    if (reason) {
      setLoginReason(reason)
      if (notify) {
        ElMessage({
          message: reason || t('error.sessionExpired'),
          type: 'error',
          duration: 4500,
          showClose: true
        })
      }
    }

    const needLoginRedirect = redirectLogin && router.currentRoute.value.path !== '/login'
    if (needLoginRedirect) {
      await router.replace(`/login${redirectQuery || ''}`)
    }

    // viewVersion 自增会让当前业务页 remount 并触发 onMounted 拉数，须在离开业务页之后执行
    appStore.clearCachedViews()

    // 须在离开业务页之后再拆动态路由，否则 URL 仍停在 /system/xxx 时会短暂匹配全局 404
    permissionStore.resetRoutes(router)
    permissionStore.resetState()
  } finally {
    clearSessionEnding()
  }
}