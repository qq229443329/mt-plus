<template>
  <div class="error-page">
    <el-icon :size="96" class="error-page__icon error-page__icon--warning"><WarningFilled /></el-icon>
    <h2 class="error-page__title">{{ t('errorPage.403Title') }}</h2>
    <p class="error-page__desc">{{ t('errorPage.403Desc') }}</p>
    <div class="error-page__actions">
      <el-button @click="goBack">{{ t('errorPage.back') }}</el-button>
      <el-button type="primary" @click="goDashboard">{{ t('errorPage.toDashboard') }}</el-button>
    </div>
  </div>
</template>

<script setup>
import { useI18n } from 'vue-i18n'

const { t } = useI18n()

import { useRouter } from 'vue-router'
import { WarningFilled } from '@element-plus/icons-vue'

const router = useRouter()

function goBack() {
  if (window.history.length > 1) router.back()
  else router.replace('/dashboard')
}

function goDashboard() {
  router.replace('/dashboard')
}
</script>

<style scoped lang="scss">
.error-page {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: var(--mtr-space-3);
  min-height: 60vh;
  padding: var(--mtr-space-10) var(--mtr-space-6);
  text-align: center;
}

.error-page__icon--warning {
  color: var(--mtr-warning);
  margin-bottom: var(--mtr-space-2);
}

.error-page__title {
  font: var(--mtr-font-h1);
  color: var(--mtr-text-primary);
}

.error-page__desc {
  font: var(--mtr-font-body);
  color: var(--mtr-text-secondary);
}

.error-page__actions {
  display: flex;
  gap: var(--mtr-space-2);
  margin-top: var(--mtr-space-4);
}
</style>
