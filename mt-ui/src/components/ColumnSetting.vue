<template>
  <!-- tooltip 在外层，避免与 popover 争用点击（同 LoginToolbar dropdown） -->
  <el-tooltip :content="t('common.table.columns')" placement="top">
    <span class="column-setting__host">
      <el-popover
        trigger="click"
        :width="200"
        placement="bottom-end"
        popper-class="column-setting-popper"
      >
        <template #reference>
          <el-button :aria-label="t('common.table.columns')" circle>
            <el-icon><Operation /></el-icon>
          </el-button>
        </template>
        <el-checkbox-group :model-value="modelValue" class="column-setting" @update:model-value="handleChange">
          <el-checkbox
            v-for="column in columns"
            :key="column.key"
            :value="column.key"
            :disabled="column.fixed === true"
          >
            {{ column.label }}
          </el-checkbox>
        </el-checkbox-group>
      </el-popover>
    </span>
  </el-tooltip>
</template>
<script setup>
import { useI18n } from 'vue-i18n'
import { Operation } from '@element-plus/icons-vue'

const { t } = useI18n()

/**
 * 列设置（§3.0(3)）：仅 P-07/P-13/P-14 使用
 * 勾选项写入 localStorage `mtrb:table-cols:{routeName}`；主键列不可关闭，至少保留 1 列
 */
const props = defineProps({
  modelValue: { type: Array, default: () => [] },
  columns: { type: Array, default: () => [] },
  storageKey: { type: String, default: '' }
})
const emit = defineEmits(['update:modelValue'])

/**
 * 同步勾选列并持久化；固定列始终保留，至少 1 列可见。
 * @param {string[]} value 当前勾选的列 key
 */
function handleChange(value) {
  const fixedKeys = props.columns.filter((item) => item.fixed).map((item) => item.key)
  const next = Array.from(new Set([...fixedKeys, ...value]))
  if (next.length === 0) return
  emit('update:modelValue', next)
  if (props.storageKey) {
    try {
      localStorage.setItem(props.storageKey, JSON.stringify(next))
    } catch (e) {
      /* noop */
    }
  }
}
</script>

<style scoped lang="scss">
.column-setting__host {
  display: inline-flex;
  vertical-align: middle;
}
</style>

<style lang="scss">
/* popover teleport 到 body，样式挂在 popper-class 上 */
.column-setting-popper {
  .column-setting {
    display: flex;
    flex-direction: column;
    align-items: flex-start;
    gap: var(--mtr-space-2);
    max-height: min(360px, 60vh);
    overflow-y: auto;
  }

  .column-setting .el-checkbox {
    display: flex;
    align-items: center;
    width: 100%;
    height: auto;
    margin-right: 0;
  }

  .column-setting .el-checkbox__label {
    line-height: 20px;
  }
}
</style>