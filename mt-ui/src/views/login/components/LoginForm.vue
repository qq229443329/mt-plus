<template>
  <section class="login-form">
    <header class="login-form__head">
      <h2 class="login-form__title">{{ t('login.title') }}</h2>
      <p class="login-form__subtitle">{{ t('login.subtitle') }}</p>
    </header>

    <el-alert
      v-if="errorText"
      class="login-form__alert"
      type="error"
      show-icon
      :closable="false"
      :title="errorText"
    />

    <el-form
      ref="formRef"
      :model="form"
      :rules="rules"
      label-position="top"
      class="login-form__form"
      @keyup.enter="handleLogin"
    >
      <el-form-item prop="tenantCode">
        <el-input
          ref="tenantCodeRef"
          v-model="form.tenantCode"
          class="login-form__input"
          maxlength="20"
          clearable
          :placeholder="t('login.placeholder.tenantCode')"
          :aria-label="t('field.tenantCode')"
        >
          <template #prefix>
            <el-icon><OfficeBuilding /></el-icon>
          </template>
        </el-input>
      </el-form-item>

      <el-form-item prop="username">
        <el-input
          ref="usernameRef"
          v-model="form.username"
          class="login-form__input"
          maxlength="30"
          clearable
          :placeholder="t('login.placeholder.username')"
          :aria-label="t('field.username')"
        >
          <template #prefix>
            <el-icon><User /></el-icon>
          </template>
        </el-input>
      </el-form-item>

      <el-form-item prop="password">
        <el-input
          ref="passwordRef"
          v-model="form.password"
          class="login-form__input"
          type="password"
          show-password
          maxlength="20"
          :placeholder="t('login.placeholder.password')"
          :aria-label="t('field.password')"
        >
          <template #prefix>
            <el-icon><Lock /></el-icon>
          </template>
        </el-input>
      </el-form-item>

      <el-form-item v-if="captcha.enabled" prop="captchaCode">
        <div class="login-form__captcha">
          <el-input
            ref="captchaRef"
            v-model="form.captchaCode"
            class="login-form__input login-form__captcha-input"
            maxlength="4"
            :placeholder="t('login.placeholder.captcha')"
            :aria-label="t('field.captchaCode')"
          >
            <template #prefix>
              <el-icon><Key /></el-icon>
            </template>
          </el-input>
          <div
            class="login-form__captcha-img"
            role="button"
            tabindex="0"
            :aria-label="t('login.captcha.aria')"
            @click="loadCaptcha"
            @keyup.enter="loadCaptcha"
          >
            <el-skeleton-item v-if="captcha.loading" variant="image" class="login-form__captcha-skeleton" />
            <img v-else-if="captcha.image" :src="captcha.image" :alt="t('login.captcha.alt')" class="login-form__captcha-image" />
            <span v-else class="login-form__captcha-fallback">{{ t('login.captcha.get') }}</span>
          </div>
        </div>
      </el-form-item>

      <div class="login-form__row">
        <el-checkbox v-model="rememberTenant">{{ t('login.remember') }}</el-checkbox>
        <el-button v-if="captcha.enabled" link type="primary" size="small" @click="loadCaptcha">
          {{ t('login.captcha.refresh') }}
        </el-button>
      </div>

      <el-button
        type="primary"
        class="login-form__submit"
        :loading="submitting"
        :disabled="submitting"
        @click="handleLogin"
      >
        {{ t('login.submit') }}
      </el-button>
    </el-form>

    <footer class="login-form__footer">
      <p class="login-form__copyright">{{ t('common.copyright') }}</p>
      <p class="login-form__tip">{{ t('login.tip') }}</p>
    </footer>
  </section>
</template>

<script setup>
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { useRoute, useRouter } from 'vue-router'
import { OfficeBuilding, User, Lock, Key } from '@element-plus/icons-vue'
import { getCaptcha } from '@/api/auth'
import { useUserStore } from '@/stores/user'
import { usePermissionStore } from '@/stores/permission'
import { useAppStore } from '@/stores/app'
import { getRememberedTenantCode, setRememberedTenantCode, takeLoginReason } from '@/utils/auth'
import { useLockScreenStore } from '@/stores/lockScreen'
import { useTenantSettingsStore } from '@/stores/tenantSettings'
import { clearLockScreenStorage } from '@/utils/lockScreen'
import { requiredText } from '@/utils/validate'

const { t } = useI18n()
const router = useRouter()
const route = useRoute()
const userStore = useUserStore()
const permissionStore = usePermissionStore()
const appStore = useAppStore()
const lockScreenStore = useLockScreenStore()
const tenantSettingsStore = useTenantSettingsStore()

const formRef = ref()
const tenantCodeRef = ref()
const usernameRef = ref()
const passwordRef = ref()
const captchaRef = ref()

const rememberTenant = ref(true)
const submitting = ref(false)
const errorText = ref('')

const form = reactive({
  tenantCode: getRememberedTenantCode() || '',
  username: '',
  password: '',
  captchaCode: ''
})

const captcha = reactive({
  enabled: true,
  key: '',
  image: '',
  loading: false
})

const rules = computed(() => ({
  tenantCode: [{ required: true, message: requiredText('tenantCode'), trigger: 'blur' }],
  username: [{ required: true, message: requiredText('username'), trigger: 'blur' }],
  password: [{ required: true, message: requiredText('password'), trigger: 'blur' }],
  captchaCode: captcha.enabled ? [{ required: true, message: requiredText('captchaCode'), trigger: 'blur' }] : []
}))

/** 验证码：进入页面立即获取；点击图片或文字链重新获取（F-09） */
async function loadCaptcha() {
  if (captcha.loading) return
  captcha.loading = true
  try {
    const data = await getCaptcha()
    captcha.enabled = data?.enabled !== false
    captcha.key = data?.captchaKey || ''
    captcha.image = data?.captchaImage || ''
  } catch (e) {
    // 不覆盖「被踢下线」等已由 takeLoginReason 写入的提示
    if (e?.code === 'LOCK_SCREEN') return
    if (!errorText.value) {
      errorText.value = e?.msg || t('error.serviceUnavailable')
    }
  } finally {
    captcha.loading = false
  }
}

function focusCaptcha() {
  if (captcha.enabled) captchaRef.value?.focus?.()
}

async function handleLogin() {
  if (submitting.value) return
  const valid = await formRef.value?.validate().catch(() => false)
  if (!valid) return

  errorText.value = ''
  submitting.value = true
  try {
    const payload = {
      tenantCode: form.tenantCode.trim(),
      username: form.username.trim(),
      password: form.password
    }
    if (captcha.enabled) {
      payload.captchaKey = captcha.key
      payload.captchaCode = form.captchaCode.trim()
    }
    await userStore.login(payload)
    await userStore.fetchMe()
    lockScreenStore.clearUiState()
    clearLockScreenStorage(userStore.userId)

    // 记住租户编码
    if (rememberTenant.value) setRememberedTenantCode(payload.tenantCode)
    else setRememberedTenantCode('')

    // 必须先拉权限码与路由再跳转（§4.1 关键约束 4）
    await userStore.fetchPerms()
    try {
      await tenantSettingsStore.loadForCurrentTenant()
    } catch (e) {
      console.warn('[login] load tenant settings skipped', e)
    }
    await permissionStore.generateRoutes(router)

    const landing = permissionStore.landingPath
    if (!landing) {
      await router.replace('/no-menu')
      return
    }
    const redirect = typeof route.query.redirect === 'string' ? route.query.redirect : ''
    await router.replace(redirect || landing)
    appStore.bumpViewVersion()
  } catch (e) {
    handleLoginError(e)
  } finally {
    submitting.value = false
  }
}

/** 登录失败统一停留本页，用卡片内 el-alert 展示（§4.1） */
function handleLoginError(error) {
  const code = error?.code || ''
  const msg = error?.msg || ''
  switch (code) {
    case 'A0234':
      errorText.value = msg || t('error.codes.A0234')
      form.captchaCode = ''
      loadCaptcha()
      focusCaptcha()
      break
    case 'A0233':
      errorText.value = msg || t('error.codes.A0233')
      form.password = ''
      form.captchaCode = ''
      if (captcha.enabled) {
        loadCaptcha()
        focusCaptcha()
      } else {
        passwordRef.value?.focus?.()
      }
      break
    case 'A0235':
      errorText.value = msg || t('error.codes.A0235')
      form.password = ''
      form.captchaCode = ''
      if (captcha.enabled) loadCaptcha()
      break
    case 'A0236':
    case 'A0303':
    case 'A0110':
    case 'A0100':
    case 'A0200':
      errorText.value = msg || t('error.busy')
      break
    default:
      errorText.value = msg || t('error.network')
  }
}

/** 按租户编码预拉登录页品牌 */
async function refreshBranding() {
  const code = form.tenantCode?.trim()
  if (!code) {
    tenantSettingsStore.clearBrandingOnly()
    return
  }
  await tenantSettingsStore.loadBrandingByCode(code)
}

watch(
  () => form.tenantCode,
  () => {
    refreshBranding()
  }
)

onMounted(() => {
  const reason = takeLoginReason()
  if (reason) errorText.value = reason
  loadCaptcha()
  refreshBranding()
  if (!form.tenantCode) tenantCodeRef.value?.focus?.()
  else usernameRef.value?.focus?.()
})
</script>

<style scoped lang="scss">
/* 平面表单（G5 登录页 v4）：不铺卡片，内容直接落在页面底色上 */
.login-form {
  width: 100%;
  max-width: 380px;
  padding: 0;
  background-color: transparent;
  border: none;
  border-radius: 0;
  box-shadow: none;
}

.login-form__head {
  margin-bottom: var(--mtr-space-6);
}

.login-form__title {
  margin: 0;
  font-size: 24px;
  line-height: 32px;
  font-weight: 600;
  color: var(--mtr-text-primary);
}

.login-form__subtitle {
  margin: var(--mtr-space-2) 0 0;
  font-size: 14px;
  line-height: 22px;
  color: var(--mtr-text-secondary);
}

.login-form__alert {
  margin-bottom: var(--mtr-space-4);
}

.login-form__form :deep(.el-form-item) {
  margin-bottom: var(--mtr-space-5);
}

/* 大号输入框：44px 高、圆角 md、14px 字；无卡片背景下靠 1px 描边 + 微阴影保证边界清晰 */
.login-form__input :deep(.el-input__wrapper) {
  height: 44px;
  border-radius: var(--mtr-radius-md);
  padding: 0 var(--mtr-space-3);
  background-color: var(--mtr-bg-container);
  box-shadow: 0 0 0 1px var(--mtr-border) inset, var(--mtr-shadow-sm);
}

.login-form__input :deep(.el-input__wrapper:hover) {
  box-shadow: 0 0 0 1px var(--mtr-text-placeholder) inset, var(--mtr-shadow-sm);
}

.login-form__input :deep(.el-input__wrapper.is-focus) {
  box-shadow: 0 0 0 1px var(--mtr-brand-500) inset;
}

.login-form__input :deep(.el-input__inner) {
  font-size: 14px;
}

.login-form__input :deep(.el-input__prefix) {
  color: var(--mtr-text-placeholder);
}

.login-form__captcha {
  display: flex;
  align-items: center;
  gap: var(--mtr-space-3);
  width: 100%;
}

.login-form__captcha-input {
  flex: 1;
  min-width: 0;
}

.login-form__captcha-img {
  width: 112px;
  height: 44px;
  display: flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
  border: var(--mtr-border-width) solid var(--mtr-border);
  border-radius: var(--mtr-radius-md);
  overflow: hidden;
  cursor: pointer;
  background-color: var(--mtr-fill-light);
}

.login-form__captcha-image {
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.login-form__captcha-skeleton {
  width: 100%;
  height: 100%;
}

.login-form__captcha-fallback {
  font: var(--mtr-font-xs);
  color: var(--mtr-text-secondary);
}

.login-form__row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: var(--mtr-space-5);
}

.login-form__submit {
  width: 100%;
  height: 44px;
  font-size: 15px;
  font-weight: 500;
}

.login-form__footer {
  margin-top: var(--mtr-space-8);
  text-align: center;
}

.login-form__copyright {
  margin: 0;
  font: var(--mtr-font-xs);
  color: var(--mtr-text-secondary);
}

.login-form__tip {
  margin: var(--mtr-space-1) 0 0;
  font: var(--mtr-font-xs);
  color: var(--mtr-text-placeholder);
}
</style>
