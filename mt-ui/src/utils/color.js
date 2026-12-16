/**
 * 主色阶推导与对比度工具（G5 主题系统，ui-spec §12）
 * 纯函数、无依赖：输入一个主色 HEX，输出完整品牌阶梯 + Element Plus 主色变量
 */

/** 取色器预置色板（用户快速选择常用主色） */
export const PREDEFINE_COLORS = ['#2563eb', '#0d9488', '#7c3aed', '#d97706', '#e11d48', '#475569', '#16a34a', '#dc2626']

/** 解析 #rgb / #rrggbb → {r,g,b}；非法返回 null */
export function parseHex(input) {
  if (typeof input !== 'string') return null
  let hex = input.trim().replace('#', '')
  if (hex.length === 3) hex = hex.split('').map((c) => c + c).join('')
  if (!/^[0-9a-fA-F]{6}$/.test(hex)) return null
  return {
    r: parseInt(hex.slice(0, 2), 16),
    g: parseInt(hex.slice(2, 4), 16),
    b: parseInt(hex.slice(4, 6), 16)
  }
}

function toHex({ r, g, b }) {
  const h = (v) => Math.max(0, Math.min(255, Math.round(v))).toString(16).padStart(2, '0')
  return `#${h(r)}${h(g)}${h(b)}`
}

/**
 * 线性混合：weight 为 a 的占比（0~1）
 * mix('#ffffff', base, 0.9) = 90% 白 + 10% 主色
 */
export function mix(a, b, weight) {
  const ca = parseHex(a)
  const cb = parseHex(b)
  if (!ca || !cb) return a
  const w = Math.max(0, Math.min(1, weight))
  return toHex({
    r: ca.r * w + cb.r * (1 - w),
    g: ca.g * w + cb.g * (1 - w),
    b: ca.b * w + cb.b * (1 - w)
  })
}

/** 相对亮度（WCAG 2.1） */
export function luminance(hex) {
  const c = parseHex(hex)
  if (!c) return 0
  const ch = (v) => {
    const s = v / 255
    return s <= 0.03928 ? s / 12.92 : Math.pow((s + 0.055) / 1.055, 2.4)
  }
  return 0.2126 * ch(c.r) + 0.7152 * ch(c.g) + 0.0722 * ch(c.b)
}

/** 对比度（1~21） */
export function contrastRatio(a, b) {
  const l1 = luminance(a)
  const l2 = luminance(b)
  const [hi, lo] = l1 >= l2 ? [l1, l2] : [l2, l1]
  return (hi + 0.05) / (lo + 0.05)
}

/**
 * 亮色模式可读性保护：主色与白底对比度 < min 时逐步压暗，直到达标
 * @returns {{ color: string, adjusted: boolean, contrast: number }}
 */
export function ensureContrastOnWhite(hex, min = 3) {
  let color = normalizeHex(hex)
  if (!color) return { color: hex, adjusted: false, contrast: 0 }
  let guard = 0
  while (contrastRatio(color, '#ffffff') < min && guard < 60) {
    color = mix('#000000', color, 0.08) // 每次压暗 8%
    guard += 1
  }
  return { color, adjusted: guard > 0, contrast: Number(contrastRatio(color, '#ffffff').toFixed(2)) }
}

/** 品牌色上的文字色（白/近黑二选一，取对比度更高者） */
export function onBrandText(hex) {
  const white = contrastRatio(hex, '#ffffff')
  const dark = contrastRatio(hex, '#111827')
  return white >= dark ? '#ffffff' : '#111827'
}

export function normalizeHex(input) {
  const c = parseHex(input)
  return c ? toHex(c) : ''
}

/**
 * 由主色推导完整阶梯（与 themes.scss 的 SCSS mix 规则一致：白/黑按比例混）
 * @param {string} base 主色 HEX
 * @param {object} opts { dark: boolean, minContrast: number }
 */
export function deriveBrand(base, opts = {}) {
  const dark = !!opts.dark
  const minContrast = opts.minContrast ?? 3
  const normalized = normalizeHex(base) || '#2563eb'
  // 亮色模式：先做可读性保护（压暗），暗色模式：与深底对比
  const guarded = dark ? { color: normalized, adjusted: false, contrast: contrastRatio(normalized, '#161a20') } : ensureContrastOnWhite(normalized, minContrast)
  const c = guarded.color

  if (dark) {
    const surface = '#161a20'
    return {
      base: c,
      input: normalized,
      adjusted: guarded.adjusted,
      contrast: Number(guarded.contrast.toFixed ? guarded.contrast.toFixed(2) : guarded.contrast),
      'mtr-brand-500': mix('#ffffff', c, 0.08),
      'mtr-brand-50': mix(surface, c, 0.88),
      'mtr-brand-200': mix(surface, c, 0.62),
      'mtr-brand-600': mix('#ffffff', c, 0.18),
      'mtr-brand-700': mix('#ffffff', c, 0.3),
      'el-color-primary': mix('#ffffff', c, 0.08),
      'el-color-primary-light-3': mix('#000000', c, 0.3),
      'el-color-primary-light-5': mix('#000000', c, 0.5),
      'el-color-primary-light-7': mix('#000000', c, 0.7),
      'el-color-primary-light-8': mix('#000000', c, 0.8),
      'el-color-primary-light-9': mix('#000000', c, 0.9),
      'el-color-primary-dark-2': mix('#ffffff', c, 0.2),
      'mtr-on-brand': '#ffffff'
    }
  }

  return {
    base: c,
    input: normalized,
    adjusted: guarded.adjusted,
    contrast: guarded.contrast,
    'mtr-brand-500': c,
    'mtr-brand-50': mix('#ffffff', c, 0.94),
    'mtr-brand-200': mix('#ffffff', c, 0.76),
    'mtr-brand-600': mix('#000000', c, 0.12),
    'mtr-brand-700': mix('#000000', c, 0.22),
    'el-color-primary': c,
    'el-color-primary-light-3': mix('#ffffff', c, 0.3),
    'el-color-primary-light-5': mix('#ffffff', c, 0.5),
    'el-color-primary-light-7': mix('#ffffff', c, 0.7),
    'el-color-primary-light-8': mix('#ffffff', c, 0.8),
    'el-color-primary-light-9': mix('#ffffff', c, 0.9),
    'el-color-primary-dark-2': mix('#000000', c, 0.2),
    'mtr-on-brand': onBrandText(c)
  }
}
