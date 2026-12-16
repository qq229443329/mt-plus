<template>
  <div class="page-container">
    <section class="mtr-card settings">
      <TableToolbar :title="t('system.settings.title')" :subtitle="t('system.settings.subtitle')" :loading="loading" @refresh="load" />

      <ErrorState v-if="loadError" :reason="loadError" @retry="load" />
      <el-skeleton v-else-if="loading && !loaded" :rows="8" animated />
      <el-form
        v-else
        ref="formRef"
        :model="form"
        :rules="rules"
        label-width="120px"
        class="settings__form"
        scroll-to-error
      >
        <el-form-item :label="t('system.settings.systemName')" prop="systemName">
          <el-input
            v-model="form.systemName"
            maxlength="60"
            show-word-limit
            clearable
            :placeholder="t('system.settings.systemNamePh')"
            :disabled="!canEdit"
          />
          <p class="settings__hint">{{ t('system.settings.systemNameHint') }}</p>
        </el-form-item>

        <el-form-item :label="t('system.settings.systemLogo')" prop="systemLogo">
          <div class="settings__logo">
            <div v-if="logoPreview" class="settings__logo-preview">
              <img :src="logoPreview" :alt="t('system.settings.logoAlt')" />
            </div>
            <div v-else class="settings__logo-placeholder">
              <el-icon :size="28"><Picture /></el-icon>
            </div>
            <el-input
              v-model="form.systemLogo"
              clearable
              :placeholder="t('system.settings.logoUrlPh')"
              :disabled="!canEdit"
              class="settings__logo-input"
            />
            <el-upload
              v-if="canEdit"
              :show-file-list="false"
              accept="image/png,image/jpeg,image/gif,image/webp,image/svg+xml"
              :before-upload="handleLogoBeforeUpload"
            >
              <el-button>{{ t('system.settings.uploadLogo') }}</el-button>
            </el-upload>
          </div>
          <p class="settings__hint">{{ t('system.settings.logoHint') }}</p>
        </el-form-item>

        <el-form-item :label="t('system.settings.lockScreenEnabled')" prop="lockScreenEnabled">
          <el-switch v-model="form.lockScreenEnabled" :disabled="!canEdit" />
          <span class="settings__switch-text">{{ form.lockScreenEnabled ? t('status.enabled') : t('status.disabled') }}</span>
        </el-form-item>

        <el-form-item
          v-if="form.lockScreenEnabled"
          :label="t('system.settings.lockScreenFailMax')"
          prop="lockScreenFailMax"
        >
          <el-input-number v-model="form.lockScreenFailMax" :min="3" :max="10" :disabled="!canEdit" />
          <p class="settings__hint">{{ t('system.settings.lockFailHint', { def: defaultFailMax }) }}</p>
        </el-form-item>

        <el-form-item v-if="canEdit">
          <el-button :disabled="submitting" @click="resetForm">{{ t('common.actions.reset') }}</el-button>
          <el-button type="primary" :loading="submitting" :disabled="submitting" @click="submit">
            {{ t('common.actions.save') }}
          </el-button>
        </el-form-item>
      </el-form>
    </section>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { Picture } from '@element-plus/icons-vue'
import TableToolbar from '@/components/TableToolbar.vue'
import ErrorState from '@/components/ErrorState.vue'
import { useUserStore } from '@/stores/user'
import { useTenantSettingsStore } from '@/stores/tenantSettings'
import { notifySuccess } from '@/utils/request'

const { t } = useI18n()
const userStore = useUserStore()
const tenantSettingsStore = useTenantSettingsStore()

const LOGO_MAX_BYTES = 200 * 1024

const loading = ref(false)
const loadError = ref(null)
const loaded = ref(false)
const submitting = ref(false)
const formRef = ref(null)
const defaultFailMax = ref(5)

const form = reactive({
  systemName: '',
  systemLogo: '',
  lockScreenEnabled: true,
  lockScreenFailMax: 5
})

const canEdit = computed(() => userStore.hasPerm('system:settings:edit'))

const logoPreview = computed(() => form.systemLogo?.trim() || '')

const rules = computed(() => ({
  systemName: [{ max: 60, message: t('system.settings.nameMax'), trigger: 'blur' }],
  lockScreenFailMax: [
    {
      validator: (_rule, value, callback) => {
        if (!form.lockScreenEnabled) {
          callback()
          return
        }
        const n = Number(value)
        if (!Number.isInteger(n) || n < 3 || n > 10) {
          callback(new Error(t('system.settings.failMaxRange')))
          return
        }
        callback()
      },
      trigger: 'change'
    }
  ]
}))

/**
 * 从接口加载当前租户配置并填充表单
 */
async function load() {
  loading.value = true
  loadError.value = null
  try {
    const data = await tenantSettingsStore.loadForCurrentTenant()
    defaultFailMax.value = data?.defaultLockScreenFailMax ?? 5
    applyToForm(data)
    loaded.value = true
  } catch (e) {
    loadError.value = e?.message || t('error.loadFailed')
  } finally {
    loading.value = false
  }
}

function applyToForm(data) {
  form.systemName = data?.systemName || ''
  form.systemLogo = data?.systemLogo || ''
  form.lockScreenEnabled = data?.lockScreenEnabled !== false
  form.lockScreenFailMax = data?.lockScreenFailMax ?? defaultFailMax.value
}

function resetForm() {
  applyToForm({
    systemName: tenantSettingsStore.systemName,
    systemLogo: tenantSettingsStore.systemLogo,
    lockScreenEnabled: tenantSettingsStore.lockScreenEnabled,
    lockScreenFailMax: tenantSettingsStore.lockScreenFailMax
  })
  formRef.value?.clearValidate()
}

/**
 * 本地选图转 data URL 写入 Logo 字段（限制 200KB）
 */
function handleLogoBeforeUpload(file) {
  if (file.size > LOGO_MAX_BYTES) {
    return false
  }
  const reader = new FileReader()
  reader.onload = () => {
    form.systemLogo = typeof reader.result === 'string' ? reader.result : ''
  }
  reader.readAsDataURL(file)
  return false
}

async function submit() {
  try {
    await formRef.value?.validate()
  } catch (e) {
    return
  }
  submitting.value = true
  try {
    await tenantSettingsStore.save({
      systemName: form.systemName?.trim() ?? '',
      systemLogo: form.systemLogo?.trim() ?? '',
      lockScreenEnabled: !!form.lockScreenEnabled,
      lockScreenFailMax: form.lockScreenEnabled ? form.lockScreenFailMax : tenantSettingsStore.lockScreenFailMax
    })
    notifySuccess(t('common.messages.success'))
  } catch (e) {
    /* 统一处理 */
  } finally {
    submitting.value = false
  }
}

onMounted(() => {
  load()
})
</script>

<style scoped lang="scss">
.settings__form {
  max-width: 640px;
  padding: var(--mtr-space-4) var(--mtr-space-4) var(--mtr-space-2);
}

.settings__hint {
  margin: var(--mtr-space-1) 0 0;
  font-size: var(--mtr-font-size-xs);
  color: var(--mtr-text-secondary);
  line-height: 1.5;
}

.settings__logo {
  display: flex;
  flex-direction: column;
  gap: var(--mtr-space-2);
  width: 100%;
}

.settings__logo-preview,
.settings__logo-placeholder {
  width: 72px;
  height: 72px;
  border-radius: var(--mtr-radius-md);
  border: 1px solid var(--mtr-border-lighter);
  display: flex;
  align-items: center;
  justify-content: center;
  overflow: hidden;
  background: var(--mtr-bg-container);
}

.settings__logo-preview img {
  max-width: 100%;
  max-height: 100%;
  object-fit: contain;
}

.settings__logo-placeholder {
  color: var(--mtr-text-placeholder);
}

.settings__switch-text {
  margin-left: var(--mtr-space-2);
  font-size: var(--mtr-font-size-sm);
  color: var(--mtr-text-secondary);
}
</style>