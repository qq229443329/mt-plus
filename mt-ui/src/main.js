import { createApp } from 'vue'
import { createPinia } from 'pinia'
import piniaPluginPersistedstate from 'pinia-plugin-persistedstate'
import ElementPlus from 'element-plus'
import zhCn from 'element-plus/dist/locale/zh-cn.mjs'
import * as ElementPlusIconsVue from '@element-plus/icons-vue'
import 'element-plus/dist/index.css'
import 'element-plus/theme-chalk/dark/css-vars.css'
import 'nprogress/nprogress.css'
import '@/styles/index.scss'

import App from './App.vue'
import router from './router'
import hasPerm from '@/directives/hasPerm'
import { useThemeStore } from '@/stores/theme'
import { useLocaleStore } from '@/stores/locale'
import { i18n } from '@/locales'
import * as MtrIcons from '@/components/icons'
import { CUSTOM_ICON_NAMES } from '@/components/icons'

const app = createApp(App)
const pinia = createPinia()
pinia.use(piniaPluginPersistedstate)

app.use(pinia)
app.use(i18n)
app.use(router)
app.use(ElementPlus, { locale: zhCn, size: 'default' })

// 语言：挂载前把持久化 locale 应用到 vue-i18n / <html lang> / dayjs（Element Plus 走 ElConfigProvider）
useLocaleStore().init()

// 主题：挂载前先应用一次（data-theme/data-palette/dark class + 自定义主色），避免首屏闪烁
const themeStore = useThemeStore()
themeStore.apply()
themeStore.watchSystem()

// 图标：Element Plus 官方集 + 业务自定义 SVG 组件，全局注册供菜单/下拉按名称渲染
Object.entries(ElementPlusIconsVue).forEach(([name, component]) => {
  app.component(name, component)
})
CUSTOM_ICON_NAMES.forEach((name) => {
  app.component(name, MtrIcons[name])
})

// 按钮级权限指令（F-41，removeChild 实现）
app.directive('hasPerm', hasPerm)

app.mount('#app')
