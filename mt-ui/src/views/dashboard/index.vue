<template>
  <div class="page-container">
    <!-- 欢迎区 -->
    <section class="mtr-card dashboard__welcome">
      <h2 class="dashboard__welcome-title">{{ t('dashboard.welcome', { name: userStore.nickname || userStore.username }) }}</h2>
      <p class="dashboard__welcome-sub">
        <span>{{ t('dashboard.currentTenant', { name: userStore.currentTenantName || '—', code: userStore.currentTenantCode || '—' }) }}</span>
        <span class="dashboard__dot">·</span>
        <span>{{ userStore.isPlatformContext ? t('common.context.platform') : t('common.context.tenant') }}</span>
        <span class="dashboard__dot">·</span>
        <span>{{ nowText }}</span>
      </p>
    </section>

    <div class="dashboard__row">
      <!-- 会话信息卡 -->
      <section class="mtr-card dashboard__half">
        <h3 class="dashboard__card-title">{{ t('dashboard.sessionCard') }}</h3>
        <el-descriptions :column="1" size="small">
          <el-descriptions-item :label="t('field.username')">{{ userStore.username || '—' }}</el-descriptions-item>
          <el-descriptions-item :label="t('field.nickname')">{{ userStore.nickname || '—' }}</el-descriptions-item>
          <el-descriptions-item :label="t('field.tenant')">
            {{ userStore.ownerTenantName || '—' }}（{{ userStore.ownerTenantCode || '—' }}）
          </el-descriptions-item>
          <el-descriptions-item :label="t('field.currentContext')">
            {{ userStore.isPlatformContext ? t('common.context.platform') : userStore.currentTenantName || '—' }}
          </el-descriptions-item>
          <el-descriptions-item :label="t('field.identity')">{{ userStore.identityText }}</el-descriptions-item>
        </el-descriptions>
      </section>

      <!-- 权限概览卡 -->
      <section class="mtr-card dashboard__half">
        <h3 class="dashboard__card-title">{{ t('dashboard.permCard') }}</h3>
        <div class="dashboard__stats">
          <div class="dashboard__stat">
            <el-statistic :title="t('dashboard.menuCount')" :value="permissionStore.leafCount" />
          </div>
          <div class="dashboard__stat">
            <el-statistic :title="t('dashboard.permCount')" :value="userStore.perms.length" />
          </div>
        </div>
        <el-divider class="dashboard__divider" />
        <p class="dashboard__scope">
          {{ t('dashboard.scopeLabel', { scope: scopeText }) }}
        </p>
      </section>
    </div>

    <!-- 快捷入口 -->
    <section class="mtr-card">
      <h3 class="dashboard__card-title">{{ t('dashboard.shortcuts') }}</h3>
      <div v-if="permissionStore.quickEntries.length > 0" class="dashboard__quick">
        <el-button
          v-for="entry in permissionStore.quickEntries"
          :key="entry.menuId"
          class="dashboard__quick-btn"
          @click="go(entry.fullPath)"
        >
          <el-icon :size="14"><component :is="entry.icon || 'Menu'" /></el-icon>
          <span>{{ entry.title }}</span>
        </el-button>
      </div>
      <el-empty v-else :image-size="96" :description="t('dashboard.noMenus')" />
    </section>

    <!-- 租户切换（仅平台管理员） -->
    <section v-if="userStore.isPlatformAdmin" class="mtr-card">
      <h3 class="dashboard__card-title">{{ t('dashboard.tenantSwitch') }}</h3>
      <div class="dashboard__switch">
        <TenantSwitcher />
        <span class="dashboard__switch-tip">
          <el-icon :size="14"><InfoFilled /></el-icon>
          {{ t('dashboard.tenantSwitchHint') }}
        </span>
      </div>
    </section>
  </div>
</template>

<script setup>
import { useI18n } from 'vue-i18n'

const { t } = useI18n()

import { computed } from 'vue'
import { useRouter } from 'vue-router'
import { useNow, useDateFormat } from '@vueuse/core'
import { InfoFilled } from '@element-plus/icons-vue'
import TenantSwitcher from '@/layout/components/TenantSwitcher.vue'
import { useUserStore } from '@/stores/user'
import { usePermissionStore } from '@/stores/permission'

const router = useRouter()
const userStore = useUserStore()
const permissionStore = usePermissionStore()

// 每秒刷新（@vueuse/core useNow）
const now = useNow()
const nowText = useDateFormat(now, 'YYYY-MM-DD HH:mm:ss')

/** 数据可见范围：优先 /auth/me 的 dataScope（store.dataScopeLabel） */
const scopeText = computed(() => userStore.dataScopeLabel)

function go(path) {
  router.push(path)
}
</script>

<style scoped lang="scss">
.dashboard__welcome {
  padding: var(--mtr-space-6);
}

.dashboard__welcome-title {
  font: var(--mtr-font-h1);
  color: var(--mtr-text-primary);
}

.dashboard__welcome-sub {
  font: var(--mtr-font-sm);
  color: var(--mtr-text-secondary);
  margin-top: var(--mtr-space-2);
  display: flex;
  flex-wrap: wrap;
  gap: var(--mtr-space-1);
}

.dashboard__dot {
  color: var(--mtr-text-placeholder);
}

.dashboard__row {
  display: flex;
  gap: var(--mtr-space-4);
  flex-wrap: wrap;
}

.dashboard__half {
  flex: 1 1 420px;
  min-width: 320px;
}

.dashboard__card-title {
  font: var(--mtr-font-h2);
  color: var(--mtr-text-primary);
  margin-bottom: var(--mtr-space-4);
}

.dashboard__stats {
  display: flex;
  gap: var(--mtr-space-8);
}

.dashboard__stat :deep(.el-statistic__head) {
  font: var(--mtr-font-sm);
  color: var(--mtr-text-secondary);
}

.dashboard__stat :deep(.el-statistic__content) {
  font: var(--mtr-font-num);
  color: var(--mtr-text-primary);
}

.dashboard__divider {
  margin: var(--mtr-space-4) 0;
}

.dashboard__scope {
  font: var(--mtr-font-sm);
  color: var(--mtr-text-secondary);
}

.dashboard__quick {
  display: flex;
  flex-wrap: wrap;
  gap: var(--mtr-space-2);
}

.dashboard__quick-btn {
  margin-left: 0;
}

.dashboard__switch {
  display: flex;
  align-items: center;
  gap: var(--mtr-space-4);
  flex-wrap: wrap;
}

.dashboard__switch-tip {
  display: inline-flex;
  align-items: center;
  gap: var(--mtr-space-1);
  font: var(--mtr-font-xs);
  color: var(--mtr-text-secondary);
}
</style>
