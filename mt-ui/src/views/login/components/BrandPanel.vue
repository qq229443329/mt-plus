<template>
  <aside class="brand-panel" aria-hidden="false">
    <!-- 装饰层（纯 CSS：网格 / 光斑 / 同心圆） -->
    <div class="brand-panel__grid" aria-hidden="true" />
    <div class="brand-panel__glow brand-panel__glow--1" aria-hidden="true" />
    <div class="brand-panel__glow brand-panel__glow--2" aria-hidden="true" />
    <div class="brand-panel__glow brand-panel__glow--3" aria-hidden="true" />
    <div class="brand-panel__ring" aria-hidden="true" />

    <div class="brand-panel__content">
      <div class="brand-panel__brand">
        <span class="brand-panel__mark">
          <img
            v-if="tenantSettings.hasCustomLogo"
            :src="tenantSettings.systemLogo"
            :alt="brandProductName"
            class="brand-panel__logo-img"
          />
          <el-icon v-else :size="22"><Setting /></el-icon>
        </span>
        <span class="brand-panel__product">{{ brandProductName }}</span>
      </div>

      <h1 class="brand-panel__title">{{ t('login.brand.title') }}</h1>
      <p class="brand-panel__subtitle">{{ t('login.brand.subtitle') }}</p>

      <ul class="brand-panel__features">
        <li v-for="item in FEATURES" :key="item.text" class="brand-panel__feature">
          <el-icon :size="16"><component :is="item.icon" /></el-icon>
          <span>{{ item.text }}</span>
        </li>
      </ul>
    </div>
  </aside>
</template>

<script setup>
import { computed } from 'vue'
import { useI18n } from 'vue-i18n'
import { Setting, OfficeBuilding, Lock, DataLine } from '@element-plus/icons-vue'
import { useTenantSettingsStore } from '@/stores/tenantSettings'

const { t } = useI18n()
const tenantSettings = useTenantSettingsStore()

const brandProductName = computed(() => tenantSettings.systemName || t('login.brand.product'))

const FEATURES = computed(() => [
  { icon: OfficeBuilding, text: t('login.brand.feature1') },
  { icon: Lock, text: t('login.brand.feature2') },
  { icon: DataLine, text: t('login.brand.feature3') }
])
</script>

<style scoped lang="scss">
.brand-panel {
  position: relative;
  display: flex;
  align-items: center;
  overflow: hidden;
  color: var(--mtr-brand-text);
  /* 渐变底 + 一层遮罩，保证任意配色下白字对比度都达标 */
  background-image: linear-gradient(150deg, var(--mtr-brand-grad-from), var(--mtr-brand-grad-to)),
    linear-gradient(var(--mtr-brand-scrim), var(--mtr-brand-scrim));
  background-blend-mode: normal, multiply;
}

/* 1) 细网格：8%~10% 白，40px 一格 */
.brand-panel__grid {
  position: absolute;
  inset: 0;
  background-image: repeating-linear-gradient(
      to right,
      var(--mtr-brand-grid) 0,
      var(--mtr-brand-grid) 1px,
      transparent 1px,
      transparent 40px
    ),
    repeating-linear-gradient(
      to bottom,
      var(--mtr-brand-grid) 0,
      var(--mtr-brand-grid) 1px,
      transparent 1px,
      transparent 40px
    );
  mask-image: radial-gradient(circle at 30% 20%, var(--mtr-brand-mask-ramp) 0%, var(--mtr-brand-mask-fade) 78%);
  pointer-events: none;
}

/* 2) 光斑：3 个径向光晕，位置错落 */
.brand-panel__glow {
  position: absolute;
  border-radius: 50%;
  pointer-events: none;
  filter: blur(2px);
}

.brand-panel__glow--1 {
  width: 420px;
  height: 420px;
  top: -120px;
  right: -110px;
  background-image: radial-gradient(circle, var(--mtr-brand-glow) 0%, transparent 68%);
}

.brand-panel__glow--2 {
  width: 320px;
  height: 320px;
  bottom: -90px;
  left: -80px;
  background-image: radial-gradient(circle, var(--mtr-brand-glow-2) 0%, transparent 70%);
}

.brand-panel__glow--3 {
  width: 180px;
  height: 180px;
  top: 46%;
  left: 56%;
  background-image: radial-gradient(circle, var(--mtr-brand-glow-2) 0%, transparent 72%);
}

/* 3) 右下角同心圆环 */
.brand-panel__ring {
  position: absolute;
  right: -180px;
  bottom: -180px;
  width: 520px;
  height: 520px;
  border-radius: 50%;
  border: 1px solid var(--mtr-brand-ring);
  box-shadow: 0 0 0 40px var(--mtr-brand-ring), 0 0 0 120px var(--mtr-brand-glow-2);
  opacity: 0.7;
  pointer-events: none;
}

.brand-panel__content {
  position: relative;
  z-index: 1;
  width: 100%;
  max-width: 520px;
  margin: 0 auto;
  padding: 0 var(--mtr-space-10) 8vh;
}

.brand-panel__brand {
  display: flex;
  align-items: center;
  gap: var(--mtr-space-3);
  margin-bottom: var(--mtr-space-10);
}

.brand-panel__mark {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 40px;
  height: 40px;
  border-radius: var(--mtr-radius-lg);
  background-color: var(--mtr-on-brand-soft);
  border: 1px solid var(--mtr-brand-ring);
  color: var(--mtr-brand-text);
  flex-shrink: 0;
  overflow: hidden;
}

.brand-panel__logo-img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.brand-panel__product {
  font-size: 16px;
  font-weight: 600;
  letter-spacing: 0.2px;
  color: var(--mtr-brand-text-strong);
}

.brand-panel__title {
  margin: 0 0 var(--mtr-space-3);
  font-size: 30px;
  line-height: 40px;
  font-weight: 600;
  letter-spacing: 0.4px;
  color: var(--mtr-brand-text);
}

.brand-panel__subtitle {
  margin: 0 0 var(--mtr-space-8);
  font-size: 15px;
  line-height: 24px;
  color: var(--mtr-brand-text-soft);
}

.brand-panel__features {
  display: flex;
  flex-direction: column;
  gap: var(--mtr-space-4);
  margin: 0;
  padding: 0;
  list-style: none;
}

.brand-panel__feature {
  display: flex;
  align-items: center;
  gap: var(--mtr-space-3);
  font-size: 14px;
  line-height: 22px;
  color: var(--mtr-brand-text-strong);
}

.brand-panel__feature :deep(.el-icon) {
  flex-shrink: 0;
  opacity: 0.92;
}
</style>
