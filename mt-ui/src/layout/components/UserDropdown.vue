<template>
  <el-dropdown trigger="click" class="user-dropdown" @command="handleCommand">
    <div class="user-dropdown__trigger" tabindex="0">
      <el-avatar :size="28" :src="avatar || undefined" class="user-dropdown__avatar">
        {{ avatarText }}
      </el-avatar>
      <span class="user-dropdown__name">{{ displayName }}</span>
      <el-icon :size="12"><ArrowDown /></el-icon>
    </div>
    <template #dropdown>
      <el-dropdown-menu>
        <el-dropdown-item command="profile">{{ t('component.userDropdown.profile') }}</el-dropdown-item>
        <el-dropdown-item command="password">{{ t('component.userDropdown.password') }}</el-dropdown-item>
        <el-dropdown-item command="density">
          <div class="user-dropdown__density">
            <span>{{ t('component.userDropdown.density') }}</span>
            <el-switch :model-value="appStore.isCompact" size="small" @click.stop @change="toggleDensity" />
          </div>
        </el-dropdown-item>
        <el-dropdown-item command="logout" divided>
          <el-icon><SwitchButton /></el-icon>
          {{ t('component.userDropdown.logout') }}
        </el-dropdown-item>
      </el-dropdown-menu>
    </template>
  </el-dropdown>
</template>

<script setup>
import { useI18n } from 'vue-i18n'

const { t } = useI18n()

import { computed } from 'vue'
import { useRouter } from 'vue-router'
import { ArrowDown, SwitchButton } from '@element-plus/icons-vue'
import { useAppStore } from '@/stores/app'
import { useUserStore } from '@/stores/user'
import { endSession } from '@/utils/endSession'

const appStore = useAppStore()
const userStore = useUserStore()
const router = useRouter()

const displayName = computed(() => userStore.nickname || userStore.username || t('component.userDropdown.notLoggedIn'))
const avatar = computed(() => userStore.info?.avatar || '')
const avatarText = computed(() => (displayName.value ? displayName.value.slice(0, 1) : 'U'))

function toggleDensity() {
  appStore.toggleDensity()
}

async function handleCommand(command) {
  if (command === 'profile') {
    router.push('/profile')
    return
  }
  if (command === 'password') {
    router.push({ path: '/profile', query: { tab: 'password' } })
    return
  }
  if (command === 'logout') {
    await doLogout()
  }
}

/** 登出（§4.8）：无论成功失败都清空状态并回登录页 */
async function doLogout() {
  await endSession({ router, callLogout: true, notify: false })
}
</script>

<style scoped lang="scss">
.user-dropdown__trigger {
  display: flex;
  align-items: center;
  gap: var(--mtr-space-2);
  cursor: pointer;
  padding: 0 var(--mtr-space-1);
  height: 40px;
  border-radius: var(--mtr-radius-md);
  transition: background-color var(--mtr-duration-fast) var(--mtr-ease);
}

.user-dropdown__trigger:hover {
  background-color: var(--mtr-fill-lighter);
}

.user-dropdown__avatar {
  background-color: var(--mtr-brand-500);
  color: var(--mtr-bg-container);
  font-size: var(--mtr-font-size-sm);
}

.user-dropdown__name {
  font: var(--mtr-font-body);
  color: var(--mtr-text-regular);
  max-width: 140px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.user-dropdown__density {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--mtr-space-4);
  width: 100%;
  min-width: 140px;
}
</style>
