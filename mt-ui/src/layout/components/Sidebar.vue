<template>
  <el-aside :width="width" class="sidebar" :class="{ 'is-collapsed': collapsed }">
    <div class="sidebar__logo" role="button" tabindex="0" @click="goHome" @keyup.enter="goHome">
      <span class="sidebar__logo-mark">
        <img
          v-if="tenantSettings.hasCustomLogo"
          :src="tenantSettings.systemLogo"
          :alt="tenantSettings.displayNameShort"
          class="sidebar__logo-img"
        />
        <el-icon v-else :size="18"><Setting /></el-icon>
      </span>
      <span v-show="!collapsed" class="sidebar__logo-text">{{ tenantSettings.displayNameShort }}</span>
    </div>
    <el-scrollbar class="sidebar__scroll">
      <el-menu
        :collapse="collapsed"
        :default-active="activePath"
        :collapse-transition="false"
        popper-class="mtr-menu-popup"
        unique-opened
        router
        class="sidebar__menu"
      >
        <template v-for="item in menuTree" :key="item.menuId">
          <el-sub-menu v-if="item.children.length > 0" :index="item.fullPath || String(item.menuId)">
            <template #title>
              <el-icon :size="18"><component :is="item.icon || 'Menu'" /></el-icon>
              <!-- 折叠态不渲染文字：EP 会按 title 文本生成 tooltip，与 flyout 浮层重复（G5 第四轮） -->
              <span v-if="!collapsed" class="sidebar__menu-text">{{ menuTitle(item) }}</span>
            </template>
            <el-menu-item v-for="child in item.children" :key="child.menuId" :index="child.fullPath">
              <el-icon :size="18"><component :is="child.icon || 'Menu'" /></el-icon>
              <template #title>{{ menuTitle(child) }}</template>
            </el-menu-item>
          </el-sub-menu>
          <!-- 顶层叶子：保留 #title，折叠态 EP 据此生成名称 tooltip（折叠态唯一的文字提示） -->
          <el-menu-item v-else :index="item.fullPath">
            <el-icon :size="18"><component :is="item.icon || 'Menu'" /></el-icon>
            <template #title>{{ menuTitle(item) }}</template>
          </el-menu-item>
        </template>
      </el-menu>
    </el-scrollbar>
  </el-aside>
</template>

<script setup>
import { useI18n } from 'vue-i18n'

const { t } = useI18n()

import { computed } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { Setting } from '@element-plus/icons-vue'
import { useAppStore } from '@/stores/app'
import { usePermissionStore } from '@/stores/permission'
import { useTenantSettingsStore } from '@/stores/tenantSettings'
import { resolveMenuPath, translateMenuTitle } from '@/router/dynamic'

const appStore = useAppStore()
const permissionStore = usePermissionStore()
const tenantSettings = useTenantSettingsStore()
const route = useRoute()
const router = useRouter()

const collapsed = computed(() => appStore.sidebarCollapsed)
const width = computed(() => appStore.sidebarWidth)
const activePath = computed(() => route.path)

/**
 * 侧边栏渲染规则（§1.5）：
 * 只渲染已授权且 visible=0 的 M/C 节点；M 节点无可见子节点时不渲染；
 * F 节点永不进入导航（/auth/routers 也不下发 F）
 */
function normalize(nodes, parentPath) {
  if (!Array.isArray(nodes)) return []
  return nodes
    .filter((node) => !(node.meta?.hidden === true || node.visible === '1'))
    .map((node) => {
      const fullPath = resolveMenuPath(node, parentPath)
      const children = normalize(node.children, fullPath)
      return {
        menuId: node.menuId,
        title: node.meta?.title || node.menuName || '',
        icon: node.meta?.icon || node.icon || '',
        orderNum: node.meta?.orderNum ?? node.orderNum ?? 0,
        fullPath,
        isLeaf: !!node.component,
        children
      }
    })
    .filter((item) => item.children.length > 0 || item.isLeaf)
    .sort((a, b) => a.orderNum - b.orderNum || a.menuId - b.menuId)
}

const menuTree = computed(() => normalize(permissionStore.menus, ''))

/** 菜单标题（按当前语言实时翻译，未收录路径回退 DB 原名） */
function menuTitle(item) {
  return translateMenuTitle(item.fullPath, item.rawTitle || item.title)
}

function goHome() {
  router.push('/dashboard')
}
</script>

<style scoped lang="scss">
.sidebar {
  display: flex;
  flex-direction: column;
  height: 100vh;
  background-color: var(--mtr-bg-container);
  border-right: var(--mtr-border-width) solid var(--mtr-border-light);
  transition: width var(--mtr-duration-base) var(--mtr-ease);
  overflow: hidden;
}

.sidebar__logo {
  display: flex;
  align-items: center;
  gap: var(--mtr-space-2);
  height: var(--mtr-navbar-height);
  padding: 0 var(--mtr-space-4);
  border-bottom: var(--mtr-border-width) solid var(--mtr-border-light);
  cursor: pointer;
  flex-shrink: 0;
}

/* 品牌标识：主色圆角底 + 白色图标（G5） */
.sidebar__logo-mark {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 28px;
  height: 28px;
  border-radius: var(--mtr-radius-md);
  background-color: var(--mtr-brand-500);
  color: var(--mtr-bg-container);
  flex-shrink: 0;
  overflow: hidden;
}

.sidebar__logo-img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.sidebar__logo-text {
  font-size: 15px;
  line-height: 22px;
  font-weight: 600;
  color: var(--mtr-text-primary);
  white-space: nowrap;
  transition: opacity var(--mtr-duration-fast) var(--mtr-ease);
}

.sidebar__scroll {
  flex: 1;
  min-height: 0;
  padding: var(--mtr-space-2);
}

.sidebar__menu {
  border-right: none;
}

.sidebar__menu:not(.el-menu--collapse) {
  width: 100%;
}

:deep(.el-menu-item),
:deep(.el-sub-menu__title) {
  height: 44px;
  line-height: 44px;
  border-radius: var(--mtr-radius-md);
  margin-bottom: var(--mtr-space-1);
  overflow: hidden;
}

:deep(.el-sub-menu .el-menu-item) {
  height: 40px;
  line-height: 40px;
  padding-left: 44px !important;
}

/* ================= 折叠态（G5 第四轮） ================= */
/* 1) 去掉左右内边距，让 64px 的菜单填满 64px 容器，图标与 logo 同轴居中 */
.sidebar.is-collapsed .sidebar__scroll {
  padding-left: 0;
  padding-right: 0;
}

.sidebar.is-collapsed .sidebar__menu,
.sidebar.is-collapsed :deep(.el-menu--collapse) {
  width: 100%;
}

.sidebar.is-collapsed .sidebar__logo {
  justify-content: center;
  padding: 0;
  gap: 0;
}

/* 2) 折叠态操作区做成 48×40 圆角方块（不再整条铺满），hover/激活均为圆角高亮 */
.sidebar.is-collapsed :deep(.el-menu--collapse > .el-menu-item),
.sidebar.is-collapsed :deep(.el-menu--collapse > .el-sub-menu > .el-sub-menu__title) {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 48px;
  height: 40px;
  margin: 0 auto var(--mtr-space-1);
  padding: 0 !important;
  border-radius: var(--mtr-radius-md);
  line-height: 40px;
}

.sidebar.is-collapsed :deep(.el-menu--collapse > .el-menu-item .el-icon),
.sidebar.is-collapsed :deep(.el-menu--collapse > .el-sub-menu > .el-sub-menu__title .el-icon) {
  margin: 0;
}

/* 3) 激活态必须有可见高亮（当前页 / 其父级目录） */
.sidebar.is-collapsed :deep(.el-menu--collapse > .el-menu-item.is-active),
.sidebar.is-collapsed :deep(.el-menu--collapse > .el-sub-menu.is-active > .el-sub-menu__title) {
  background-color: var(--mtr-brand-50);
  color: var(--mtr-brand-500);
}

.sidebar.is-collapsed :deep(.el-menu--collapse > .el-menu-item:hover),
.sidebar.is-collapsed :deep(.el-menu--collapse > .el-sub-menu > .el-sub-menu__title:hover) {
  background-color: var(--mtr-brand-50);
  color: var(--mtr-brand-600);
}

/* 折叠态不显示左侧 3px 竖条（方块高亮已足够表达选中） */
.sidebar.is-collapsed :deep(.el-menu-item.is-active::before) {
  display: none;
}
</style>
