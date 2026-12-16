/**
 * 业务自定义图标统一出口（内联 SVG 组件，非独立 .svg 资源）
 */
export { default as IconPalette } from './IconPalette.vue'
export { default as IconLayoutLeft } from './IconLayoutLeft.vue'
export { default as IconLayoutCenter } from './IconLayoutCenter.vue'
export { default as IconLayoutRight } from './IconLayoutRight.vue'
export { default as IconTranslation } from './IconTranslation.vue'
export { default as IconTest } from './IconTest.vue'
export { default as IconTenant } from './IconTenant.vue'
export { default as IconMT } from './IconMT.vue'

/** 菜单图标选择器「自定义」页签可选名称（与组件 defineOptions.name 一致） */
export const CUSTOM_ICON_NAMES = [
  'IconPalette',
  'IconLayoutLeft',
  'IconLayoutCenter',
  'IconLayoutRight',
  'IconTranslation',
  'IconTest',
  'IconTenant',
  'IconMT'
]