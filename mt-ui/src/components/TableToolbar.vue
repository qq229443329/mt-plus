<template>
  <div class="table-toolbar">
    <div class="table-toolbar__left">
      <span v-if="title" class="table-toolbar__title">{{ title }}</span>
      <span v-if="subtitle" class="table-toolbar__subtitle">{{ subtitle }}</span>
      <slot />
    </div>
    <div class="table-toolbar__right">
      <slot name="right" />
      <el-tooltip v-if="showRefresh" :content="t('common.actions.refresh')" placement="top">
        <el-button :disabled="loading" circle :aria-label="t('common.actions.refresh')" @click="emit('refresh')">
          <el-icon><Refresh /></el-icon>
        </el-button>
      </el-tooltip>
      <slot name="columns" />
    </div>
  </div>
</template>

<script setup>
import { useI18n } from 'vue-i18n'

const { t } = useI18n()

import { Refresh } from '@element-plus/icons-vue'

/**
 * 表格工具栏（G5 视觉整改）
 * - 高 48；左区：`title` + `subtitle`（如「在线会话 · 当前 10 个活跃会话」）或主操作按钮；右区：圆形图标按钮 + tooltip
 * - 「共 N 条」只在底部分页器展示；`total` 参数保留仅为兼容旧调用
 * - 无主操作的页面（监控/日志）用 title + subtitle 填充左区，避免「左空一片、右侧孤零零一个控件」
 */
defineProps({
  /** 左区标题（无主操作按钮的页面用它填左区） */
  title: { type: String, default: '' },
  /** 左区副标题（如「共 82 条」「当前 10 个活跃会话」） */
  subtitle: { type: String, default: '' },
  /** @deprecated 「共 N 条」已移至分页器，仅为兼容保留 */
  total: { type: Number, default: null },
  showRefresh: { type: Boolean, default: true },
  loading: { type: Boolean, default: false }
})
const emit = defineEmits(['refresh'])
</script>

<style scoped lang="scss">
.table-toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  min-height: 48px;
  gap: var(--mtr-space-2);
  margin-bottom: var(--mtr-space-3);
}

.table-toolbar__left,
.table-toolbar__right {
  display: flex;
  align-items: center;
  gap: var(--mtr-space-2);

  .el-button + .el-button {
    margin-left: 0;
  }
}

.table-toolbar__title {
  font-size: var(--mtr-font-size-h2);
  line-height: 24px;
  font-weight: 600;
  color: var(--mtr-text-primary);
}

.table-toolbar__subtitle {
  font: var(--mtr-font-sm);
  color: var(--mtr-text-secondary);
}

.table-toolbar__subtitle::before {
  content: '·';
  margin-right: var(--mtr-space-2);
  color: var(--mtr-text-placeholder);
}
</style>
