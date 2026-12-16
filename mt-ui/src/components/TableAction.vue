<template>
  <!-- 下拉模式：items 非空时渲染「更多 ▾」；items 为空数组时什么都不渲染（避免出现点不动的死按钮） -->
  <el-dropdown
    v-if="isDropdown && items.length"
    trigger="click"
    placement="bottom-end"
    @command="handleCommand"
    @visible-change="(v) => (open = v)"
  >
    <button
      type="button"
      class="table-action"
      :class="{ 'is-open': open }"
      :data-perm="perm || undefined"
      :disabled="disabled"
    >
      <el-icon v-if="icon" :size="14"><component :is="icon" /></el-icon>
      <span>{{ label }}</span>
      <el-icon class="table-action__caret" :size="12"><component :is="open ? 'ArrowUp' : 'ArrowDown'" /></el-icon>
    </button>
    <template #dropdown>
      <el-dropdown-menu>
        <el-dropdown-item
          v-for="item in items"
          :key="item.command"
          :command="item.command"
          :divided="item.divided === true"
          :disabled="item.disabled === true"
        >
          <span class="table-action__menu-item" :class="{ 'is-danger': item.danger }" :data-perm="item.perm || undefined">
            <el-icon v-if="item.icon" :size="14"><component :is="item.icon" /></el-icon>
            <span>{{ item.label }}</span>
          </span>
        </el-dropdown-item>
      </el-dropdown-menu>
    </template>
  </el-dropdown>
  <template v-else-if="isDropdown" />

  <!-- 普通按钮模式 -->
  <el-tooltip v-else-if="tooltip" :content="tooltip" placement="top" effect="dark">
    <button
      type="button"
      class="table-action"
      :class="{ 'is-danger': danger, 'is-disabled': disabled }"
      :data-perm="perm || undefined"
      :disabled="disabled"
      @click="handleClick"
    >
      <el-icon v-if="icon" :size="14"><component :is="icon" /></el-icon>
      <span>{{ label }}</span>
    </button>
  </el-tooltip>
  <button
    v-else
    type="button"
    class="table-action"
    :class="{ 'is-danger': danger, 'is-disabled': disabled }"
    :data-perm="perm || undefined"
    :disabled="disabled"
    @click="handleClick"
  >
    <el-icon v-if="icon" :size="14"><component :is="icon" /></el-icon>
    <span>{{ label }}</span>
  </button>
</template>

<script setup>
import { useI18n } from 'vue-i18n'

const { t } = useI18n()

import { computed, ref } from 'vue'
import { ArrowDown, ArrowUp } from '@element-plus/icons-vue'
import { ElMessageBox } from 'element-plus'

/**
 * 表格行操作按钮（配 TableActions 使用，G5 视觉整改）
 * - 默认灰色文字，hover 才变主色/危险色 + 浅底（不再是一串蓝字）
 * - danger：hover 变红；confirmText：点击先二次确认（ui-spec §3.0(7)）
 * - items：渲染为「更多 ▾」下拉，项含 { label, icon, command, perm, danger, divided, disabled }
 * - perm：渲染为 data-perm 标记，供 AC-24-1/AC-24-2 用 querySelector 断言
 * - 仅支持原生 button / 根为元素的组件：v-hasPerm 的适用范围约束见 ui-spec §7.1
 */
const props = defineProps({
  label: { type: String, required: true },
  icon: { type: String, default: '' },
  perm: { type: String, default: '' },
  danger: { type: Boolean, default: false },
  disabled: { type: Boolean, default: false },
  tooltip: { type: String, default: '' },
  confirmText: { type: String, default: '' },
  /** 下拉模式：非空数组时渲染为下拉触发器 */
  items: { type: Array, default: null }
})

const emit = defineEmits(['click', 'command'])
const open = ref(false)
/** 是否为「下拉模式」（传了 items 数组即视为下拉，空数组时整体不渲染） */
const isDropdown = computed(() => Array.isArray(props.items))

async function handleClick() {
  if (props.disabled) return
  if (props.confirmText) {
    try {
      await ElMessageBox.confirm(props.confirmText, t('common.messages.tip'), {
        type: 'warning',
        confirmButtonText: t('common.actions.confirm'),
        cancelButtonText: t('common.actions.cancel'),
        confirmButtonClass: props.danger ? 'el-button--danger' : 'el-button--primary'
      })
    } catch (e) {
      return
    }
  }
  emit('click')
}

function handleCommand(command) {
  emit('command', command)
}
</script>

<style scoped lang="scss">
.table-action {
  display: inline-flex;
  align-items: center;
  gap: var(--mtr-space-1);
  height: 26px;
  padding: 0 6px;
  border: none;
  background: transparent;
  border-radius: var(--mtr-radius-sm);
  font-family: var(--mtr-font-family);
  font-size: var(--mtr-font-size-sm);
  color: var(--mtr-text-secondary);
  cursor: pointer;
  transition: color var(--mtr-duration-fast) var(--mtr-ease),
    background-color var(--mtr-duration-fast) var(--mtr-ease);
}

.table-action:hover:not(.is-disabled),
.table-action.is-open {
  color: var(--mtr-brand-500);
  background-color: var(--mtr-brand-50);
}

/* 危险操作默认即红（G5 第五轮：唯一主操作时"默认灰"会被误读为禁用） */
.table-action.is-danger {
  color: var(--mtr-danger);
}

.table-action.is-danger:hover:not(.is-disabled) {
  color: var(--mtr-danger-hover);
  background-color: var(--mtr-danger-light);
}

/* 真正禁用：更淡的灰 + not-allowed，与"可点的红"形成明确对比 */
.table-action.is-disabled,
.table-action.is-disabled.is-danger {
  color: var(--mtr-text-placeholder);
  background-color: transparent;
  cursor: not-allowed;
}

.table-action:focus-visible {
  outline: 2px solid var(--mtr-brand-500);
  outline-offset: 1px;
}

.table-action__caret {
  color: var(--mtr-text-placeholder);
}

.table-action__menu-item {
  display: inline-flex;
  align-items: center;
  gap: var(--mtr-space-2);
  color: var(--mtr-text-regular);
}

.table-action__menu-item.is-danger {
  color: var(--mtr-danger);
}
</style>
