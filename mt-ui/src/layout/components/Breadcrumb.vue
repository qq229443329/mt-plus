<template>
  <el-breadcrumb class="breadcrumb" separator="/">
    <el-breadcrumb-item :to="{ path: '/dashboard' }">
      <el-icon :size="14" :aria-label="t('component.breadcrumb.home')"><House /></el-icon>
    </el-breadcrumb-item>
    <el-breadcrumb-item
      v-for="(item, index) in items"
      :key="item.fullPath"
      :to="index < items.length - 1 ? { path: item.fullPath } : undefined"
    >
      {{ item.title }}
    </el-breadcrumb-item>
  </el-breadcrumb>
</template>

<script setup>
import { useI18n } from 'vue-i18n'

const { t } = useI18n()

import { computed } from 'vue'
import { useRoute } from 'vue-router'
import { House } from '@element-plus/icons-vue'
import { usePermissionStore } from '@/stores/permission'
import { translateMenuTitle } from '@/router/dynamic'

const route = useRoute()
const permissionStore = usePermissionStore()

/**
 * 面包屑：首页 / {目录名} / {菜单名}，最后一级不可点击（§1.2）
 */
const items = computed(() => {
  if (route.path === '/dashboard') return []
  const current = permissionStore.flatMenus.find((item) => item.fullPath === route.path)
  if (current) {
    const chain = [...(current.parents || []), current]
    return chain
      .filter((node) => node.title || node.rawTitle)
      .map((node) => ({ title: translateMenuTitle(node.fullPath, node.rawTitle || node.title), fullPath: node.fullPath }))
  }
  const fallback = route.meta?.titleKey ? t(route.meta.titleKey) : route.meta?.title
  const title = translateMenuTitle(route.path, fallback)
  return title ? [{ title, fullPath: route.path }] : []
})
</script>

<style scoped lang="scss">
.breadcrumb {
  font: var(--mtr-font-sm);
  white-space: nowrap;
}

.breadcrumb :deep(.el-breadcrumb__inner) {
  color: var(--mtr-text-secondary);
  font-weight: 400;
}

.breadcrumb :deep(.el-breadcrumb__item:last-child .el-breadcrumb__inner) {
  color: var(--mtr-text-primary);
}
</style>
