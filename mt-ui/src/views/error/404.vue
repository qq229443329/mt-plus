<template>
  <div class="not-found">
    <el-icon :size="96" class="not-found__icon"><QuestionFilled /></el-icon>
    <h2 class="not-found__title">{{ t('errorPage.404Title') }}</h2>
    <p class="not-found__desc">{{ t('errorPage.404Desc') }}</p>
    <el-button type="primary" @click="goDashboard">{{ t('errorPage.toDashboard') }}</el-button>
  </div>
</template>

<script setup>
import { useI18n } from 'vue-i18n'

const { t } = useI18n()

import { useRouter } from 'vue-router'
import { QuestionFilled } from '@element-plus/icons-vue'

const router = useRouter()

function goDashboard() {
  router.replace('/dashboard')
}
</script>

<style scoped lang="scss">
.not-found {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: var(--mtr-space-3);
  min-height: 100vh;
  padding: var(--mtr-space-10) var(--mtr-space-6);
  background-color: var(--mtr-bg-page);
  text-align: center;
}

.not-found__icon {
  color: var(--mtr-info);
  margin-bottom: var(--mtr-space-2);
}

.not-found__title {
  font: var(--mtr-font-h1);
  color: var(--mtr-text-primary);
}

.not-found__desc {
  font: var(--mtr-font-body);
  color: var(--mtr-text-secondary);
  margin-bottom: var(--mtr-space-4);
}
</style>
