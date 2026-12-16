/**
 * 极简事件总线（跨组件联动，不引入额外依赖）
 * 用途：request.js 在 403 A0302 时提示「去切换租户」，由顶栏 TenantSwitcher 响应并展开下拉
 */
const handlers = new Map()

export function on(event, handler) {
  if (!handlers.has(event)) handlers.set(event, new Set())
  handlers.get(event).add(handler)
  return () => off(event, handler)
}

export function off(event, handler) {
  const set = handlers.get(event)
  if (!set) return
  set.delete(handler)
  if (set.size === 0) handlers.delete(event)
}

export function emit(event, payload) {
  const set = handlers.get(event)
  if (!set) return
  set.forEach((handler) => {
    try {
      handler(payload)
    } catch (e) {
      console.error('[bus] handler error', event, e)
    }
  })
}

export const BUS_EVENT = {
  /** 请求顶栏租户切换器展开（FE-1：A0302 引导切换租户） */
  OPEN_TENANT_SWITCHER: 'tenant-switcher:open'
}

export function requestTenantSwitcher() {
  emit(BUS_EVENT.OPEN_TENANT_SWITCHER)
}
