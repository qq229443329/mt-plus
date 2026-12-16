<template>
  <el-main class="app-main">
    <el-alert
      v-if="appStore.tenantDisabled"
      class="app-main__alert"
      type="error"
      show-icon
      :closable="false"
      :title="t('component.appMain.tenantDisabledTitle')"
      :description="t('component.appMain.tenantDisabledDesc')"
    />
    <div class="app-main__inner">
      <router-view v-slot="{ Component, route }">
        <keep-alive :max="10">
          <component :is="Component" :key="`${route.path}-${appStore.viewVersion}`" />
        </keep-alive>
      </router-view>
    </div>
  </el-main>
</template>

<script setup>
import { useI18n } from 'vue-i18n'

const { t } = useI18n()

import { useAppStore } from '@/stores/app'

const appStore = useAppStore()
</script>

<style scoped lang="scss">
.app-main {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  padding: var(--mtr-content-padding);
  background-color: var(--mtr-bg-page);
}

.app-main__alert {
  max-width: var(--mtr-content-max-width);
  margin: 0 auto var(--mtr-space-4);
}

.app-main__inner {
  max-width: var(--mtr-content-max-width);
  margin: 0 auto;
}
</style>
