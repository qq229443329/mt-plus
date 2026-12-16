/**
 * 表单校验规则与文案（ui-spec §3.0(6)、§14 国际化）
 * 文案全部走 i18n：RULES 用 getter 延迟求值，切换语言后校验提示自动跟随
 */
import { t, te } from '@/locales'

export const PATTERN = {
  tenantCode: /^[A-Za-z0-9_]{4,20}$/,
  username: /^[A-Za-z0-9_]{3,30}$/,
  roleKey: /^[a-z][a-z0-9_]{1,99}$/,
  perms: /^[a-z][a-z0-9]*:[a-z][a-z0-9]*:[a-zA-Z][a-zA-Z0-9]*$/,
  dictType: /^[a-z][a-z0-9_]*$/,
  httpUrl: /^https?:\/\/.+/i,
  phone: /^1[3-9]\d{9}$/,
  email: /^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}$/,
  password: /^(?=.*[A-Za-z])(?=.*\d)[A-Za-z\d\W_]{8,20}$/
}

/** 字段名支持 i18n key（field.xxx，推荐）或原始文本（旧调用兼容） */
function fieldLabel(field) {
  return te(`field.${field}`) ? t(`field.${field}`) : field
}

/** 必填文案（A0200 模板） */
export function requiredText(field) {
  return t('validate.required', { field: fieldLabel(field) })
}

/** Element Plus 必填规则（含 required: true，表单项显示红星） */
export function requiredRule(fieldLabelText, trigger = 'blur') {
  return { required: true, message: requiredText(fieldLabelText), trigger }
}

/**
 * 表单规则表：每个属性用 getter 延迟求值（模块加载时不冻结语言）
 * 用法不变：:rules="RULES.tenantCode"
 */
export const RULES = {
  get tenantCode() {
    return [
      { required: true, message: requiredText('tenantCode'), trigger: 'blur' },
      { pattern: PATTERN.tenantCode, message: t('validate.tenantCodePattern'), trigger: 'blur' }
    ]
  },
  get tenantName() {
    return [{ required: true, message: requiredText('tenantName'), trigger: 'blur' }]
  },
  get username() {
    return [
      { required: true, message: requiredText('username'), trigger: 'blur' },
      { pattern: PATTERN.username, message: t('validate.usernamePattern'), trigger: 'blur' }
    ]
  },
  get nickname() {
    return [
      { required: true, message: requiredText('nickname'), trigger: 'blur' },
      { min: 2, max: 30, message: t('validate.nicknameLength'), trigger: 'blur' }
    ]
  },
  get password() {
    return [
      { required: true, message: requiredText('password'), trigger: 'blur' },
      { pattern: PATTERN.password, message: t('validate.passwordPattern'), trigger: 'blur' }
    ]
  },
  get newPassword() {
    return [
      { required: true, message: requiredText('newPassword'), trigger: 'blur' },
      { pattern: PATTERN.password, message: t('validate.passwordPattern'), trigger: 'blur' }
    ]
  },
  get roleName() {
    return [{ required: true, message: requiredText('roleName'), trigger: 'blur' }]
  },
  get roleKey() {
    return [
      { required: true, message: requiredText('roleKey'), trigger: 'blur' },
      { pattern: PATTERN.roleKey, message: t('validate.roleKeyPattern'), trigger: 'blur' }
    ]
  },
  get menuName() {
    return [{ required: true, message: requiredText('menuName'), trigger: 'blur' }]
  },
  get deptName() {
    return [{ required: true, message: requiredText('deptName'), trigger: 'blur' }]
  },
  get captchaCode() {
    return [{ required: true, message: requiredText('captchaCode'), trigger: 'blur' }]
  },
  get orderNum() {
    return [{ required: true, message: t('validate.orderNumInteger'), trigger: 'blur' }]
  }
}

/** 手机号校验（可选字段） */
export function phoneValidator(rule, value, callback) {
  if (!value) return callback()
  if (!PATTERN.phone.test(value)) return callback(new Error(t('validate.phoneInvalid')))
  return callback()
}

/** 邮箱校验（可选字段） */
export function emailValidator(rule, value, callback) {
  if (!value) return callback()
  if (!PATTERN.email.test(value)) return callback(new Error(t('validate.emailInvalid')))
  return callback()
}

/** 两次密码一致性校验 */
export function confirmPasswordValidator(getPassword) {
  return (rule, value, callback) => {
    if (!value) return callback(new Error(requiredText('confirmPassword')))
    if (value !== getPassword()) return callback(new Error(t('validate.passwordMismatch')))
    return callback()
  }
}

/** 必填且以 http:// 或 https:// 开头 */
export function httpUrlRequired(field) {
  return [
    { required: true, message: requiredText(field), trigger: 'blur' },
    { pattern: PATTERN.httpUrl, message: t('validate.httpUrlPattern'), trigger: 'blur' }
  ]
}

/** 可选；有值则必须以 http(s):// 开头 */
export function httpUrlOptional(fieldLabelText) {
  return [
    {
      validator: (_rule, value, callback) => {
        if (value == null || String(value).trim() === '') {
          return callback()
        }
        if (!PATTERN.httpUrl.test(String(value).trim())) {
          return callback(new Error(t('validate.httpUrlPattern')))
        }
        return callback()
      },
      trigger: 'blur'
    }
  ]
}

/** 非负整数校验 */
export function nonNegativeIntValidator(rule, value, callback) {
  if (value === null || value === undefined || value === '') return callback()
  const n = Number(value)
  if (!Number.isInteger(n) || n < 0) return callback(new Error(t('validate.orderNumInteger')))
  return callback()
}
