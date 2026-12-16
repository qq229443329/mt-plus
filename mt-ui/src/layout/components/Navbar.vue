<template>
  <el-header class="navbar" height="56px">
    <div class="navbar__left">
      <el-tooltip :content="collapsed ? t('component.navbar.expandMenu') : t('component.navbar.collapseMenu')" placement="bottom">
        <el-button
          text
          class="navbar__icon-btn"
          :aria-label="collapsed ? t('component.navbar.expandMenu') : t('component.navbar.collapseMenu')"
          @click="appStore.toggleSidebar()"
        >
          <el-icon :size="18"><component :is="collapsed ? 'Expand' : 'Fold'" /></el-icon>
        </el-button>
      </el-tooltip>
      <el-tooltip :content="t('component.navbar.dashboard')" placement="bottom">
        <el-button text class="navbar__icon-btn" :aria-label="t('component.navbar.dashboard')" @click="goDashboard">
          <el-icon :size="18"><Odometer /></el-icon>
        </el-button>
      </el-tooltip>
      <Breadcrumb />
    </div>
    <div class="navbar__right">
      <TenantSwitcher v-if="userStore.isPlatformAdmin" />
      <el-tag v-else type="info" size="small" class="navbar__tenant-tag">
        {{ userStore.currentTenantName || '—' }}（{{ userStore.currentTenantCode || '—' }}）
      </el-tag>
      <el-tooltip v-if="userStore.isPlatformAdmin && appStore.tenantDisabled" :content="t('component.navbar.tenantDisabled')" placement="bottom">
        <el-tag type="danger" size="small">{{ t('component.navbar.tenantDisabled') }}</el-tag>
      </el-tooltip>
      <div class="navbar__tools">
      <el-tooltip :content="t('component.navbar.language')" placement="bottom">
        <span class="navbar__dropdown-host">
          <el-dropdown trigger="click" placement="bottom-end" class="navbar__tools-item" @command="onLocaleCommand">
            <el-button text class="navbar__icon-btn navbar__lang" :aria-label="t('component.navbar.language')">
              <el-icon :size="18"><IconTranslation /></el-icon>
            </el-button>
            <template #dropdown>
              <el-dropdown-menu>
                <el-dropdown-item v-for="item in localeOptions" :key="item.key" :command="item.key">
                  <span class="navbar__lang-item" :class="{ 'is-active': localeStore.locale === item.key }">
                    <span class="navbar__lang-dot" />
                    <span>{{ item.name }}</span>
                    <el-icon v-if="localeStore.locale === item.key" class="navbar__lang-check" :size="14"><Select /></el-icon>
                  </span>
                </el-dropdown-item>
              </el-dropdown-menu>
            </template>
          </el-dropdown>
        </span>
      </el-tooltip>
      <el-tooltip :content="t('component.navbar.theme')" placement="bottom">
        <el-button text class="navbar__icon-btn" :aria-label="t('component.navbar.theme')" @click="themeDrawerVisible = true">
          <el-icon :size="18"><IconPalette /></el-icon>
        </el-button>
      </el-tooltip>
      <el-tooltip v-if="tenantSettings.lockScreenEnabled" :content="t('component.navbar.lockScreen')" placement="bottom">
        <el-button text class="navbar__icon-btn" :aria-label="t('component.navbar.lockScreen')" @click="lockDialogVisible = true">
          <el-icon :size="18"><Lock /></el-icon>
        </el-button>
      </el-tooltip>
      <el-tooltip :content="t('component.navbar.fullscreen')" placement="bottom">
        <el-button text class="navbar__icon-btn" :aria-label="t('component.navbar.fullscreen')" @click="toggle">
          <el-icon :size="18"><FullScreen /></el-icon>
        </el-button>
      </el-tooltip>
      </div>
      <UserDropdown />
    </div>
  </el-header>
  <ThemeDrawer v-model="themeDrawerVisible" />
  <LockScreenDialog v-model="lockDialogVisible" />
</template>

<script setup>
import { useI18n } from 'vue-i18n'

import { IconPalette, IconTranslation } from '@/components/icons'
const { t } = useI18n()

import { computed } from 'vue'
import { ref } from 'vue'
import { useRouter } from 'vue-router'
import { useFullscreen } from '@vueuse/core'
import { Odometer, FullScreen, Lock } from '@element-plus/icons-vue'
import LockScreenDialog from './LockScreenDialog.vue'
import Breadcrumb from './Breadcrumb.vue'
import TenantSwitcher from './TenantSwitcher.vue'
import UserDropdown from './UserDropdown.vue'
import { useAppStore } from '@/stores/app'
import ThemeDrawer from './ThemeDrawer.vue'
import { useLocaleStore, LOCALE_OPTIONS } from '@/stores/locale'
import { Select } from '@element-plus/icons-vue'
import { useUserStore } from '@/stores/user'
import { useTenantSettingsStore } from '@/stores/tenantSettings'

const appStore = useAppStore()
const tenantSettings = useTenantSettingsStore()
const themeDrawerVisible = ref(false)
const lockDialogVisible = ref(false)
const localeStore = useLocaleStore()
const localeOptions = computed(() => LOCALE_OPTIONS.map((item) => ({ key: item.key, name: t(`language.${item.key}`) })))
function onLocaleCommand(key) {
  localeStore.setLocale(key)
}
const userStore = useUserStore()
const router = useRouter()
const collapsed = computed(() => appStore.sidebarCollapsed)

const { toggle } = useFullscreen()

function goDashboard() {
  router.push('/dashboard')
}
</script>

<style scoped lang="scss">
.navbar {
  position: sticky;
  top: 0;
  z-index: 1000;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--mtr-space-4);
  padding: 0 var(--mtr-space-4);
  background-color: var(--mtr-bg-container);
  border-bottom: var(--mtr-border-width) solid var(--mtr-border-light);
  flex-shrink: 0;
}

.navbar__left,
.navbar__right {
  display: flex;
  align-items: center;
  gap: var(--mtr-space-2);
  min-width: 0;

  /* flex gap 已控制间距，取消 Element Plus .el-button + .el-button 默认 margin-left */
  .el-button + .el-button {
    margin-left: 0;
  }
}

.navbar__tools {
  display: inline-flex;
  align-items: center;
  gap: var(--mtr-space-1);
  flex-shrink: 0;
}

.navbar__tools-item {
  display: inline-flex;
  flex-shrink: 0;
  line-height: 0;
}

.navbar__dropdown-host {
  display: inline-flex;
  align-items: center;
  line-height: 0;
}

.navbar__icon-btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 32px;
  padding: 0;
  height: 32px;
  color: var(--mtr-text-secondary);
}

.navbar__icon-btn:hover {
  color: var(--mtr-brand-500);
}

.navbar__tenant-tag {
  font-family: var(--mtr-font-family);
}

.navbar__lang-item {
  display: inline-flex;
  align-items: center;
  gap: var(--mtr-space-2);
  min-width: 132px;
  color: var(--mtr-text-regular);
}

.navbar__lang-item.is-active {
  color: var(--mtr-brand-600);
  font-weight: 600;
}

.navbar__lang-dot {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background-color: transparent;
  flex-shrink: 0;
}

.navbar__lang-item.is-active .navbar__lang-dot {
  background-color: var(--mtr-brand-500);
}

.navbar__lang-check {
  margin-left: auto;
  color: var(--mtr-brand-500);
}

</style>
