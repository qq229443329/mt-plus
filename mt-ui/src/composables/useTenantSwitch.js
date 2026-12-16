import { useRouter } from 'vue-router'
import { t } from '@/locales'
import { switchTenant, exitTenantSwitch } from '@/api/auth'
import { useUserStore } from '@/stores/user'
import { usePermissionStore } from '@/stores/permission'
import { useAppStore } from '@/stores/app'
import { useTenantSettingsStore } from '@/stores/tenantSettings'
import { notifySuccess } from '@/utils/request'

/**
 * 平台管理员切换租户（F-07、ui-spec §4.2）
 * 链路：切换接口 → 更新当前上下文 → 清空 permission store → 移除旧动态路由
 *      → 重拉 /auth/perms + /auth/routers → 重新注册 → 跳新菜单树第一个 C 菜单
 * @param {number} tenantId 0 = 平台上下文（退出切换）
 */
export function useTenantSwitch() {
  const router = useRouter()
  const userStore = useUserStore()
  const permissionStore = usePermissionStore()
  const appStore = useAppStore()

  async function switchTo(tenantId) {
    appStore.switchingTenant = true
    try {
      const data = tenantId === 0 ? await exitTenantSwitch() : await switchTenant(tenantId)
      userStore.applyTenantSwitch(data)
      // 清空菜单与权限缓存，并移除旧动态路由（保留静态路由）
      permissionStore.resetState()
      permissionStore.resetRoutes(router)
      appStore.clearCachedViews()
      await userStore.fetchMe()
      await userStore.fetchPerms()
      await useTenantSettingsStore().loadForCurrentTenant()
      await permissionStore.generateRoutes(router)
      const target = permissionStore.landingPath || '/no-menu'
      notifySuccess(t('layout.tenantSwitched', { name: data?.tenantName || t('common.context.platform') }))
      await router.replace(target)
      return true
    } catch (e) {
      // 错误提示由 request.js 统一处理（A0202/A0203/A0301）
      return false
    } finally {
      appStore.switchingTenant = false
    }
  }

  return { switchTo }
}
