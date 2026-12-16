<template>
  <div class="login-toolbar">
    <div class="login-toolbar__pill" :class="{ 'is-palette-expanded': paletteExpanded }">
      <div class="login-toolbar__main">
        <!-- 调色板 -->
        <div
          class="login-toolbar__palette-hit"
          :class="{ 'is-expanded': paletteExpanded }"
          @mouseenter="openPalettePanel"
          @mouseleave="scheduleClosePalettePanel">
          <div class="login-toolbar__palette-zone">
            <div class="login-toolbar__palette-rail" :class="{ 'is-expanded': paletteExpanded }">
            <div class="login-toolbar__palettes" role="group" :aria-label="t('login.toolbar.palette')">
              <el-tooltip v-for="p in palettes" :key="p.key" :content="p.name" placement="bottom">
                <button
                  type="button"
                  class="palette-dot"
                  :class="{ 'is-active': !themeStore.customBrand && themeStore.palette === p.key }"
                  :style="{ backgroundColor: p.brand }"
                  :aria-label="p.name"
                  :aria-pressed="!themeStore.customBrand && themeStore.palette === p.key"
                  @click="themeStore.setPalette(p.key)"
                >
                  <el-icon v-if="!themeStore.customBrand && themeStore.palette === p.key" :size="12">
                    <Select />
                  </el-icon>
                </button>
              </el-tooltip>
            </div>
            </div>
            <el-tooltip :content="t('login.toolbar.theme')" placement="bottom">
              <button
                type="button"
                class="login-toolbar__btn login-toolbar__btn--palette"
                :style="{ color: paletteIconColor }"
                :aria-label="t('login.toolbar.theme')"
                @click="themeVisible = true"
              >
                <el-icon :size="18"><IconPalette /></el-icon>
              </button>
            </el-tooltip>
          </div>
        </div>

        <!-- 布局：tooltip 包在外层，避免与 dropdown 争用点击 -->
        <el-tooltip :content="t('login.toolbar.layout')" placement="bottom">
          <span class="login-toolbar__dropdown-host">
            <el-dropdown trigger="click" placement="bottom-end" @command="onLayoutCommand">
              <button type="button" class="login-toolbar__btn" :aria-label="t('login.toolbar.layout')">
                <el-icon :size="18"><component :is="currentLayoutIcon" /></el-icon>
              </button>
              <template #dropdown>
                <el-dropdown-menu>
                  <el-dropdown-item v-for="item in layoutOptions" :key="item.key" :command="item.key">
                    <span class="toolbar-item" :class="{ 'is-active': themeStore.loginLayout === item.key }">
                      <el-icon :size="16"><component :is="item.icon" /></el-icon>
                      <span class="toolbar-item__text">{{ item.name }}</span>
                      <el-icon v-if="themeStore.loginLayout === item.key" class="toolbar-item__check" :size="14">
                        <Select />
                      </el-icon>
                    </span>
                  </el-dropdown-item>
                </el-dropdown-menu>
              </template>
            </el-dropdown>
          </span>
        </el-tooltip>

        <!-- 语言 -->
        <el-tooltip :content="t('login.toolbar.language')" placement="bottom">
          <span class="login-toolbar__dropdown-host">
            <el-dropdown trigger="click" placement="bottom-end" @command="onLocaleCommand">
              <button type="button" class="login-toolbar__btn" :aria-label="t('login.toolbar.language')">
                <el-icon :size="18"><IconTranslation /></el-icon>
              </button>
              <template #dropdown>
                <el-dropdown-menu>
                  <el-dropdown-item v-for="item in localeOptions" :key="item.key" :command="item.key">
                    <span class="toolbar-item" :class="{ 'is-active': localeStore.locale === item.key }">
                      <span class="toolbar-item__dot" />
                      <span class="toolbar-item__text">{{ item.name }}</span>
                      <el-icon v-if="localeStore.locale === item.key" class="toolbar-item__check" :size="14">
                        <Select />
                      </el-icon>
                    </span>
                  </el-dropdown-item>
                </el-dropdown-menu>
              </template>
            </el-dropdown>
          </span>
        </el-tooltip>

        <!-- 主题 -->
        <el-tooltip :content="isDark ? t('login.toolbar.toLight') : t('login.toolbar.toDark')" placement="bottom">
          <button
            type="button"
            class="login-toolbar__btn"
            :aria-label="isDark ? t('login.toolbar.toLight') : t('login.toolbar.toDark')"
            @click="toggleDark"
          >
            <el-icon :size="18"><component :is="isDark ? 'Sunny' : 'Moon'" /></el-icon>
          </button>
        </el-tooltip>
      </div>
    </div>

    <ThemeDrawer v-model="themeVisible" />
  </div>
</template>

<script setup>
import { computed, onUnmounted, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { Select } from '@element-plus/icons-vue'
import { IconLayoutLeft, IconLayoutCenter, IconLayoutRight, IconPalette, IconTranslation } from '@/components/icons'
import { useThemeStore, PRESET_PALETTES } from '@/stores/theme'
import { useLocaleStore, LOCALE_OPTIONS } from '@/stores/locale'
import ThemeDrawer from '@/layout/components/ThemeDrawer.vue'

const { t } = useI18n()
const themeStore = useThemeStore()
const localeStore = useLocaleStore()
const themeVisible = ref(false)
/** 悬停调色板区域时展开预设色点条 */
const paletteExpanded = ref(false)
/** 移出色点热区后延时收起，避免路径偏差导致立刻关闭 */
const PALETTE_PANEL_CLOSE_MS = 280
let palettePanelCloseTimer = null

/** 鼠标进入调色板/色点整块热区：立即展开并取消待关闭定时器 */
function openPalettePanel() {
  if (palettePanelCloseTimer) {
    clearTimeout(palettePanelCloseTimer)
    palettePanelCloseTimer = null
  }
  paletteExpanded.value = true
}

/** 鼠标离开热区：短暂延时后再收起，便于从调色板移到色点 */
function scheduleClosePalettePanel() {
  if (palettePanelCloseTimer) {
    clearTimeout(palettePanelCloseTimer)
  }
  palettePanelCloseTimer = setTimeout(() => {
    paletteExpanded.value = false
    palettePanelCloseTimer = null
  }, PALETTE_PANEL_CLOSE_MS)
}

onUnmounted(() => {
  if (palettePanelCloseTimer) {
    clearTimeout(palettePanelCloseTimer)
  }
})

const isDark = computed(() => themeStore.isDark)
const palettes = computed(() => PRESET_PALETTES.map((p) => ({ ...p })))
/** 调色板图标跟当前主色（与选中色点一致） */
const paletteIconColor = computed(() => themeStore.activeBrand)

const layoutOptions = computed(() => [
  { key: 'left', name: t('login.layout.left'), icon: IconLayoutLeft },
  { key: 'center', name: t('login.layout.center'), icon: IconLayoutCenter },
  { key: 'right', name: t('login.layout.right'), icon: IconLayoutRight }
])

const currentLayoutIcon = computed(() => {
  const matched = layoutOptions.value.find((item) => item.key === themeStore.loginLayout)
  return matched?.icon ?? IconLayoutLeft
})

const localeOptions = computed(() =>
  LOCALE_OPTIONS.map((item) => ({ key: item.key, name: t(`language.${item.key}`) }))
)

function onLayoutCommand(key) {
  themeStore.setLoginLayout(key)
}

function onLocaleCommand(key) {
  localeStore.setLocale(key)
}

/** 亮暗切换：复用 theme store（system 时按当前解析结果反向切换） */
function toggleDark() {
  themeStore.setMode(isDark.value ? 'light' : 'dark')
}
</script>

<style scoped lang="scss">
.login-toolbar {
  position: fixed;
  top: 24px;
  right: 24px;
  z-index: 10;
}

/* 胶囊右缘固定；展开时只增大左内边距，图标列不横移 */
.login-toolbar__pill {
  --palette-rail-width: 142px;
  display: inline-flex;
  justify-content: flex-end;
  align-items: center;
  // padding: 8px 10px;
  border-radius: 999px;
  background-color: var(--mtr-fill-light);
  border: var(--mtr-border-width) solid var(--mtr-border-lighter);
  box-shadow: var(--mtr-shadow-sm);
  transition: padding-left 0.32s var(--mtr-ease);
}

.login-toolbar__pill.is-palette-expanded {
  padding-left: calc(10px + var(--palette-rail-width) + 4px);
}

.login-toolbar__main {
  display: inline-flex;
  align-items: center;
  gap: 2px;
  flex-shrink: 0;
}

.login-toolbar__palette-hit {
  position: relative;
  flex-shrink: 0;
  width: 32px;
  height: 32px;
}

/* 展开时向左扩一圈透明热区，覆盖色点滑出区域 */
.login-toolbar__palette-hit.is-expanded::before {
  content: '';
  position: absolute;
  top: -10px;
  bottom: -10px;
  right: 0;
  left: calc(-1 * (var(--palette-rail-width) + 4px));
  z-index: 0;
}

.login-toolbar__palette-zone {
  position: relative;
  z-index: 1;
  width: 32px;
  height: 32px;
}

.login-toolbar__palette-rail {
  position: absolute;
  right: calc(100% + 4px);
  top: 50%;
  z-index: 1;
  width: var(--palette-rail-width);
  max-width: 0;
  overflow: hidden;
  transform: translateY(-50%);
  transition: max-width 0.32s var(--mtr-ease);
  pointer-events: none;
}

.login-toolbar__palette-rail.is-expanded {
  max-width: var(--palette-rail-width);
  pointer-events: auto;
}

.login-toolbar__palettes {
  display: flex;
  align-items: center;
  justify-content: flex-end;
  gap: 8px;
  width: var(--palette-rail-width);
  padding: 4px 0;
  white-space: nowrap;
}

.login-toolbar__palettes :deep(.el-tooltip__trigger) {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  line-height: 0;
}

.login-toolbar__dropdown-host {
  display: inline-flex;
  align-items: center;
  line-height: 0;
}

.login-toolbar__btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 32px;
  height: 32px;
  padding: 0;
  border: none;
  border-radius: 50%;
  background-color: transparent;
  color: var(--mtr-text-primary);
  cursor: pointer;
  transition:
    background-color var(--mtr-duration-fast) var(--mtr-ease),
    color var(--mtr-duration-fast) var(--mtr-ease);
}

.login-toolbar__btn:hover {
  background-color: var(--mtr-bg-container);
}

.login-toolbar__btn--palette {
  position: relative;
  z-index: 1;
}

.login-toolbar__btn--palette:hover {
  background-color: color-mix(in srgb, var(--mtr-brand-50) 80%, transparent);
}

.palette-dot {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
  width: 22px;
  height: 22px;
  padding: 0;
  border: none;
  border-radius: 50%;
  color: #fff;
  cursor: pointer;
  box-shadow: 0 0 0 1px rgb(0 0 0 / 8%) inset;
  transition: box-shadow var(--mtr-duration-fast) var(--mtr-ease);
}

.palette-dot:hover {
  box-shadow:
    0 0 0 1px rgb(0 0 0 / 8%) inset,
    0 0 0 2px var(--mtr-fill-light),
    0 0 0 3px rgb(0 0 0 / 12%);
}

.palette-dot.is-active {
  /* 选中态仅显示对号，不加外圈 */
  box-shadow: 0 0 0 1px rgb(0 0 0 / 8%) inset;
}

/* 下拉菜单项 */
.toolbar-item {
  display: inline-flex;
  align-items: center;
  gap: var(--mtr-space-2);
  min-width: 80px;
  color: var(--mtr-text-regular);
}

.toolbar-item__text {
  flex: 1;
}

.toolbar-item__dot {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background-color: transparent;
  flex-shrink: 0;
}

.toolbar-item.is-active {
  color: var(--mtr-brand-600);
  font-weight: 600;
}

.toolbar-item.is-active .toolbar-item__dot {
  background-color: var(--mtr-brand-500);
}

.toolbar-item__check {
  color: var(--mtr-brand-500);
}
</style>