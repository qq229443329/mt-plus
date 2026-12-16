/**
 * 表格列设置持久化（§3.0(3)：localStorage 键 mtrb:table-cols:{routeName}）
 * 主键列不可关闭；至少保留 1 列；列定义支持 `defaultVisible: false`（默认隐藏，可在列设置里开启）
 */
export function readColumnSetting(storageKey, columns) {
  const all = columns.map((item) => item.key)
  if (!storageKey) return all
  const fixedKeys = columns.filter((item) => item.fixed).map((item) => item.key)
  const defaultKeys = columns.filter((item) => item.defaultVisible !== false).map((item) => item.key)
  try {
    const raw = localStorage.getItem(storageKey)
    if (!raw) return Array.from(new Set([...fixedKeys, ...defaultKeys]))
    const parsed = JSON.parse(raw)
    if (!Array.isArray(parsed) || parsed.length === 0) return Array.from(new Set([...fixedKeys, ...defaultKeys]))
    const filtered = parsed.filter((key) => all.includes(key))
    return Array.from(new Set([...fixedKeys, ...filtered]))
  } catch (e) {
    return Array.from(new Set([...fixedKeys, ...defaultKeys]))
  }
}

/** 表格列可见性判断 */
export function isColumnVisible(visibleColumns, key) {
  if (!Array.isArray(visibleColumns)) return true
  return visibleColumns.includes(key)
}
