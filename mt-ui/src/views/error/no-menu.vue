<template>
  <div class="no-menu">
    <el-icon :size="96" class="no-menu__icon"><Lock /></el-icon>
    <h2 class="no-menu__title">{{ t('dashboard.noMenus') }}</h2>
    <p class="no-menu__desc">{{ t('errorPage.noMenuDesc') }}</p>
    <div class="no-menu__actions">
      <el-button :loading="reloading" @click="reload">{{ t('errorPage.reload') }}</el-button>
      <el-button type="primary" :loading="loggingOut" @click="logout">{{ t('component.userDropdown.logout') }}</el-button>
    </div>
  </div>
</template>

<script setup>
import { useI18n } from 'vue-i18n'

const { t } = useI18n()

import { ref } from 'vue'
import { useRouter } from 'vue-router'
import { Lock } from '@element-plus/icons-vue'
import { useUserStore } from '@/stores/user'
import { usePermissionStore } from '@/stores/permission'
import { notifySuccess } from '@/utils/request'
import { endSession } from '@/utils/endSession'

const router = useRouter()
const userStore = useUserStore()
const permissionStore = usePermissionStore()

const reloading = ref(false)
const loggingOut = ref(false)

/** 重新拉取 /auth/routers + /auth/perms，成功后按落地页规则跳转 */
async function reload() {
  reloading.value = true
  try {
    await userStore.fetchPerms()
    permissionStore.resetState()
    permissionStore.resetRoutes(router)
    await permissionStore.generateRoutes(router)
    const landing = permissionStore.landingPath
    if (landing) {
      notifySuccess(t('errorPage.menusUpdated'))
      await router.replace(landing)
    }
  } catch (e) {
    /* 错误提示由 request.js 统一处理 */
  } finally {
    reloading.value = false
  }
}

async function logout() {
  loggingOut.value = true
  try {
    await endSession({ router, callLogout: true, notify: false })
  } finally {
    loggingOut.value = false
  }
}
</script>

<style scoped lang="scss">
.no-menu {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: var(--mtr-space-3);
  min-height: 60vh;
  padding: var(--mtr-space-10) var(--mtr-space-6);
  text-align: center;
}

.no-menu__icon {
  color: var(--mtr-text-placeholder);
  margin-bottom: var(--mtr-space-2);
}

.no-menu__title {
  font: var(--mtr-font-h1);
  color: var(--mtr-text-primary);
}

.no-menu__desc {
  font: var(--mtr-font-body);
  color: var(--mtr-text-secondary);
}

.no-menu__actions {
  display: flex;
  gap: var(--mtr-space-2);
  margin-top: var(--mtr-space-4);
}
</style>
