import { useUserStore } from '@/stores/user'

/**
 * 按钮级权限指令（F-41、ui-spec §7.1）
 * 用法：v-hasPerm="'system:user:add'" 或 v-hasPerm="['a:b:c','d:e:f']"（任一命中即可见）
 * 行为：权限码不在集合内 → **移除 DOM 节点**（removeChild），不是 display:none；
 *      移除前打 data-perm 标记（AC-24-1 断言存在性，AC-24-2 断言移除后 querySelector 为 null）
 * 边界：仅在 mounted 判定一次；租户切换后整页重建，不动态恢复
 */
function normalizeCodes(value) {
  if (!value) return []
  if (Array.isArray(value)) return value.filter(Boolean)
  return [value]
}

function apply(el, binding) {
  const codes = normalizeCodes(binding.value)
  el.setAttribute('data-perm', codes.join(','))
  if (codes.length === 0) return
  const userStore = useUserStore()
  const allowed = codes.some((code) => userStore.hasPerm(code))
  if (allowed) return
  if (el.parentNode) el.parentNode.removeChild(el)
}

export default {
  mounted(el, binding) {
    apply(el, binding)
  }
}
