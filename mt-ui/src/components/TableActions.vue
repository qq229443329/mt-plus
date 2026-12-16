<template>
  <div class="table-actions">
    <slot />
  </div>
</template>

<script setup>
/**
 * 表格行操作容器（G5 视觉整改）
 * - 右对齐；相邻操作之间 1px 竖线分隔（让"一串糊字"变清爽的关键）
 * - 分隔线用伪元素实现：TableAction 的 `.table-action { border: none }` 会覆盖 border-left，
 *   故改用 ::before 画线，保证「原生 button 项」与「el-dropdown 包裹项」表现一致
 * - 子项用 <TableAction>；无权限的项请用 v-if 移除（el-dropdown-item 上不能用 v-hasPerm，见 ui-spec §7.1）
 */
</script>

<style scoped lang="scss">
.table-actions {
  display: inline-flex;
  align-items: center;
  justify-content: flex-end;
  white-space: nowrap;
}

/* 相邻操作之间 1px 竖线（首个不显示）：伪元素，不受子项 border 重置影响 */
.table-actions > :deep(* + *) {
  position: relative;
}

.table-actions > :deep(* + *)::before {
  content: '';
  position: absolute;
  left: 0;
  top: 5px;
  bottom: 5px;
  width: var(--mtr-border-width);
  background-color: var(--mtr-border-lighter);
  pointer-events: none;
}
</style>
