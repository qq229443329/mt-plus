<template>
  <Teleport to="body">
    <div v-if="lockScreenStore.locked" class="lock-screen" role="dialog" :aria-label="t('component.lockScreen.dialogTitle')">
      <div class="lock-screen__backdrop" aria-hidden="true">
        <span class="lock-screen__grid" />
      </div>

      <!-- 图 2：时钟锁屏 -->
      <div v-if="!lockScreenStore.showUnlockForm" class="lock-screen__clock-view">
        <button type="button" class="lock-screen__unlock-trigger" @click="lockScreenStore.openUnlockForm()">
          <el-icon :size="22"><Unlock /></el-icon>
          <span>{{ t('component.lockScreen.clickUnlock') }}</span>
        </button>

        <div class="lock-screen__clock">
          <div class="lock-screen__clock-part">
            <span class="lock-screen__meridiem">{{ meridiem }}</span>
            <span class="lock-screen__digits">{{ hours }}</span>
          </div>
          <div class="lock-screen__clock-part">
            <span class="lock-screen__digits">{{ minutes }}</span>
          </div>
        </div>

        <p class="lock-screen__date">{{ dateLine }}</p>
      </div>

      <!-- 图 3：输入密码解锁 -->
      <div v-else class="lock-screen__form-view">
        <el-avatar :size="72" :src="avatar || undefined" class="lock-screen__avatar">
          {{ avatarText }}
        </el-avatar>
        <el-form ref="formRef" :model="form" :rules="rules" class="lock-screen__form" @submit.prevent="submitUnlock">
          <el-form-item prop="password">
            <el-input
              v-model="form.password"
              type="password"
              show-password
              :placeholder="t('component.lockScreen.passwordPlaceholder')"
              autocomplete="current-password"
              @input="unlockError = ''"
              @keyup.enter="submitUnlock"
            />
          </el-form-item>
          <p v-if="unlockError" class="lock-screen__error" role="alert">{{ unlockError }}</p>
          <el-button
            type="primary"
            native-type="button"
            class="lock-screen__enter"
            :loading="submitting"
            @click="submitUnlock"
          >
            {{ t('component.lockScreen.enterSystem') }}
          </el-button>
        </el-form>
        <div class="lock-screen__links">
          <button type="button" class="lock-screen__link" @click="goLogin">
            {{ t('component.lockScreen.backLogin') }}
          </button>
          <button type="button" class="lock-screen__link" @click="backToClock">
            {{ t('component.lockScreen.back') }}
          </button>
        </div>
        <div class="lock-screen__footer-time">
          <p class="lock-screen__time-line">{{ timeLine }}</p>
          <p class="lock-screen__date">{{ dateLine }}</p>
        </div>
      </div>
    </div>
  </Teleport>
</template>

<script setup>
import { useI18n } from 'vue-i18n'
import { computed, reactive, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { useNow } from '@vueuse/core'
import dayjs from 'dayjs'
import { Unlock } from '@element-plus/icons-vue'
import { ElMessage } from 'element-plus'
import { UnlockResult, useLockScreenStore } from '@/stores/lockScreen'
import { useUserStore } from '@/stores/user'
import { endSession } from '@/utils/endSession'
import { useTenantSettingsStore } from '@/stores/tenantSettings'

const { t } = useI18n()
const lockScreenStore = useLockScreenStore()
const tenantSettingsStore = useTenantSettingsStore()
const userStore = useUserStore()
const router = useRouter()

const now = useNow({ interval: 1000 })
const formRef = ref()
const submitting = ref(false)
/** 解锁失败文案（遮罩 z-index 高于 ElMessage，必须页内展示） */
const unlockError = ref('')
const form = reactive({ password: '' })

/** 锁屏层 z-index 为 4000，Message 需高于遮罩才可见 */
const LOCK_MESSAGE_Z_INDEX = 4100

const displayName = computed(() => userStore.nickname || userStore.username || 'U')
const avatar = computed(() => userStore.info?.avatar || '')
const avatarText = computed(() => displayName.value.slice(0, 1))

const hours = computed(() => dayjs(now.value).format('HH'))
const minutes = computed(() => dayjs(now.value).format('mm'))
const meridiem = computed(() => dayjs(now.value).format('A'))
const timeLine = computed(() => dayjs(now.value).format('HH:mm A'))
const dateLine = computed(() => dayjs(now.value).format('YYYY-MM-DD dddd'))

const rules = computed(() => ({
  password: [
    {
      required: true,
      message: t('component.lockScreen.passwordRequired'),
      trigger: ['blur', 'change']
    }
  ]
}))

watch(
  () => lockScreenStore.showUnlockForm,
  (open) => {
    if (open) {
      form.password = ''
      unlockError.value = ''
    }
  }
)

/**
 * 在锁屏遮罩上提示错误（页内 + ElMessage 双层，避免 Message 被 z-index:4000 挡住）
 */
function showUnlockError(text) {
  const msg = text || t('component.lockScreen.wrongPassword')
  unlockError.value = msg
  ElMessage.error({ message: msg, zIndex: LOCK_MESSAGE_Z_INDEX, duration: 4500, showClose: true })
}

/** 校验密码并进入系统 */
async function submitUnlock() {
  unlockError.value = ''
  const valid = await formRef.value?.validate().catch(() => false)
  if (!valid) {
    unlockError.value = t('component.lockScreen.passwordRequired')
    return
  }
  submitting.value = true
  try {
    const result = await lockScreenStore.attemptUnlock(userStore.userId, form.password)
    if (result === UnlockResult.LOCKED_OUT) {
      const msg = t('component.lockScreen.tooManyAttempts', { max: tenantSettingsStore.maxLockFailAttempts })
      showUnlockError(msg)
      await goLogin()
      return
    }
    if (result === UnlockResult.WRONG) {
      const left = lockScreenStore.unlockAttemptsRemaining
      const msg =
        left > 0
          ? t('component.lockScreen.wrongPasswordWithRemaining', { remaining: left })
          : t('component.lockScreen.wrongPassword')
      showUnlockError(msg)
      return
    }
    if (result === UnlockResult.NO_LOCK_STATE) {
      showUnlockError(t('component.lockScreen.lockStateInvalid'))
      return
    }
    form.password = ''
    unlockError.value = ''
    lockScreenStore.unlockSuccess()
  } finally {
    submitting.value = false
  }
}

function backToClock() {
  form.password = ''
  unlockError.value = ''
  lockScreenStore.backToClock()
}

/** 返回登录页并清理会话 */
async function goLogin() {
  await endSession({ router, callLogout: true, notify: false })
}
</script>

<style scoped lang="scss">
.lock-screen {
  position: fixed;
  inset: 0;
  z-index: 4000;
  display: flex;
  align-items: center;
  justify-content: center;
  background-color: var(--mtr-bg-page);
  color: var(--mtr-text-primary);
  transition: background-color var(--mtr-duration-base) var(--mtr-ease);
}

.lock-screen__backdrop {
  position: absolute;
  inset: 0;
  pointer-events: none;
  overflow: hidden;
  background-image: radial-gradient(
      58% 48% at 12% 6%,
      color-mix(in srgb, var(--mtr-brand-500) 18%, transparent) 0%,
      transparent 72%
    ),
    radial-gradient(52% 46% at 88% 94%, color-mix(in srgb, var(--mtr-brand-600) 16%, transparent) 0%, transparent 72%),
    linear-gradient(150deg, color-mix(in srgb, var(--mtr-brand-500) 7%, transparent), transparent 58%);
}

.lock-screen__grid {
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
  mask-image: radial-gradient(circle at 50% 42%, var(--mtr-brand-mask-ramp, #fff) 0%, transparent 82%);
}

.lock-screen__clock-view,
.lock-screen__form-view {
  position: relative;
  z-index: 1;
  display: flex;
  flex-direction: column;
  align-items: center;
  width: min(100%, 420px);
  padding: var(--mtr-space-6);
}

.lock-screen__unlock-trigger {
  display: inline-flex;
  flex-direction: column;
  align-items: center;
  gap: var(--mtr-space-2);
  margin-bottom: var(--mtr-space-10);
  padding: var(--mtr-space-2) var(--mtr-space-4);
  border: none;
  background: transparent;
  color: var(--mtr-text-secondary);
  font: var(--mtr-font-body);
  cursor: pointer;
  transition: color var(--mtr-duration-fast) var(--mtr-ease);
}

.lock-screen__unlock-trigger:hover {
  color: var(--mtr-brand-500);
}

.lock-screen__clock {
  display: flex;
  gap: var(--mtr-space-4);
  margin-bottom: var(--mtr-space-10);
}

.lock-screen__clock-part {
  position: relative;
  display: flex;
  align-items: center;
  justify-content: center;
  min-width: 120px;
  min-height: 120px;
  padding: var(--mtr-space-4);
  border-radius: var(--mtr-radius-lg);
  background-color: color-mix(in srgb, var(--mtr-brand-500) 8%, var(--mtr-bg-container));
  box-shadow: 0 4px 24px color-mix(in srgb, var(--mtr-brand-500) 12%, transparent);
}

.lock-screen__meridiem {
  position: absolute;
  top: var(--mtr-space-3);
  left: var(--mtr-space-3);
  font-size: var(--mtr-font-size-sm);
  font-weight: 600;
  color: var(--mtr-text-secondary);
}

.lock-screen__digits {
  font-size: 56px;
  font-weight: 700;
  line-height: 1;
  font-variant-numeric: tabular-nums;
  color: var(--mtr-text-primary);
}

.lock-screen__date {
  margin: 0;
  font-size: var(--mtr-font-size-lg);
  line-height: var(--mtr-line-height-relaxed);
  color: var(--mtr-text-regular);
}

.lock-screen__avatar {
  margin-bottom: var(--mtr-space-6);
  background-color: var(--mtr-brand-500);
  color: var(--mtr-bg-container);
  font-size: var(--mtr-font-size-xl);
}

.lock-screen__error {
  margin: 0 0 var(--mtr-space-3);
  padding: var(--mtr-space-2) var(--mtr-space-3);
  width: 100%;
  box-sizing: border-box;
  font-size: var(--mtr-font-size-sm);
  line-height: var(--mtr-line-height-relaxed);
  color: var(--mtr-danger, #dc2626);
  text-align: center;
  background-color: color-mix(in srgb, var(--mtr-danger, #dc2626) 8%, var(--mtr-bg-container));
  border-radius: var(--mtr-radius-md);
}

.lock-screen__form {
  width: 100%;
}

.lock-screen__enter {
  width: 100%;
}

.lock-screen__links {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: var(--mtr-space-4);
  margin-top: var(--mtr-space-8);
}

.lock-screen__link {
  border: none;
  background: transparent;
  font: var(--mtr-font-body);
  color: var(--mtr-text-secondary);
  cursor: pointer;
  padding: 0;
}

.lock-screen__link:hover {
  color: var(--mtr-brand-500);
}

.lock-screen__footer-time {
  margin-top: var(--mtr-space-12);
  text-align: center;
}

.lock-screen__time-line {
  margin: 0 0 var(--mtr-space-2);
  font-size: var(--mtr-font-size-lg);
  font-weight: 600;
  color: var(--mtr-text-primary);
}

.lock-screen__footer-time .lock-screen__date {
  font-size: var(--mtr-font-size-base);
}
</style>