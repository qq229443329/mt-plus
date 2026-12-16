<template>
  <div class="login" :class="`login--${layout}`">
    <!-- center 模式的低透明度全屏装饰（复用品牌区渐变/网格/光斑，靠 color-mix 控淡） -->
    <div class="login__backdrop" aria-hidden="true">
      <span class="login__backdrop-grid" />
    </div>

    <BrandPanel class="login__brand" />

    <main class="login__main">
      <div class="login__stack">
        <!-- center 模式卡片上方的品牌标识 -->
        <div class="login__center-brand">
          <span class="login__center-mark">
            <img
              v-if="tenantSettings.hasCustomLogo"
              :src="tenantSettings.systemLogo"
              :alt="centerBrandName"
              class="login__center-logo-img"
            />
            <el-icon v-else :size="20"><Setting /></el-icon>
          </span>
          <span class="login__center-name">{{ centerBrandName }}</span>
        </div>
        <LoginForm />
      </div>
    </main>

    <LoginToolbar />
  </div>
</template>

<script setup>
import { computed } from 'vue'
import { useI18n } from 'vue-i18n'
import { Setting } from '@element-plus/icons-vue'
import { useThemeStore } from '@/stores/theme'
import { useTenantSettingsStore } from '@/stores/tenantSettings'
import BrandPanel from './components/BrandPanel.vue'
import LoginForm from './components/LoginForm.vue'
import LoginToolbar from './components/LoginToolbar.vue'

/**
 * 登录页（ui-spec §13）：只做布局编排，表单逻辑在 LoginForm.vue、品牌区在 BrandPanel.vue
 * 三种布局：left（表单居左）/ right（表单居右）/ center；< 1024px 统一降级为居中（隐藏品牌分栏）
 */
const { t } = useI18n()
const themeStore = useThemeStore()
const tenantSettings = useTenantSettingsStore()
const layout = computed(() => themeStore.loginLayout || 'left')
const centerBrandName = computed(() => tenantSettings.systemName || t('login.brand.product'))
</script>

<style scoped lang="scss">
.login {
  position: relative;
  display: flex;
  align-items: stretch;
  min-height: 100vh;
  background-color: var(--mtr-bg-page);
  transition: background-color var(--mtr-duration-base) var(--mtr-ease);
}

/* ===== center 模式的全屏装饰层（默认隐藏） ===== */
.login__backdrop {
  position: absolute;
  inset: 0;
  display: none;
  overflow: hidden;
  pointer-events: none;
  background-image: radial-gradient(
      58% 48% at 12% 6%,
      color-mix(in srgb, var(--mtr-brand-500) 18%, transparent) 0%,
      transparent 72%
    ),
    radial-gradient(52% 46% at 88% 94%, color-mix(in srgb, var(--mtr-brand-600) 16%, transparent) 0%, transparent 72%),
    linear-gradient(150deg, color-mix(in srgb, var(--mtr-brand-500) 7%, transparent), transparent 58%);
}

.login__backdrop-grid {
  position: absolute;
  inset: 0;
  background-image: repeating-linear-gradient(
      to right,
      color-mix(in srgb, var(--mtr-brand-500) 9%, transparent) 0,
      color-mix(in srgb, var(--mtr-brand-500) 9%, transparent) 1px,
      transparent 1px,
      transparent 48px
    ),
    repeating-linear-gradient(
      to bottom,
      color-mix(in srgb, var(--mtr-brand-500) 9%, transparent) 0,
      color-mix(in srgb, var(--mtr-brand-500) 9%, transparent) 1px,
      transparent 1px,
      transparent 48px
    );
  mask-image: radial-gradient(circle at 50% 42%, var(--mtr-brand-mask-ramp) 0%, var(--mtr-brand-mask-fade) 82%);
}

/* 品牌区 : 表单区 = 60% : 40%（严格按视口比例，不设 min()/max() 上限） */
.login__brand {
  flex: 0 0 60%;
  width: 60%;
  transition: width var(--mtr-duration-base) var(--mtr-ease), opacity var(--mtr-duration-base) var(--mtr-ease);
}

.login__main {
  position: relative;
  z-index: 1;
  flex: 1 1 40%;
  display: flex;
  align-items: center;
  justify-content: center;
  min-width: 0;
  padding: 40px var(--mtr-space-6);
}

.login__stack {
  display: flex;
  flex-direction: column;
  align-items: center;
  width: 100%;
  max-width: 400px;
}

/* center 模式：表单平面化后没有品牌色块做视觉锚点，故保留"极轻容器"（仅 1px 淡描边 + 无阴影） */
// .login--center :deep(.login-form) {
//   padding: 32px;
//   background-color: var(--mtr-bg-container);
//   border: var(--mtr-border-width) solid var(--mtr-border-lighter);
//   border-radius: var(--mtr-radius-xl);
// }

/* center 模式卡片上方的品牌标识（其余布局隐藏） */
.login__center-brand {
  display: none;
  flex-direction: column;
  align-items: center;
  gap: var(--mtr-space-3);
  margin-bottom: 24px;
}

.login__center-mark {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 36px;
  height: 36px;
  border-radius: var(--mtr-radius-md);
  background-color: var(--mtr-brand-500);
  color: var(--mtr-on-brand);
  box-shadow: var(--mtr-shadow-sm);
  overflow: hidden;
}

.login__center-logo-img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.login__center-name {
  font-size: 18px;
  line-height: 26px;
  font-weight: 600;
  color: var(--mtr-text-primary);
}

/* 居左：表单在左侧（品牌区在右） */
.login--left .login__brand {
  order: 2;
}

.login--left .login__main {
  order: 1;
}

/* 居右：默认 DOM 顺序，表单在右侧 */

/* 居中：隐藏品牌分栏，显示装饰层与卡片上方品牌标识 */
.login--center .login__brand {
  display: none;
}

.login--center .login__backdrop {
  display: block;
}

.login--center .login__center-brand {
  display: flex;
}

/* 窄屏降级：三种模式统一居中 */
@media (max-width: 1023px) {
  .login__brand {
    display: none;
  }

  .login__main {
    padding: var(--mtr-space-6);
  }

  .login__backdrop {
    display: block;
  }

  .login__center-brand {
    display: flex;
  }
}
</style>
