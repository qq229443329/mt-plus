import { fileURLToPath, URL } from 'node:url'
import { defineConfig, loadEnv } from 'vite'
import vue from '@vitejs/plugin-vue'

/**
 * Windows 文件监视稳定性兜底（2026-12-14）
 *
 * 问题：编辑器/写入工具保存 .scss 时采用「临时文件 + 原子重命名」。
 *   Vite 的 chokidar 会先监听到 `.<name>.<pid>.<uuid>.tmpdir/<name>.tmp`，
 *   立刻对该临时文件调用 fs.watch，而此刻文件仍被写锁占用 → 抛 EBUSY。
 *   chokidar 把该错误以 'error' 事件抛出，但 Vite 没有挂监听器 →
 *   变成 uncaughtException → **整个 dev server 进程退出** → 浏览器标签页失去 HMR 连接、
 *   刷新变成 ERR_CONNECTION_REFUSED，表现为「改代码浏览器就挂了」。
 *
 * 处置：
 *   1) 用轮询（usePolling）替代 fs.watch，绕开锁竞争；
 *   2) 显式忽略临时目录/临时文件与产物目录，从源头不监听；
 *   3) 兜底：捕获 EBUSY/EPERM 类的 watch 错误并忽略（其他异常照常打印并退出，
 *      避免掩盖真实问题）。
 */
process.on('uncaughtException', (err) => {
  const ignorable =
    err && (err.code === 'EBUSY' || err.code === 'EPERM' || err.code === 'ENOENT') && err.syscall === 'watch'
  if (ignorable) {
    // eslint-disable-next-line no-console
    console.warn('[vite] 忽略文件监视错误（Windows 锁竞争，不影响服务）：', err.code, err.path || '')
    return
  }
  // eslint-disable-next-line no-console
  console.error('[vite] 未捕获异常，进程退出：', err)
  process.exit(1)
})

// Vite 4 + Vue 3 管理端构建配置
// 后端：端口 8090，context-path /api；开发期由 devServer 代理，避免 CORS
export default defineConfig(({ mode }) => {
  const env = loadEnv(mode, process.cwd(), '')
  const proxyTarget = env.VITE_PROXY_TARGET || 'http://127.0.0.1:8090'

  return {
    base: env.VITE_PUBLIC_PATH || '/',
    plugins: [vue()],
    resolve: {
      alias: {
        '@': fileURLToPath(new URL('./src', import.meta.url))
      },
      extensions: ['.mjs', '.js', '.json', '.vue']
    },
    server: {
      host: '0.0.0.0',
      port: 5173,
      // 端口被占时直接报错，不要静默换到 5174 —— 否则已打开的浏览器标签页会连不上，
      // 表现为「页面打不开 / 一直转圈」，比明确报错难排查得多
      strictPort: true,
      open: false,
      watch: {
        // 轮询代替 fs.watch：规避 Windows 上「临时文件被锁 → EBUSY → dev server 退出」
        usePolling: true,
        interval: 300,
        binaryInterval: 500,
        // 不监听临时文件与产物目录
        ignored: [
          '**/.git/**',
          '**/node_modules/**',
          '**/dist/**',
          '**/*.tmpdir/**',
          '**/*.tmp',
          '**/.*.tmpdir/**',
          '**/.#*',
          '**/*~'
        ]
      },
      proxy: {
        '/api': {
          target: proxyTarget,
          changeOrigin: true
        }
      }
    },
    build: {
      outDir: 'dist',
      assetsDir: 'assets',
      sourcemap: false,
      chunkSizeWarningLimit: 2000,
      reportCompressedSize: true
    }
  }
})
