<template>
  <div class="tenant-switcher">
    <el-select
      ref="selectRef"
      v-model="selected"
      :loading="loading || appStore.switchingTenant"
      :disabled="appStore.switchingTenant"
      filterable
      class="tenant-switcher__select"
      :placeholder="t('component.tenantSwitcher.placeholder')"
      @change="handleChange"
    >
      <el-option :value="0" :label="t('component.tenantSwitcher.platform')" />
      <el-option
        v-for="tenant in options"
        :key="tenant.tenantId"
        :value="tenant.tenantId"
        :label="`${tenant.tenantName}（${tenant.tenantCode}）`"
      />
    </el-select>
    <el-tag type="primary" size="small" class="tenant-switcher__tag">{{ currentLabel }}</el-tag>
    <el-button
      v-if="!userStore.isPlatformContext"
      link
      type="primary"
      size="small"
      @click="exitToPlatform"
    >
      {{ t('component.tenantSwitcher.exit') }}
    </el-button>
  </div>
</template>

<script setup>
import { useI18n } from 'vue-i18n'

const { t } = useI18n()

import { computed, nextTick, onBeforeUnmount, onMounted, ref } from 'vue'
import { tenantOptions } from '@/api/tenant'
import { useUserStore } from '@/stores/user'
import { useAppStore } from '@/stores/app'
import { useTenantSwitch } from '@/composables/useTenantSwitch'
import { BUS_EVENT, on } from '@/utils/bus'

const userStore = useUserStore()
const appStore = useAppStore()
const { switchTo } = useTenantSwitch()

const options = ref([])
const loading = ref(false)
const selected = ref(Number(userStore.currentTenantId) || 0)
const selectRef = ref()
let offOpen = null

/**
 * 响应 request.js 的 403 A0302 引导（FE-1）：展开租户下拉，让平台管理员直接切换
 */
function openSwitcher() {
  nextTick(() => {
    selectRef.value?.focus?.()
    selectRef.value?.toggleMenu?.()
  })
}

const currentLabel = computed(() =>
  userStore.isPlatformContext
    ? t('component.tenantSwitcher.platform')
    : `${userStore.currentTenantName}（${userStore.currentTenantCode}）`
)

async function loadOptions() {
  // 无 system:tenant:list 时直接不下拉：零权限账号（如 AC-23-3 的 a_min）访问 /dashboard
  // 不会因为切换器触发 403 提示轰炸
  if (!userStore.hasPerm('system:tenant:list')) {
    options.value = []
    return
  }
  loading.value = true
  try {
    const data = await tenantOptions()
    options.value = Array.isArray(data) ? data : []
  } catch (e) {
    options.value = []
  } finally {
    loading.value = false
  }
}

async function handleChange(value) {
  const previous = Number(userStore.currentTenantId) || 0
  if (value === previous) return
  const ok = await switchTo(value)
  if (!ok) {
    // 失败时选择器回退到原租户（§4.2）
    selected.value = previous
  } else {
    selected.value = Number(userStore.currentTenantId) || 0
  }
}

async function exitToPlatform() {
  const ok = await switchTo(0)
  selected.value = ok ? Number(userStore.currentTenantId) || 0 : Number(userStore.currentTenantId) || 0
}

onMounted(() => {
  loadOptions()
  offOpen = on(BUS_EVENT.OPEN_TENANT_SWITCHER, openSwitcher)
})

onBeforeUnmount(() => {
  if (offOpen) offOpen()
})
</script>

<style scoped lang="scss">
.tenant-switcher {
  display: flex;
  align-items: center;
  gap: var(--mtr-space-2);
}

.tenant-switcher__select {
  width: 200px;
}

.tenant-switcher__tag {
  max-width: 200px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
</style>
