<template>
  <el-config-provider :locale="localeStore.elementLocale" :size="'default'">
    <router-view />
  </el-config-provider>
</template>

<script setup>
import { onMounted, watch } from 'vue'
import { useAppStore } from '@/stores/app'
import { useLocaleStore } from '@/stores/locale'
import { useTenantSettingsStore } from '@/stores/tenantSettings'
import { useRouter } from 'vue-router'
import { applyDocumentTitle } from '@/router'

const appStore = useAppStore()
const localeStore = useLocaleStore()
const router = useRouter()
const tenantSettingsStore = useTenantSettingsStore()

// 紧凑模式（D-23）：启动时按 localStorage 恢复，并同步 html 类名
appStore.applyDensity()
watch(
  () => appStore.density,
  () => appStore.applyDensity()
)

// 语言切换后立即重算浏览器标签标题（侧边栏/面包屑由各自的 computed 自动跟随）
watch(
  () => localeStore.locale,
  () => applyDocumentTitle(router.currentRoute.value)
)

watch(
  () => [tenantSettingsStore.systemName, tenantSettingsStore.systemLogo],
  () => applyDocumentTitle(router.currentRoute.value)
)

onMounted(() => {
  appStore.applyDensity()
  // 语言：把持久化值同步到 vue-i18n / <html lang> / dayjs
  localeStore.init()
})
</script>
