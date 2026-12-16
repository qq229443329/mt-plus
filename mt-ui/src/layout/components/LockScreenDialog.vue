<template>
  <el-dialog
    :model-value="modelValue"
    :title="t('component.lockScreen.dialogTitle')"
    width="400px"
    class="lock-screen-dialog"
    append-to-body
    destroy-on-close
    @close="onClose"
  >
    <div class="lock-screen-dialog__body">
      <el-avatar :size="72" :src="avatar || undefined" class="lock-screen-dialog__avatar">
        {{ avatarText }}
      </el-avatar>
      <p class="lock-screen-dialog__name">{{ displayName }}</p>
      <el-form ref="formRef" :model="form" :rules="rules" @submit.prevent>
        <el-form-item prop="password">
          <el-input
            v-model="form.password"
            type="password"
            show-password
            :placeholder="t('component.lockScreen.passwordPlaceholder')"
            autocomplete="new-password"
            @keyup.enter="submit"
          />
        </el-form-item>
        <el-button type="primary" class="lock-screen-dialog__submit" :loading="submitting" @click="submit">
          {{ t('component.lockScreen.lock') }}
        </el-button>
      </el-form>
    </div>
  </el-dialog>
</template>

<script setup>
import { useI18n } from 'vue-i18n'
import { computed, reactive, ref, watch } from 'vue'
import { useUserStore } from '@/stores/user'
import { useLockScreenStore } from '@/stores/lockScreen'
import { notifyWarning } from '@/utils/request'

const props = defineProps({
  modelValue: { type: Boolean, default: false }
})
const emit = defineEmits(['update:modelValue'])

const { t } = useI18n()
const userStore = useUserStore()
const lockScreenStore = useLockScreenStore()

const formRef = ref()
const submitting = ref(false)
const form = reactive({ password: '' })

const displayName = computed(() => userStore.nickname || userStore.username || '—')
const avatar = computed(() => userStore.info?.avatar || '')
const avatarText = computed(() => (displayName.value ? displayName.value.slice(0, 1) : 'U'))

const rules = computed(() => ({
  password: [
    {
      required: true,
      message: t('component.lockScreen.passwordRequired'),
      trigger: 'blur'
    }
  ]
}))

watch(
  () => props.modelValue,
  (open) => {
    if (open) form.password = ''
  }
)

function onClose() {
  emit('update:modelValue', false)
}

/** 提交锁屏密码并进入锁屏页 */
async function submit() {
  const valid = await formRef.value?.validate().catch(() => false)
  if (!valid) return
  submitting.value = true
  try {
    const ok = await lockScreenStore.lock(userStore.userId, form.password)
    if (ok) {
      form.password = ''
      emit('update:modelValue', false)
    } else {
      notifyWarning(t('component.lockScreen.lockFailed'))
    }
  } finally {
    submitting.value = false
  }
}
</script>

<style scoped lang="scss">
.lock-screen-dialog__body {
  display: flex;
  flex-direction: column;
  align-items: center;
  padding: var(--mtr-space-2) 0 var(--mtr-space-4);
}

.lock-screen-dialog__avatar {
  background-color: var(--mtr-brand-500);
  color: var(--mtr-bg-container);
  font-size: var(--mtr-font-size-xl);
}

.lock-screen-dialog__name {
  margin: var(--mtr-space-3) 0 var(--mtr-space-5);
  font: var(--mtr-font-body);
  font-weight: 600;
  color: var(--mtr-text-primary);
}

.lock-screen-dialog__body :deep(.el-form) {
  width: 100%;
}

.lock-screen-dialog__submit {
  width: 100%;
  margin-top: var(--mtr-space-2);
}
</style>