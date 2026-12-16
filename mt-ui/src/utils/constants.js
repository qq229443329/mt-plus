/**
 * 全站常量（严格取自 ui-spec / api-contract，不自造枚举）
 * 文案走 i18n getter：页面照旧读 item.label / MAP[x].label，语言切换后自动更新（ui-spec §14）
 */
import { getActivePinia } from 'pinia'
import { t } from '@/locales'
import { useTenantSettingsStore } from '@/stores/tenantSettings'

/** 数据范围 5 类（permission-model §5.1） */
export const DATA_SCOPE_MAP = {
  get 1() { return t('status.dataScope.1') },
  get 2() { return t('status.dataScope.2') },
  get 3() { return t('status.dataScope.3') },
  get 4() { return t('status.dataScope.4') },
  get 5() { return t('status.dataScope.5') }
}

const scopeOption = (value) => ({
  value,
  get label() { return t(`status.dataScope.${value}`) },
  get desc() { return t(`status.dataScopeDesc.${value}`) }
})

export const DATA_SCOPE_OPTIONS = [scopeOption('1'), scopeOption('2'), scopeOption('3'), scopeOption('4'), scopeOption('5')]

/** 业务类型（操作日志，P-14） */
const bizType = (type, key) => ({ type, get label() { return t(`status.businessType.${key}`) } })

export const BUSINESS_TYPE_MAP = {
  0: bizType('info', 0),
  1: bizType('success', 1),
  2: bizType('primary', 2),
  3: bizType('danger', 3),
  4: bizType('warning', 4),
  5: bizType('info', 5),
  6: bizType('danger', 6)
}

export const BUSINESS_TYPE_OPTIONS = Object.keys(BUSINESS_TYPE_MAP).map((k) => ({
  value: k,
  label: BUSINESS_TYPE_MAP[k].label
}))

/** 启用/停用（0 启用 / 1 停用） */
export const STATUS_OPTIONS = [
  { value: '0', get label() { return t('status.enabled') } },
  { value: '1', get label() { return t('status.disabled') } }
]

/** 正常/停用（0 正常 / 1 停用） */
export const NORMAL_OPTIONS = [
  { value: '0', get label() { return t('status.normal') } },
  { value: '1', get label() { return t('status.disabled') } }
]

/** 性别（0 未知 / 1 男 / 2 女） */
export const GENDER_OPTIONS = [
  { value: '0', get label() { return t('status.gender.0') } },
  { value: '1', get label() { return t('status.gender.1') } },
  { value: '2', get label() { return t('status.gender.2') } }
]

/** 菜单类型（M 目录 / C 菜单 / F 按钮） */
export const MENU_TYPE_MAP = {
  M: { type: 'warning', get label() { return t('status.dir') } },
  C: { type: 'primary', get label() { return t('status.menu') } },
  F: { type: 'info', get label() { return t('status.button') } }
}

/** 显示/隐藏 */
export const VISIBLE_MAP = {
  0: { type: 'success', get label() { return t('status.show') } },
  1: { type: 'info', get label() { return t('status.hide') } }
}

/** 图标白名单（ui-spec §6.6，共 30+，未知图标一律回落 Menu） */
export const ICON_WHITELIST = [
  'Odometer',
  'House',
  'Setting',
  'Platform',
  'User',
  'UserFilled',
  'Menu',
  'OfficeBuilding',
  'Notebook',
  'Monitor',
  'Connection',
  'Document',
  'Tickets',
  'Avatar',
  'Grid',
  'Box',
  'Search',
  'Refresh',
  'Plus',
  'Edit',
  'Delete',
  'View',
  'Key',
  'Share',
  'Select',
  'Filter',
  'Tools',
  'Switch',
  'SwitchButton',
  'CircleClose',
  'CircleCheck',
  'Warning',
  'WarningFilled',
  'InfoFilled',
  'QuestionFilled',
  'Lock',
  'Fold',
  'Expand',
  'FullScreen',
  'ArrowDown',
  'Close',
  'CopyDocument',
  'Loading'
]

/** 租户参数白名单（api-contract T8，5 个，不可增删） */
const configItem = (base, i18nKey) => ({
  ...base,
  get label() { return t(`status.tenantConfig.${i18nKey}`) },
  get errorText() {
    return base.errorText === null ? '' : t('status.tenantConfigRange', { field: t(`status.tenantConfig.${i18nKey}`) })
  }
})

export const TENANT_CONFIG_ITEMS = [
  configItem({ key: 'session.timeout.seconds', type: 'number', min: 300, max: 86400, defaultValue: '1800' }, 'sessionTimeout'),
  configItem({ key: 'login.fail.max', type: 'number', min: 3, max: 10, defaultValue: '5' }, 'loginFailLock'),
  configItem({ key: 'login.lock.minutes', type: 'number', min: 1, max: 1440, defaultValue: '10' }, 'lockDuration'),
  configItem({ key: 'session.max.concurrent', type: 'number', min: 1, max: 20, defaultValue: '5' }, 'maxSession'),
  configItem({ key: 'captcha.enabled', type: 'switch', defaultValue: 'true', errorText: null }, 'captchaEnabled')
]

/**
 * 全部页面路径（ui-spec §2.1，16 个页面）
 * 用于守卫区分「路由不存在（404）」与「路由存在但未授权（403）」
 */
export const ALL_PAGE_PATHS = [
  '/login',
  '/dashboard',
  '/no-menu',
  '/403',
  '/system/tenant',
  '/system/user',
  '/system/role',
  '/system/menu',
  '/system/dept',
  '/system/dict',
  '/system/settings',
  '/system/oss',
  '/system/oss/config',
  '/monitor/session',
  '/monitor/loginlog',
  '/monitor/operlog',
  '/profile',
  '/demo/product'
]

/**
 * 页面级权限码兜底映射（ui-spec §2.1）
 * 用途：`/auth/routers` 的 RouterNode 未携带 perms 时，按组件路径补齐 meta.perms，
 * 使守卫的「页面级权限」判定可用（后端 `/auth/perms` 已返回 C+F 全部权限码）
 */
export const PAGE_PERMS = {
  'system/tenant/index': 'system:tenant:list',
  'system/user/index': 'system:user:list',
  'system/role/index': 'system:role:list',
  'system/menu/index': 'system:menu:list',
  'system/dept/index': 'system:dept:list',
  'system/dict/index': 'system:dict:list',
  'system/settings/index': 'system:settings:list',
  'system/oss/index': 'system:oss:list',
  'system/oss/config/index': 'system:oss:config:list',
  'monitor/session/index': 'monitor:session:list',
  'monitor/loginlog/index': 'monitor:loginlog:list',
  'monitor/operlog/index': 'monitor:operlog:list',
  'system/profile/index': 'system:profile:query',
  'demo/product/index': 'demo:product:list'
}

/**
 * 页面规范路由（ui-spec §2.1，组件 → 绝对路径）
 * 用途：后端在"父级 M 目录未授权、只下发子级 C 节点"时，`/auth/routers` 返回
 * **根级孤儿 C 节点**且其 `path` 为相对值（如 `user`、`product`），父级前缀丢失。
 * 此时用本表按 `component` 还原 ui-spec 规定的规范路径（如 `/system/user`），
 * 避免拼出 `/user` 这类错误 URL（会落到 404）。
 */
export const PAGE_PATHS = {
  'system/tenant/index': '/system/tenant',
  'system/user/index': '/system/user',
  'system/role/index': '/system/role',
  'system/menu/index': '/system/menu',
  'system/dept/index': '/system/dept',
  'system/dict/index': '/system/dict',
  'system/settings/index': '/system/settings',
  'system/oss/index': '/system/oss',
  'system/oss/config/index': '/system/oss/config',
  'monitor/session/index': '/monitor/session',
  'monitor/loginlog/index': '/monitor/loginlog',
  'monitor/operlog/index': '/monitor/operlog',
  'system/profile/index': '/profile',
  'demo/product/index': '/demo/product'
}

/** 登录页白名单（无需登录即可访问） */
export const WHITE_LIST = ['/login']

export const PAGE_SIZE_OPTIONS = [10, 20, 50, 100]
export const DEFAULT_PAGE_SIZE = 10

/** 系统标题（优先租户配置的名称，语言切换后 document.title 会随之更新） */
export function getSystemTitle() {
  if (getActivePinia()) {
    return useTenantSettingsStore().displayNameFull
  }
  return t('common.appName')
}
