<template>
  <span v-if="hasValue" class="cell-text">{{ text }}</span>
  <span v-else class="text-empty">—</span>
</template>

<script setup>
import { computed } from 'vue'
import { EMPTY_TEXT } from '@/utils/format'

/**
 * 表格单元格文本（G5 视觉整改，§3.0(3)）
 * 有值 → 原样输出；空值（null / undefined / '' / 0 个元素的数组）→ 统一 `—` + 占位色
 * 用途：全站禁止页面各自写 `—` / `-` / `暂无` / 空白
 */
const props = defineProps({
  value: { type: [String, Number, Array, Object], default: null }
})

const hasValue = computed(() => {
  const v = props.value
  if (v === null || v === undefined) return false
  if (typeof v === 'string') return v.trim() !== ''
  if (Array.isArray(v)) return v.length > 0
  return true
})

const text = computed(() => {
  const v = props.value
  if (Array.isArray(v)) return v.join('、')
  return v === null || v === undefined ? EMPTY_TEXT : String(v)
})
</script>
