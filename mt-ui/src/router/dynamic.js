import { PAGE_PERMS, PAGE_PATHS } from '@/utils/constants'
import { i18n } from '@/locales'
import { MENU_TITLE_MAP } from '@/locales/menu'

/**
 * 后端菜单树 → vue-router 路由记录（F-40、ui-spec §2.2）
 * - `M`（目录）→ 父路由（无页面组件，redirect 到第一个子路由）
 * - `C`（菜单）→ 叶子路由（component 指向 views/{component}.vue）
 * - 组件解析用 import.meta.glob；查不到渲染 404 并 console.error，不白屏
 * 动态路由统一挂载到静态根路由 `Root`（component = Layout）下，保证布局只实例化一次
 */
const viewModules = import.meta.glob('../views/**/*.vue')

export const ROOT_ROUTE_NAME = 'Root'

/**
 * 路径归一化：去掉 query/hash、合并重复 '/'、去掉末尾 '/'（保留根 '/'）
 * 例：'/system/tenant/?a=1#x' → '/system/tenant'
 */
export function normalizeMenuPath(path) {
  if (!path) return ''
  let p = String(path).split('?')[0].split('#')[0]
  p = p.replace(/\/{2,}/g, '/')
  if (p.length > 1) p = p.replace(/\/+$/, '')
  return p || '/'
}

/**
 * 菜单标题翻译（ui-spec §14.9）
 * - 按**当前 locale** + 归一化后的完整路径查 `MENU_TITLE_MAP`
 * - 未命中（用户自建菜单 / 未收录路径）→ 回退 DB 原名
 * - 内部读取 `i18n.global.locale.value`（响应式）：在 computed/模板中调用即可随语言切换自动重算
 */
export function translateMenuTitle(fullPath, fallbackName) {
  const locale = i18n.global.locale.value
  const dict = MENU_TITLE_MAP[locale]
  const key = normalizeMenuPath(fullPath)
  return (dict && dict[key]) || fallbackName || ''
}

export function resolveViewComponent(component) {
  if (!component) return undefined
  const key = `../views/${component}.vue`
  const loader = viewModules[key]
  if (!loader) {
    console.error('[router] component not found: ' + component)
    return viewModules['../views/error/404.vue']
  }
  return loader
}

/** 拼接父子路径（父绝对路径 + 子相对路径） */
export function joinPath(parentPath, childPath) {
  const parent = parentPath || ''
  const child = childPath || ''
  if (!child) return parent || '/'
  if (child.startsWith('/')) return child
  if (!parent || parent === '/') return `/${child}`
  return `${parent.replace(/\/+$/, '')}/${child.replace(/^\/+/, '')}`
}

const usedNames = new Set()

function uniqueName(rawName, menuId) {
  let name = rawName || `Menu${menuId}`
  if (usedNames.has(name)) name = `${name}${menuId}`
  usedNames.add(name)
  return name
}

/**
 * 解析菜单节点的绝对路径（契约 api-contract §2 A5 规范表，dev P-43 定稿）
 * - 父节点已授权（正常嵌套）：`M` → 绝对（`/system`）；`C` → **相对段**（`user`）→ 与父路径拼接
 * - **父 M 未授权、子 C 授权**：该 `C` 作为孤儿根节点，`path` 为**绝对路径**（`/system/user`）→ 直接使用
 * 判定依据：**`path` 是否以 `/` 开头**（不看层级、不反推映射表）。
 * `PAGE_PATHS` 仅作为"旧后端仍下发相对段"的兜底，新契约下不会走到。
 */
export function resolveMenuPath(node, parentPath) {
  const raw = node?.path || ''
  if (raw.startsWith('/')) return raw
  if (!raw) return parentPath || '/'
  // 兜底：根级却给到相对段（旧后端行为）
  if (!parentPath) {
    const canonical = PAGE_PATHS[node?.component]
    if (canonical) return canonical
    return `/${raw}`
  }
  return joinPath(parentPath, raw)
}

/**
 * 菜单节点转路由。
 * <p>
 * 若<b>父节点已是页面 C 且也有 component</b>，其子 C 不能再嵌套：views 内无 {@code router-view}，
 * 否则「文件管理 → 配置管理」会点击无反应。此类子页面写入 {@code promotedOut}，以绝对 path 挂 Root。
 * 目录 M（无 component）下的 C 仍按原逻辑嵌套，不受影响。
 */
function toRoute(node, parentPath, promotedOut) {
  const children = Array.isArray(node.children) ? node.children : []
  const fullPath = resolveMenuPath(node, parentPath)
  const meta = {
    title: node.meta?.title || node.menuName || '',
    icon: node.meta?.icon || node.icon || '',
    hidden: node.meta?.hidden === true || node.visible === '1',
    orderNum: node.meta?.orderNum ?? node.orderNum ?? 0,
    menuId: node.menuId,
    perms: node.perms || PAGE_PERMS[node.component] || null,
    keepAlive: true
  }
  const route = {
    // 根级节点用解析后的绝对路径（孤儿 C 节点需还原 `/system/user` 这类规范路径）；
    // 嵌套节点保持相对 path（由 vue-router 与父路由拼接）
    path: parentPath ? node.path || '' : fullPath,
    name: uniqueName(node.name, node.menuId),
    meta
  }

  const dirChildren = []
  const nestedPageChildren = []
  for (const child of children) {
    // 仅「页面 C 下再挂页面 C」需要提升；目录 M 下的 C 仍走正常嵌套（无 router-view 的是叶子页面之间）
    if (node.component && child.component) {
      nestedPageChildren.push(child)
    } else {
      dirChildren.push(child)
    }
  }

  const childRoutes = dirChildren.map((child) => toRoute(child, fullPath, promotedOut))

  if (node.component && nestedPageChildren.length > 0) {
    for (const child of nestedPageChildren) {
      const childFull = normalizeMenuPath(resolveMenuPath(child, fullPath))
      const promoted = toRoute(child, '', promotedOut)
      promoted.path = childFull
      promotedOut.push(promoted)
    }
  }

  if (node.component) {
    route.component = resolveViewComponent(node.component)
  }
  if (childRoutes.length > 0) {
    route.children = childRoutes
    if (!node.component) route.redirect = childRoutes[0].path.startsWith('/') ? childRoutes[0].path : joinPath(fullPath, childRoutes[0].path)
  }
  return route
}

/** 菜单树 → 顶层路由记录数组（用于 router.addRoute(ROOT_ROUTE_NAME, record)） */
export function buildRoutes(menus) {
  usedNames.clear()
  if (!Array.isArray(menus) || menus.length === 0) return []
  const promoted = []
  const roots = menus.map((node) => toRoute(node, '', promoted))
  return roots.concat(promoted)
}

/** 菜单树展开为带绝对路径的扁平列表（侧边栏 / 面包屑 / 快捷入口使用） */
export function flattenMenus(menus, parentPath = '', parents = []) {
  const result = []
  if (!Array.isArray(menus)) return result
  menus.forEach((node) => {
    const fullPath = resolveMenuPath(node, parentPath)
    const item = {
      menuId: node.menuId,
      name: node.name,
      path: node.path,
      fullPath,
      title: node.meta?.title || node.menuName || '',
      rawTitle: node.meta?.title || node.menuName || '',
      icon: node.meta?.icon || node.icon || '',
      hidden: node.meta?.hidden === true || node.visible === '1',
      orderNum: node.meta?.orderNum ?? node.orderNum ?? 0,
      isLeaf: !!node.component,
      children: Array.isArray(node.children) ? node.children : [],
      parents
    }
    result.push(item)
    if (item.children.length > 0) {
      result.push(...flattenMenus(item.children, fullPath, [...parents, item]))
    }
  })
  return result
}

/** 第一个有权限的 C 菜单路径（F-53 落地页） */
export function firstLeafPath(menus) {
  const flat = flattenMenus(menus)
  const leaf = flat.find((item) => item.isLeaf && !item.hidden)
  return leaf ? leaf.fullPath : ''
}
