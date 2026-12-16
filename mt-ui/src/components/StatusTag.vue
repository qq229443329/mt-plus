<template>
  <el-tag :type="config.type" :effect="'light'" size="small" :class="['status-tag', `status-tag--${config.kind}`]">
    {{ config.label }}
  </el-tag>
</template>

<script setup>
import { useI18n } from 'vue-i18n'

const { t } = useI18n()

import { computed } from 'vue'
import { NORMAL_OPTIONS, STATUS_OPTIONS } from '@/utils/constants'

/**
 * 状态列统一渲染（G5 视觉整改，§6.1(c)）
 * 语义分色 + 描边 + 深色文字（提高对比度，不再是"几乎看不见的浅绿"）：
 * - 正常/启用/显示 → success（深绿字 + 淡绿底）
 * - 停用/禁用/隐藏 → info（灰）
 * - 异常/删除     → danger（红）
 */
const props = defineProps({
  /** 状态值："0" / "1" */
  value: { type: [String, Number], default: '0' },
  /** normal：正常/停用；enable：启用/停用；result：成功/失败；visible：显示/隐藏 */
  variant: { type: String, default: 'normal' }
})

const config = computed(() => {
  const value = String(props.value)

  if (props.variant === 'result') {
    const ok = value === '0'
    return { label: ok ? t('status.success') : t('status.fail'), type: ok ? 'success' : 'danger', kind: ok ? 'success' : 'danger' }
  }
  if (props.variant === 'visible') {
    // 「显示/隐藏」用中性色（G5：避免与「状态」双绿 tag 造成语义重复与视觉噪音）
    const show = value === '0'
    return { label: show ? t('status.show') : t('status.hide'), type: 'info', kind: show ? 'neutral' : 'muted' }
  }

  const dict = props.variant === 'enable' ? STATUS_OPTIONS : NORMAL_OPTIONS
  const hit = dict.find((item) => String(item.value) === value)
  const active = value === '0'
  return {
    label: hit ? hit.label : '—',
    type: active ? 'success' : 'info',
    kind: active ? 'success' : 'info'
  }
})
</script>

<style scoped lang="scss">
.status-tag {
  border-width: var(--mtr-border-width);
  border-style: solid;
  font-weight: 500;
}

/* 用深色文字 + 同色描边提升对比度（浅绿底上也能看清） */
.status-tag--success {
  --el-tag-text-color: var(--mtr-success-text);
  --el-tag-bg-color: var(--mtr-success-light);
  --el-tag-border-color: var(--mtr-success-text);
}

.status-tag--info {
  --el-tag-text-color: var(--mtr-info);
  --el-tag-bg-color: var(--mtr-info-light);
  --el-tag-border-color: var(--mtr-border);
}

.status-tag--danger {
  --el-tag-text-color: var(--mtr-danger);
  --el-tag-bg-color: var(--mtr-danger-light);
  --el-tag-border-color: var(--mtr-danger);
}

/* 中性（显示）：灰蓝，与「状态」绿 tag 区分 */
.status-tag--neutral {
  --el-tag-text-color: var(--mtr-info);
  --el-tag-bg-color: var(--mtr-info-light);
  --el-tag-border-color: var(--mtr-border);
}

/* 更弱（隐藏）：浅灰 */
.status-tag--muted {
  --el-tag-text-color: var(--mtr-text-placeholder);
  --el-tag-bg-color: var(--mtr-fill-light);
  --el-tag-border-color: var(--mtr-border-light);
}
</style>
