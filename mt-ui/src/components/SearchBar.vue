<template>
  <div class="mtr-card search-bar">
    <el-form
      :inline="true"
      class="query-form"
      label-width="auto"
      label-position="right"
      :style="formStyle"
      @submit.prevent
      @keyup.enter="handleEnter"
    >
      <slot />
      <el-form-item class="search-bar__actions">
        <el-button type="primary" :loading="loading" @click="emit('query')">
          <el-icon><Search /></el-icon>
          <span>{{ t('common.actions.query') }}</span>
        </el-button>
        <el-button :disabled="loading" @click="emit('reset')">
          <el-icon><Refresh /></el-icon>
          <span>{{ t('common.actions.reset') }}</span>
        </el-button>
        <slot name="extra" />
      </el-form-item>
    </el-form>
  </div>
</template>

<script setup>
import { useI18n } from 'vue-i18n'

const { t } = useI18n()

import { computed } from 'vue'
import { Search, Refresh } from '@element-plus/icons-vue'

/**
 * 查询区（G5 视觉整改）
 * - 每个条件带 label（不再只靠 placeholder），label 右对齐、宽度 auto
 * - 控件宽度统一：文本 200 / 下拉 160 / 时间区间 360；`dense` 时收窄为 170 / 120 / 300（日志页条件多）
 * - 查询/重置按钮右对齐；内边距 16/20
 * 说明：宽度用**内联 CSS 变量**下发（而非页面 :deep 覆盖），避免与组件自身样式的层叠顺序打架
 */
const props = defineProps({
  loading: { type: Boolean, default: false },
  /** 紧凑模式：条件多（4~5 个）的页面用它把控件收窄，尽量一行放下 */
  dense: { type: Boolean, default: false },
  inputWidth: { type: String, default: '' },
  selectWidth: { type: String, default: '' },
  dateWidth: { type: String, default: '' }
})
const emit = defineEmits(['query', 'reset'])

const formStyle = computed(() => ({
  '--mtr-query-input-width': props.inputWidth || (props.dense ? '170px' : '200px'),
  '--mtr-query-select-width': props.selectWidth || (props.dense ? '120px' : '160px'),
  '--mtr-query-date-width': props.dateWidth || (props.dense ? '300px' : '360px'),
  '--mtr-query-item-gap': props.dense ? 'var(--mtr-space-3)' : 'var(--mtr-space-5)'
}))

/** 回车在任一输入框内等价于点「查询」（§3.0(2)）；textarea 内回车不触发 */
function handleEnter(event) {
  if (event?.target?.tagName === 'TEXTAREA') return
  if (props.loading) return
  emit('query')
}
</script>

<style scoped lang="scss">
.search-bar {
  padding: var(--mtr-space-4) var(--mtr-space-5);
}

.query-form {
  display: grid;
  /* 自适应列：不再依赖固定 px 宽度，窗口稍窄也不会突然换行（G5 第六轮） */
  grid-template-columns: repeat(auto-fill, minmax(220px, 1fr));
  column-gap: var(--mtr-space-4);
  row-gap: var(--mtr-space-3);
  align-items: center;
}

.query-form :deep(.el-form-item) {
  margin: 0;
  display: flex;
  align-items: center;
  min-width: 0;
}

/* label 与控件之间必须留 12px，且 label 不折行、不被控件压住（G5 第七轮） */
.query-form :deep(.el-form-item__label) {
  flex: 0 0 auto;
  padding-right: var(--mtr-space-3);
  white-space: nowrap;
  line-height: 32px;
}

.query-form :deep(.el-form-item__content) {
  flex: 1 1 auto;
  min-width: 0;
  margin-left: 0 !important;
}

/* 控件占满所在网格列（宽度由 grid 决定，页面不再各写各的） */
.query-form :deep(.el-input),
.query-form :deep(.el-input-number),
.query-form :deep(.el-date-editor),
.query-form :deep(.el-date-editor--datetimerange),
.query-form :deep(.el-date-editor--daterange) {
  width: 100%;
}

/* 窄控件给上限，避免状态/结果这类下拉过宽 */
.query-form :deep(.el-select) {
  width: 100%;
  max-width: 180px;
}

/* 操作按钮区固定落在**最后一列**右侧：
   条件项自动填充前面的列，按钮永远在容器右缘（换行时也不会左侧留空） */
.search-bar__actions {
  grid-column: -2 / -1;
  justify-self: end;
  margin: 0 !important;
}

.search-bar__actions :deep(.el-form-item__content) {
  gap: var(--mtr-space-2);
  flex-wrap: nowrap;
  white-space: nowrap;
}
</style>
