/**
 * 菜单标题字典（i18n 第 4 轮，ui-spec §14.9）
 * 为什么用「菜单完整路径」而不是 menuId：菜单名存在 DB，每个租户一份副本（menuId 不同），
 * path 才是跨租户稳定的标识（M 节点 '/system' + C 节点 'tenant' → '/system/tenant'）。
 * 注意：这是**纯字典**，不塞进 vue-i18n 的 key（路径含 '/' 会带来转义问题）。
 * 未命中的路径（用户自建菜单）回退 DB 原名。
 */
export const MENU_TITLE_MAP = {
  'zh-CN': {
    '/system': '系统管理',
    '/system/tenant': '租户管理',
    '/system/user': '用户管理',
    '/system/role': '角色管理',
    '/system/menu': '菜单管理',
    '/system/dept': '部门管理',
    '/system/dict': '字典管理',
    '/system/settings': '系统设置',
    '/system/oss': '文件管理',
    '/system/oss/config': '存储配置',
    '/monitor': '系统监控',
    '/monitor/session': '在线会话',
    '/monitor/loginlog': '登录日志',
    '/monitor/operlog': '操作日志',
    '/demo': '接入示例',
    '/demo/product': '示例商品',
    '/profile': '个人中心'
  },
  en: {
    '/system': 'System',
    '/system/tenant': 'Tenants',
    '/system/user': 'Users',
    '/system/role': 'Roles',
    '/system/menu': 'Menus',
    '/system/dept': 'Departments',
    '/system/dict': 'Dictionaries',
    '/system/settings': 'System Settings',
    '/system/oss': 'Files',
    '/system/oss/config': 'Storage Config',
    '/monitor': 'Monitoring',
    '/monitor/session': 'Online Sessions',
    '/monitor/loginlog': 'Login Logs',
    '/monitor/operlog': 'Operation Logs',
    '/demo': 'Examples',
    '/demo/product': 'Demo Products',
    '/profile': 'Profile'
  },
  'zh-TW': {
    '/system': '系統管理',
    '/system/tenant': '租用戶管理',
    '/system/user': '使用者管理',
    '/system/role': '角色管理',
    '/system/menu': '選單管理',
    '/system/dept': '部門管理',
    '/system/dict': '字典管理',
    '/system/settings': '系統設定',
    '/system/oss': '檔案管理',
    '/system/oss/config': '儲存設定',
    '/monitor': '系統監控',
    '/monitor/session': '線上工作階段',
    '/monitor/loginlog': '登入日誌',
    '/monitor/operlog': '操作日誌',
    '/demo': '接入範例',
    '/demo/product': '範例商品',
    '/profile': '個人中心'
  }
}

/** 支持的菜单翻译语言（其余语言一律回退 DB 原名） */
export const MENU_LOCALES = Object.keys(MENU_TITLE_MAP)
