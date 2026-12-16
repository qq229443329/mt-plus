<template>
  <el-container class="app-layout">
    <Sidebar />
    <el-container class="app-layout__body">
      <Navbar />
      <AppMain />
    </el-container>
    <div v-loading.fullscreen.lock="appStore.switchingTenant" :element-loading-text="t('common.layout.switchingTenant')"></div>
    <LockScreenOverlay />
  </el-container>
</template>

<script setup>
import { useI18n } from 'vue-i18n'

const { t } = useI18n()

import { watch } from 'vue'
import { useMediaQuery } from '@vueuse/core'
import Sidebar from './components/Sidebar.vue'
import Navbar from './components/Navbar.vue'
import AppMain from './components/AppMain.vue'
import LockScreenOverlay from './components/LockScreenOverlay.vue'
import { useAppStore } from '@/stores/app'
import { useLockScreenStore } from '@/stores/lockScreen'
import { useUserStore } from '@/stores/user'

const appStore = useAppStore()
const lockScreenStore = useLockScreenStore()
const userStore = useUserStore()

watch(
  () => userStore.userId,
  (userId, previousUserId) => {
    lockScreenStore.restoreForUser(userId, previousUserId)
  },
  { immediate: true }
)

// <1440px 自动折叠为 64px（§8.1）；用户手动展开后本次会话内不再自动折叠
const isNarrow = useMediaQuery('(max-width: 1439px)')
watch(
  isNarrow,
  (narrow) => {
    if (narrow && !appStore.sidebarTouched) appStore.setSidebarCollapsed(true)
  },
  { immediate: true }
)
</script>

<style scoped lang="scss">
.app-layout {
  height: 100vh;
  width: 100%;
  overflow: hidden;
  background-color: var(--mtr-bg-page);
}

.app-layout__body {
  flex-direction: column;
  min-width: 0;
  height: 100vh;
  overflow: hidden;
}
</style>
