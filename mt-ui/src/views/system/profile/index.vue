<template>
  <div class="page-container">
    <div class="profile">
      <!-- 左栏：个人信息卡（只读） -->
      <section class="mtr-card profile__side">
        <el-skeleton v-if="loading" :rows="6" animated />
        <template v-else>
          <div class="profile__head">
            <div
              class="profile__avatar-wrap"
              :class="{ 'profile__avatar-wrap--clickable': canEdit }"
              @click="openAvatarDialog"
            >
              <el-avatar :size="72" :src="info.avatar || undefined" class="profile__avatar">
                {{ avatarText }}
              </el-avatar>
              <div v-if="canEdit" class="profile__avatar-mask">
                <el-icon :size="22"><PictureRounded /></el-icon>
              </div>
            </div>
            <div class="profile__name">{{ info.nickname || info.username || '—' }}</div>
            <div class="profile__sub">{{ info.tenantName || '—' }}</div>
          </div>
          <el-divider />
          <el-descriptions :column="1" size="small">
            <el-descriptions-item :label="t('field.username')"><CellText :value="info.username" /></el-descriptions-item>
            <el-descriptions-item :label="t('field.tenant')">
              <CellText :value="info.tenantName" /><span v-if="info.tenantCode">（{{ info.tenantCode }}）</span>
            </el-descriptions-item>
            <el-descriptions-item :label="t('field.dept')"><CellText :value="info.deptName" /></el-descriptions-item>
            <el-descriptions-item :label="t('field.role')">
              <template v-if="displayRoleNames.length > 0">
                <el-tag v-for="name in displayRoleNames" :key="name" size="small" class="profile__role-tag">
                  {{ name }}
                </el-tag>
              </template>
              <span v-else>{{ EMPTY_TEXT }}</span>
            </el-descriptions-item>
          </el-descriptions>
          <el-divider />
          <el-descriptions :column="1" size="small">
            <el-descriptions-item :label="t('field.lastLoginIp')">
              <span class="mono"><CellText :value="info.loginIp" /></span>
            </el-descriptions-item>
            <el-descriptions-item :label="t('field.lastLoginTime')">{{ formatDateTime(info.loginTime) }}</el-descriptions-item>
          </el-descriptions>
        </template>
      </section>

      <!-- 右栏：Tabs -->
      <section class="mtr-card profile__main">
        <el-tabs v-model="activeTab">
          <!-- 基本资料 -->
          <el-tab-pane :label="t('profile.basicTab')" name="basic">
            <el-form
              ref="basicFormRef"
              :model="basicForm"
              :rules="basicRules"
              label-width="96px"
              class="profile__form"
              scroll-to-error
            >
              <el-form-item :label="t('field.username')">
                <span class="form-static-text"><CellText :value="info.username" /></span>
              </el-form-item>
              <el-form-item :label="t('field.tenant')">
                <span class="form-static-text">
                  <CellText :value="info.tenantName" /><span v-if="info.tenantCode">（{{ info.tenantCode }}）</span>
                </span>
              </el-form-item>
              <el-form-item :label="t('field.dept')">
                <span class="form-static-text"><CellText :value="info.deptName" /></span>
              </el-form-item>
              <el-form-item :label="t('field.role')">
                <span class="form-static-text">
                  <el-tag v-for="name in displayRoleNames" :key="name" size="small" class="profile__role-tag">
                    {{ name }}
                  </el-tag>
                  <span v-if="displayRoleNames.length === 0">{{ EMPTY_TEXT }}</span>
                </span>
              </el-form-item>
              <el-form-item :label="t('field.nickname')" prop="nickname">
                <el-input v-model="basicForm.nickname" maxlength="30" :disabled="!canEdit" />
              </el-form-item>
              <el-form-item :label="t('field.phone')" prop="phone">
                <el-input v-model="basicForm.phone" maxlength="20" :disabled="!canEdit" />
              </el-form-item>
              <el-form-item :label="t('field.email')" prop="email">
                <el-input v-model="basicForm.email" maxlength="50" :disabled="!canEdit" />
              </el-form-item>
              <el-form-item :label="t('field.gender')" prop="gender">
                <el-radio-group v-model="basicForm.gender" :disabled="!canEdit">
                  <el-radio v-for="item in GENDER_OPTIONS" :key="item.value" :value="item.value">
                    {{ item.label }}
                  </el-radio>
                </el-radio-group>
              </el-form-item>
              <el-form-item v-if="canEdit">
                <el-button :disabled="basicSubmitting" @click="resetBasic">{{ t('common.actions.reset') }}</el-button>
                <el-button type="primary" :loading="basicSubmitting" :disabled="basicSubmitting" @click="submitBasic">
                  {{ t('common.actions.save') }}
                </el-button>
              </el-form-item>
            </el-form>
          </el-tab-pane>

          <!-- 修改密码 -->
          <el-tab-pane :label="t('profile.passwordTab')" name="password">
            <el-form
              ref="pwdFormRef"
              :model="pwdForm"
              :rules="pwdRules"
              label-width="96px"
              class="profile__form"
              scroll-to-error
            >
              <el-form-item :label="t('field.oldPassword')" prop="oldPassword">
                <el-input v-model="pwdForm.oldPassword" type="password" show-password maxlength="20" />
              </el-form-item>
              <el-form-item :label="t('field.newPassword')" prop="newPassword">
                <el-input v-model="pwdForm.newPassword" type="password" show-password maxlength="20" />
              </el-form-item>
              <el-form-item :label="t('field.confirmNewPassword')" prop="confirmPassword">
                <el-input v-model="pwdForm.confirmPassword" type="password" show-password maxlength="20" />
              </el-form-item>
              <el-form-item>
                <el-button :disabled="pwdSubmitting" @click="resetPwd">{{ t('common.actions.reset') }}</el-button>
                <el-button type="primary" :loading="pwdSubmitting" :disabled="pwdSubmitting" @click="submitPwd">
                  {{ t('common.actions.save') }}
                </el-button>
              </el-form-item>
            </el-form>
          </el-tab-pane>
        </el-tabs>
      </section>
    </div>

    <ProfileAvatarCropDialog
      v-model="avatarDialogVisible"
      :avatar-url="info.avatar || ''"
      :nickname="basicForm.nickname"
      :phone="basicForm.phone"
      :email="basicForm.email"
      :gender="basicForm.gender"
      @success="onAvatarSaved"
    />
  </div>
</template>

<script setup>
import { useI18n } from 'vue-i18n'

const { t } = useI18n()

import { PictureRounded } from '@element-plus/icons-vue'
import CellText from '@/components/CellText.vue'
import ProfileAvatarCropDialog from '@/views/system/profile/ProfileAvatarCropDialog.vue'
import { computed, onMounted, reactive, ref } from 'vue'
import { useRoute } from 'vue-router'
import { getProfile, updateProfile, updatePassword } from '@/api/profile'
import { useUserStore } from '@/stores/user'
import { EMPTY_TEXT, formatDateTime } from '@/utils/format'
import { GENDER_OPTIONS } from '@/utils/constants'
import { PATTERN, requiredText, phoneValidator, emailValidator } from '@/utils/validate'
import { notifySuccess } from '@/utils/request'

const route = useRoute()
const userStore = useUserStore()

const loading = ref(false)
const info = ref({})
const activeTab = ref(route.query.tab === 'password' ? 'password' : 'basic')

const canEdit = computed(() => userStore.hasPerm('system:profile:edit'))
/** 角色名：优先 GET /profile，与 /auth/me 的 roleNames 互为兜底 */
const displayRoleNames = computed(() => {
  const fromProfile = info.value?.roleNames
  if (Array.isArray(fromProfile) && fromProfile.length > 0) return fromProfile
  return userStore.roleNames
})
const avatarDialogVisible = ref(false)

/**
 * 有编辑权限时打开头像裁剪弹框
 */
function openAvatarDialog() {
  if (!canEdit.value) return
  avatarDialogVisible.value = true
}

/**
 * 头像上传成功后刷新展示并同步顶栏
 */
function onAvatarSaved(url) {
  info.value = { ...info.value, avatar: url }
  userStore.patchInfo({ avatar: url })
}

const avatarText = computed(() => {
  const name = info.value.nickname || info.value.username || ''
  return name ? name.slice(0, 1) : 'U'
})

const basicFormRef = ref()
const basicSubmitting = ref(false)
const basicForm = reactive({ nickname: '', phone: '', email: '', gender: '0' })

const basicRules = {
  nickname: [
    { required: true, message: requiredText('nickname'), trigger: 'blur' },
    { min: 2, max: 30, message: t('validate.nicknameLength'), trigger: 'blur' }
  ],
  phone: [{ validator: phoneValidator, trigger: 'blur' }],
  email: [{ validator: emailValidator, trigger: 'blur' }]
}

const pwdFormRef = ref()
const pwdSubmitting = ref(false)
const pwdForm = reactive({ oldPassword: '', newPassword: '', confirmPassword: '' })

const pwdRules = {
  oldPassword: [{ required: true, message: requiredText('oldPassword'), trigger: 'blur' }],
  newPassword: [
    { required: true, message: requiredText('newPassword'), trigger: 'blur' },
    { pattern: PATTERN.password, message: t('validate.passwordPattern'), trigger: 'blur' },
    {
      validator: (rule, value, callback) => {
        if (value && value === pwdForm.oldPassword) return callback(new Error(t('profile.samePassword')))
        return callback()
      },
      trigger: 'blur'
    }
  ],
  confirmPassword: [
    { required: true, message: requiredText('confirmNewPassword'), trigger: 'blur' },
    {
      validator: (rule, value, callback) => {
        if (value !== pwdForm.newPassword) return callback(new Error(t('validate.passwordMismatch')))
        return callback()
      },
      trigger: 'blur'
    }
  ]
}

async function loadProfile() {
  loading.value = true
  try {
    const data = (await getProfile()) || {}
    info.value = data
    if (Array.isArray(data.roleNames) && data.roleNames.length > 0) {
      userStore.patchInfo({ roleNames: data.roleNames })
    }
    basicForm.nickname = data.nickname || ''
    basicForm.phone = data.phone || ''
    basicForm.email = data.email || ''
    basicForm.gender = String(data.gender ?? '0')
  } catch (e) {
    info.value = {}
  } finally {
    loading.value = false
  }
}

function resetBasic() {
  basicForm.nickname = info.value.nickname || ''
  basicForm.phone = info.value.phone || ''
  basicForm.email = info.value.email || ''
  basicForm.gender = String(info.value.gender ?? '0')
  basicFormRef.value?.clearValidate()
}

async function submitBasic() {
  const valid = await basicFormRef.value?.validate().catch(() => false)
  if (!valid) return
  basicSubmitting.value = true
  try {
    await updateProfile({
      nickname: basicForm.nickname.trim(),
      phone: basicForm.phone || null,
      email: basicForm.email || null,
      gender: basicForm.gender
    })
    notifySuccess(t('profile.basicSaved'))
    info.value = { ...info.value, ...basicForm }
    // 同步顶栏昵称显示
    userStore.patchInfo({ nickname: basicForm.nickname.trim() })
  } catch (e) {
    /* 统一处理 */
  } finally {
    basicSubmitting.value = false
  }
}

function resetPwd() {
  pwdForm.oldPassword = ''
  pwdForm.newPassword = ''
  pwdForm.confirmPassword = ''
  pwdFormRef.value?.clearValidate()
}

async function submitPwd() {
  const valid = await pwdFormRef.value?.validate().catch(() => false)
  if (!valid) return
  pwdSubmitting.value = true
  try {
    await updatePassword({
      oldPassword: pwdForm.oldPassword,
      newPassword: pwdForm.newPassword,
      confirmPassword: pwdForm.confirmPassword
    })
    // 当前会话保留、不跳登录页（F-16 规则 3）
    notifySuccess(t('profile.passwordSaved'))
    resetPwd()
  } catch (e) {
    /* 统一处理 */
  } finally {
    pwdSubmitting.value = false
  }
}

onMounted(loadProfile)
</script>

<style scoped lang="scss">
.profile {
  display: flex;
  gap: var(--mtr-space-4);
  align-items: flex-start;
  flex-wrap: wrap;
}

.profile__side {
  width: 320px;
  flex-shrink: 0;
}

.profile__main {
  flex: 1;
  min-width: 420px;
}

.profile__head {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: var(--mtr-space-1);
  padding: var(--mtr-space-2) 0;
}

.profile__avatar-wrap {
  position: relative;
  line-height: 0;
  border-radius: 50%;

  &--clickable {
    cursor: pointer;
  }
}

.profile__avatar-mask {
  position: absolute;
  inset: 0;
  display: flex;
  align-items: center;
  justify-content: center;
  border-radius: 50%;
  background: rgba(0, 0, 0, 0.45);
  color: var(--mtr-bg-container);
  opacity: 0;
  transition: opacity 0.2s ease;
  pointer-events: none;
}

.profile__avatar-wrap--clickable:hover .profile__avatar-mask {
  opacity: 1;
}

.profile__avatar {
  background-color: var(--mtr-brand-500);
  color: var(--mtr-bg-container);
  font-size: var(--mtr-font-size-num);
  font-weight: 600;
}

.profile__name {
  font: var(--mtr-font-h2);
  color: var(--mtr-text-primary);
  margin-top: var(--mtr-space-2);
}

.profile__sub {
  font: var(--mtr-font-sm);
  color: var(--mtr-text-secondary);
}

.profile__role-tag {
  margin-right: var(--mtr-space-1);
}

.profile__form {
  max-width: 520px;
  padding-top: var(--mtr-space-2);
}
</style>
