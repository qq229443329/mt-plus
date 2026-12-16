<template>
  <div class="table-error">
    <el-icon :size="48" class="table-error__icon"><WarningFilled /></el-icon>
    <div class="table-error__title">{{ t('component.errorState.title') }}</div>
    <div class="table-error__desc">{{ reason || t('component.errorState.desc') }}</div>
    <el-button type="primary" @click="emit('retry')">
      <el-icon><Refresh /></el-icon>
      <span>{{ t('common.actions.retry') }}</span>
    </el-button>
  </div>
</template>

<script setup>
import { useI18n } from 'vue-i18n'

const { t } = useI18n()

import { WarningFilled, Refresh } from '@element-plus/icons-vue'

defineProps({
  reason: { type: String, default: '' }
})
const emit = defineEmits(['retry'])
</script>
