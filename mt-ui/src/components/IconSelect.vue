<template>
  <el-popover
    v-model:visible="panelVisible"
    trigger="click"
    placement="bottom-start"
    :width="560"
    popper-class="icon-select-popper"
    @show="onPanelShow"
  >
    <template #reference>
      <div
        class="icon-select__trigger"
        role="combobox"
        :aria-expanded="panelVisible"
        :aria-label="t('component.iconSelect')"
        tabindex="0"
        @keydown.enter.prevent="panelVisible = !panelVisible"
      >
        <span v-if="modelValue" class="icon-select__trigger-value">
          <el-icon :size="16"><component :is="modelValue" /></el-icon>
          <span class="icon-select__trigger-name">{{ modelValue }}</span>
        </span>
        <span v-else class="icon-select__trigger-placeholder">{{ t('component.iconSelect') }}</span>
        <span class="icon-select__trigger-suffix">
          <el-icon
            v-if="modelValue"
            class="icon-select__clear"
            :size="14"
            aria-label="clear"
            @click.stop="clearValue"
          >
            <CircleClose />
          </el-icon>
          <el-icon :size="14"><ArrowDown /></el-icon>
        </span>
      </div>
    </template>

    <div class="icon-select__panel">
      <el-tabs v-model="activeTab" class="icon-select__tabs">
        <el-tab-pane :label="t('component.iconSelectTab.system')" name="system" />
        <el-tab-pane :label="t('component.iconSelectTab.custom')" name="custom" />
      </el-tabs>
      <el-input
        v-model="keyword"
        class="icon-select__search"
        clearable
        :placeholder="t('component.iconSelectSearch')"
        :prefix-icon="Search"
      />
      <el-scrollbar max-height="320px">
        <div v-if="filteredIcons.length" class="icon-select__grid">
          <button
            v-for="name in filteredIcons"
            :key="name"
            type="button"
            class="icon-select__item"
            :class="{ 'is-active': name === modelValue }"
            :title="name"
            @click="selectIcon(name)"
          >
            <el-icon :size="24"><component :is="name" /></el-icon>
            <span class="icon-select__item-name">{{ name }}</span>
          </button>
        </div>
        <el-empty v-else class="icon-select__empty" :image-size="64" :description="t('component.emptyState')" />
      </el-scrollbar>
    </div>
  </el-popover>
</template>

<script setup>
import { computed, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import * as ElementPlusIconsVue from '@element-plus/icons-vue'
import { ArrowDown, CircleClose, Search } from '@element-plus/icons-vue'
import { CUSTOM_ICON_NAMES } from '@/components/icons'

const { t } = useI18n()

defineProps({
  modelValue: { type: String, default: '' }
})
const emit = defineEmits(['update:modelValue'])

/** Element Plus 官方图标名（按字母序，供「系统」页签展示） */
const SYSTEM_ICON_NAMES = Object.keys(ElementPlusIconsVue).sort()

const panelVisible = ref(false)
const activeTab = ref('system')
const keyword = ref('')

const currentIconNames = computed(() =>
  activeTab.value === 'custom' ? CUSTOM_ICON_NAMES : SYSTEM_ICON_NAMES
)

/**
 * 按关键字过滤当前页签下的图标名（不区分大小写）。
 */
const filteredIcons = computed(() => {
  const q = keyword.value.trim().toLowerCase()
  if (!q) return currentIconNames.value
  return currentIconNames.value.filter((name) => name.toLowerCase().includes(q))
})

/** 打开面板时清空搜索，便于重新浏览全量列表。 */
function onPanelShow() {
  keyword.value = ''
}

/** 切换页签时清空搜索关键字。 */
watch(activeTab, () => {
  keyword.value = ''
})

/**
 * 选中图标并关闭弹层。
 * @param {string} name 图标组件名
 */
function selectIcon(name) {
  emit('update:modelValue', name)
  panelVisible.value = false
}

/** 清空已选图标。 */
function clearValue() {
  emit('update:modelValue', '')
}
</script>

<style scoped lang="scss">
.icon-select__trigger {
  display: flex;
  align-items: center;
  justify-content: space-between;
  width: 100%;
  min-height: 32px;
  padding: 1px 11px;
  font-size: var(--el-font-size-base);
  line-height: 30px;
  color: var(--el-text-color-regular);
  cursor: pointer;
  background-color: var(--el-fill-color-blank);
  border: 1px solid var(--el-border-color);
  border-radius: var(--el-border-radius-base);
  box-sizing: border-box;
  transition: border-color 0.2s;

  &:hover {
    border-color: var(--el-border-color-hover);
  }
}

.icon-select__trigger-value {
  display: inline-flex;
  flex: 1;
  align-items: center;
  gap: var(--mtr-space-2);
  min-width: 0;
}

.icon-select__trigger-name {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.icon-select__trigger-placeholder {
  flex: 1;
  color: var(--el-text-color-placeholder);
}

.icon-select__trigger-suffix {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  flex-shrink: 0;
  color: var(--el-text-color-placeholder);
}

.icon-select__clear {
  cursor: pointer;

  &:hover {
    color: var(--el-text-color-secondary);
  }
}

.icon-select__tabs {
  :deep(.el-tabs__header) {
    margin-bottom: var(--mtr-space-3);
  }
}

.icon-select__search {
  margin-bottom: var(--mtr-space-3);
}

.icon-select__grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(88px, 1fr));
  gap: var(--mtr-space-2);
  padding: 2px 0 var(--mtr-space-2);
}

.icon-select__item {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: var(--mtr-space-2);
  padding: var(--mtr-space-3) var(--mtr-space-2);
  margin: 0;
  cursor: pointer;
  color: var(--mtr-text-secondary);
  background: transparent;
  border: 1px solid transparent;
  border-radius: var(--mtr-radius-md);
  transition:
    color 0.15s,
    background-color 0.15s,
    border-color 0.15s;

  &:hover {
    color: var(--mtr-brand-500);
    background-color: var(--mtr-brand-50);
    border-color: var(--mtr-border-lighter);
  }

  &.is-active {
    color: var(--mtr-brand-500);
    background-color: var(--mtr-brand-50);
    border-color: var(--mtr-brand-200);
  }
}

.icon-select__item-name {
  max-width: 100%;
  overflow: hidden;
  font-size: 12px;
  line-height: 1.2;
  text-align: center;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.icon-select__empty {
  padding: var(--mtr-space-6) 0;
}
</style>

<style lang="scss">
.icon-select-popper.el-popover {
  padding: var(--mtr-space-4);
}
</style>