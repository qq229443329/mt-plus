<template>
  <div class="empty-state">
    <el-empty :image-size="96" :description="description || t('component.emptyState')">
      <slot />
    </el-empty>
  </div>
</template>

<script setup>
import { useI18n } from 'vue-i18n'

const { t } = useI18n()

/** 空态统一封装（§5.2，el-empty 内置 SVG，零图片文件） */
defineProps({
  description: { type: String, default: '' }
})
</script>

<style scoped lang="scss">
.empty-state {
  padding: var(--mtr-space-6) 0;
}
</style>
