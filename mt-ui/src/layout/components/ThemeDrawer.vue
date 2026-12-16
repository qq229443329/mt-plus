<template>
  <el-drawer
    :model-value="modelValue"
    :title="t('component.themeDrawer.title')"
    direction="rtl"
    size="360px"
    class="theme-drawer"
    @update:model-value="(v) => emit('update:modelValue', v)"
  >
    <div class="theme-panel">
      <!-- 亮暗模式 -->
      <section class="theme-panel__section">
        <h4 class="theme-panel__title">{{ t('component.themeDrawer.mode') }}</h4>
        <el-radio-group
          :model-value="themeStore.mode"
          class="theme-panel__modes"
          @update:model-value="themeStore.setMode"
        >
          <el-radio-button v-for="m in THEME_MODES" :key="m.key" :value="m.key">
            {{ m.name }}
          </el-radio-button>
        </el-radio-group>
        <p class="theme-panel__hint">
          {{ t('component.themeDrawer.modeCurrent', { mode: themeStore.isDark ? t('component.themeMode.dark') : t('component.themeMode.light') }) }}
          <span v-if="themeStore.mode === 'system'">{{ t('component.themeDrawer.followSystem') }}</span>
        </p>
      </section>

      <!-- 预设配色 -->
      <section class="theme-panel__section">
        <h4 class="theme-panel__title">{{ t('component.themeDrawer.palette') }}</h4>
        <div class="theme-panel__palettes">
          <button
            v-for="p in palettes"
            :key="p.key"
            type="button"
            class="palette-card"
            :class="{ 'is-active': !themeStore.customBrand && themeStore.palette === p.key }"
            :aria-label="p.name"
            @click="themeStore.setPalette(p.key)"
          >
            <span class="palette-card__swatches">
              <i class="palette-card__chip" :style="{ backgroundColor: p.swatches[0] }" />
              <i class="palette-card__chip" :style="{ backgroundColor: p.swatches[1] }" />
              <i class="palette-card__chip" :style="{ backgroundColor: p.swatches[2] }" />
            </span>
            <span class="palette-card__name">{{ p.name }}</span>
            <el-icon v-if="!themeStore.customBrand && themeStore.palette === p.key" class="palette-card__check" :size="14">
              <Select />
            </el-icon>
          </button>
        </div>
      </section>

      <!-- 自定义主色 -->
      <section class="theme-panel__section">
        <h4 class="theme-panel__title">{{ t('component.themeDrawer.custom') }}</h4>
        <div class="theme-panel__custom">
          <el-color-picker
            :model-value="themeStore.customBrand || themeStore.activeBrand"
            :predefine="PREDEFINE_COLORS"
            color-format="hex"
            @update:model-value="onPickColor"
          />
          <el-input
            :model-value="themeStore.customBrand || themeStore.activeBrand"
            class="theme-panel__hex"
            maxlength="7"
            :placeholder="t('component.themeDrawer.hexPlaceholder')"
            @update:model-value="onInputColor"
          />
          <el-button :disabled="!themeStore.customBrand" @click="themeStore.resetBrand()">{{ t('component.themeDrawer.resetBrand') }}</el-button>
        </div>
        <el-alert
          v-if="themeStore.customBrand && themeStore.customContrast < 3"
          type="warning"
          :closable="false"
          show-icon
          class="theme-panel__alert"
          :title="t('component.themeDrawer.contrastWarn', { ratio: themeStore.customContrast, color: themeStore.customResolved })"
        />
        <p v-else class="theme-panel__hint">
          <template v-if="themeStore.customBrand">
            {{ t('component.themeDrawer.customOn', { color: themeStore.customResolved, ratio: themeStore.customContrast }) }}
          </template>
        </p>
      </section>
    </div>

    <template #footer>
      <el-button @click="themeStore.resetAll()">{{ t('component.themeDrawer.resetAll') }}</el-button>
      <el-button type="primary" @click="emit('update:modelValue', false)">{{ t('component.themeDrawer.done') }}</el-button>
    </template>
  </el-drawer>
</template>

<script setup>
import { useI18n } from 'vue-i18n'

const { t } = useI18n()

import { computed } from 'vue'
import { Select } from '@element-plus/icons-vue'
import { useThemeStore, PRESET_PALETTES, THEME_MODES } from '@/stores/theme'
import { deriveBrand, normalizeHex, PREDEFINE_COLORS } from '@/utils/color'

defineProps({
  modelValue: { type: Boolean, default: false }
})
const emit = defineEmits(['update:modelValue'])

const themeStore = useThemeStore()


/** 每个预设给 3 个色块（brand-50 / brand-200 / brand-500） */
const palettes = computed(() =>
  PRESET_PALETTES.map((p) => {
    const ladder = deriveBrand(p.brand, { dark: themeStore.isDark })
    return {
      ...p,
      swatches: [ladder['mtr-brand-50'], ladder['mtr-brand-200'], ladder['mtr-brand-500']]
    }
  })
)

function onPickColor(value) {
  if (!value) {
    themeStore.resetBrand()
    return
  }
  themeStore.setCustomBrand(value)
}

function onInputColor(value) {
  if (!value) return
  const hex = normalizeHex(value)
  if (hex) themeStore.setCustomBrand(hex)
}
</script>

<style scoped lang="scss">
.theme-panel {
  display: flex;
  flex-direction: column;
  gap: var(--mtr-space-6);
}

.theme-panel__section {
  display: flex;
  flex-direction: column;
  gap: var(--mtr-space-3);
}

.theme-panel__title {
  margin: 0;
  font-size: var(--mtr-font-size-body);
  font-weight: 600;
  color: var(--mtr-text-primary);
}

.theme-panel__hint {
  margin: 0;
  font: var(--mtr-font-sm);
  color: var(--mtr-text-secondary);
  line-height: 20px;
}

.theme-panel__modes {
  width: 100%;
}

.theme-panel__modes :deep(.el-radio-button) {
  flex: 1;
}

.theme-panel__modes :deep(.el-radio-button__inner) {
  width: 100%;
}

.theme-panel__palettes {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: var(--mtr-space-3);
}

.palette-card {
  position: relative;
  display: flex;
  flex-direction: column;
  gap: var(--mtr-space-2);
  padding: var(--mtr-space-3);
  border: var(--mtr-border-width) solid var(--mtr-border);
  border-radius: var(--mtr-radius-md);
  background-color: var(--mtr-bg-container);
  cursor: pointer;
  text-align: left;
  transition: border-color var(--mtr-duration-fast) var(--mtr-ease), box-shadow var(--mtr-duration-fast) var(--mtr-ease);
}

.palette-card:hover {
  border-color: var(--mtr-brand-200);
}

.palette-card.is-active {
  border-color: var(--mtr-brand-500);
  box-shadow: 0 0 0 1px var(--mtr-brand-500) inset;
}

.palette-card__swatches {
  display: flex;
  gap: var(--mtr-space-1);
}

.palette-card__chip {
  width: 20px;
  height: 20px;
  border-radius: var(--mtr-radius-sm);
  border: var(--mtr-border-width) solid var(--mtr-border-lighter);
}

.palette-card__name {
  font-size: var(--mtr-font-size-sm);
  color: var(--mtr-text-regular);
}

.palette-card.is-active .palette-card__name {
  color: var(--mtr-brand-600);
  font-weight: 600;
}

.palette-card__check {
  position: absolute;
  top: var(--mtr-space-2);
  right: var(--mtr-space-2);
  color: var(--mtr-brand-500);
}

.theme-panel__custom {
  display: flex;
  align-items: center;
  gap: var(--mtr-space-2);
}

.theme-panel__hex {
  width: 110px;
}

.theme-panel__alert {
  margin-top: var(--mtr-space-1);
}
</style>
