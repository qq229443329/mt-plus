<template>
  <div class="page-container">
    <SearchBar :loading="loading" @query="handleQuery" @reset="handleReset">
      <el-form-item :label="t('field.username')">
        <el-input v-model="query.username" maxlength="30" clearable :placeholder="t('placeholder.username')" />
      </el-form-item>
    </SearchBar>

    <section class="mtr-card">
      <TableToolbar :title="t('monitor.session.title')" :subtitle="t('monitor.session.subtitle', { total: total })" :loading="loading" @refresh="handleRefresh">
        <template #right>
          <el-switch
            v-model="autoRefresh"
            :active-text="t('monitor.session.autoRefresh')"
            :inactive-text="t('monitor.session.every30s')"
            class="session__auto"
            @change="handleAutoRefreshChange"
          />
          <el-icon v-if="silentLoading" :size="12" class="session__spinner"><Loading /></el-icon>
        </template>
      </TableToolbar>

      <el-alert
        v-if="truncated"
        type="warning"
        :closable="false"
        show-icon
        :title="t('monitor.session.scanLimit')"
        class="session__alert"
      />

      <ErrorState v-if="loadError" :reason="loadError" @retry="loadList" />
      <template v-else>
        <el-table v-loading="loading" :element-loading-text="t('common.loadingText')" :data="list" row-key="sessionKey">
          <el-table-column prop="sessionId" :label="t('field.sessionId')" width="140">
            <template #default="{ row }">
              <span class="mono"><CellText :value="row.sessionId" /></span>
            </template>
          </el-table-column>
          <el-table-column prop="username" :label="t('field.username')" width="140" />
          <el-table-column prop="nickname" :label="t('field.nickname')" min-width="120" show-overflow-tooltip />
          <el-table-column v-if="showTenantColumn" prop="tenantCode" :label="t('field.tenantCode')" width="110">
            <template #default="{ row }">
              <span class="mono"><CellText :value="row.tenantCode" /></span>
            </template>
          </el-table-column>
          <el-table-column prop="loginIp" :label="t('field.loginIp')" width="130">
            <template #default="{ row }">
              <span class="mono"><CellText :value="row.loginIp" /></span>
            </template>
          </el-table-column>
          <el-table-column prop="loginTime" :label="t('field.loginTime')" width="170" align="center">
            <template #default="{ row }">{{ formatDateTime(row.loginTime) }}</template>
          </el-table-column>
          <el-table-column prop="lastAccessTime" :label="t('field.lastAccess')" width="170" align="center">
            <template #default="{ row }">{{ formatDateTime(row.lastAccessTime) }}</template>
          </el-table-column>
          <el-table-column prop="expireSeconds" :label="t('field.expireIn')" width="110" align="right" header-align="right">
            <template #default="{ row }">
              <el-tag v-if="Number(row.expireSeconds) <= 0" size="small" type="info">{{ t('common.unit.expired') }}</el-tag>
              <span v-else>{{ formatExpireSeconds(row.expireSeconds) }}</span>
            </template>
          </el-table-column>
          <el-table-column :label="t('common.table.actions')" width="130" fixed="right" align="right">
            <template #default="{ row }">
              <!-- FE-3：sessionKey 为 null（当前用户无 monitor:session:forceLogout）时不渲染按钮 -->
              <TableActions v-if="row.sessionKey">
                <TableAction
                  v-if="isCurrentSession(row) && can('monitor:session:forceLogout')"
                  :label="t('monitor.session.forceLogout')"
                  icon="CircleClose"
                  danger
                  disabled
                  :tooltip="t('monitor.session.cannotLogoutSelf')"
                perm="monitor:session:forceLogout"
                />
                <TableAction
                  v-else-if="can('monitor:session:forceLogout')"
                  :label="t('monitor.session.forceLogout')"
                  icon="CircleClose"
                  danger
                  @click="doForceLogout(row)"
                perm="monitor:session:forceLogout"
                />
              </TableActions>
              <span v-else class="text-empty">—</span>
            </template>
          </el-table-column>
          <template #empty>
            <EmptyState :description="t('monitor.session.empty')" />
          </template>
        </el-table>

        <TablePagination
          :total="total"
          :page-num="query.pageNum"
          :page-size="query.pageSize"
          :disabled="loading"
          @update:page-num="query.pageNum = $event"
          @update:page-size="query.pageSize = $event"
          @change="loadList"
        />
      </template>
    </section>
  </div>
</template>

<script setup>
import { useI18n } from 'vue-i18n'

const { t } = useI18n()

import { computed, onBeforeUnmount, onMounted, reactive, ref } from 'vue'
import { ElMessageBox } from 'element-plus'
import { Loading } from '@element-plus/icons-vue'
import SearchBar from '@/components/SearchBar.vue'
import TableToolbar from '@/components/TableToolbar.vue'
import TableActions from '@/components/TableActions.vue'
import TableAction from '@/components/TableAction.vue'
import TablePagination from '@/components/TablePagination.vue'
import EmptyState from '@/components/EmptyState.vue'
import CellText from '@/components/CellText.vue'
import ErrorState from '@/components/ErrorState.vue'
import { pageSession, forceLogout } from '@/api/session'
import { useUserStore } from '@/stores/user'
import { EMPTY_TEXT, formatDateTime, formatExpireSeconds } from '@/utils/format'
import { notifySuccess } from '@/utils/request'

const userStore = useUserStore()

/** 权限判定（TableAction / 下拉项使用；v-hasPerm 只用于原生元素，见 ui-spec §7.1） */
const can = (code) => userStore.hasPerm(code)

const showTenantColumn = computed(() => userStore.isPlatformContext)

const query = reactive({ username: '', pageNum: 1, pageSize: 10 })
const list = ref([])
const total = ref(0)
const loading = ref(false)
const silentLoading = ref(false)
const loadError = ref('')
const truncated = ref(false)
const autoRefresh = ref(false)
let timer = null
let firstLoaded = false

async function loadList(silent = false) {
  if (silent) silentLoading.value = true
  else loading.value = true
  if (!silent) loadError.value = ''
  try {
    const params = { pageNum: query.pageNum, pageSize: query.pageSize }
    if (query.username) params.username = query.username.trim()
    const data = await pageSession(params, { pageLevel: !firstLoaded })
    list.value = Array.isArray(data?.list) ? data.list : []
    total.value = Number(data?.total || 0)
    truncated.value = data?.truncated === true
    firstLoaded = true
    if (!silent && list.value.length === 0 && query.pageNum > 1) {
      query.pageNum -= 1
      await loadList()
    }
  } catch (e) {
    if (!silent) {
      loadError.value = e?.msg || t('error.network')
      list.value = []
      total.value = 0
    }
  } finally {
    loading.value = false
    silentLoading.value = false
  }
}

function handleQuery() {
  query.pageNum = 1
  loadList()
}

function handleReset() {
  query.username = ''
  query.pageNum = 1
  loadList()
}

function handleRefresh() {
  loadList().then(() => {
    if (!loadError.value) notifySuccess(t('common.messages.refreshSuccess'))
  })
}

/** 自保护：当前登录会话不可下线（后端 A0202 兜底） */
function isCurrentSession(row) {
  return row?.current === true
}

async function doForceLogout(row) {
  if (isCurrentSession(row)) return
  // FE-3：sessionId 是脱敏值（12 位、**** 结尾），不可作为标识；无 sessionKey 直接返回
  if (!row.sessionKey) return
  try {
    await ElMessageBox.confirm(
      t('monitor.session.confirmLogout', { name: row.username }),
      t('common.messages.tip'),
      {
        type: 'warning',
        confirmButtonText: t('common.actions.confirm'),
        cancelButtonText: t('common.actions.cancel'),
        confirmButtonClass: 'el-button--danger'
      }
    )
  } catch (e) {
    return
  }
  try {
    await forceLogout(row.sessionKey)
    notifySuccess(t('monitor.session.loggedOut'))
    loadList()
  } catch (e) {
    /* 统一处理 */
  }
}

/** 自动刷新：每 30 秒静默请求（不显示遮罩，仅右上角转圈） */
function handleAutoRefreshChange(value) {
  if (timer) {
    clearInterval(timer)
    timer = null
  }
  if (value) {
    timer = setInterval(() => loadList(true), 30000)
  }
}

onMounted(() => {
  loadList()
})

onBeforeUnmount(() => {
  if (timer) clearInterval(timer)
  timer = null
})
</script>

<style scoped lang="scss">
.session__auto {
  margin-right: var(--mtr-space-2);
}

.session__spinner {
  color: var(--mtr-brand-500);
  animation: session-spin 1s linear infinite;
  margin-right: var(--mtr-space-2);
}

@keyframes session-spin {
  to {
    transform: rotate(360deg);
  }
}

.session__alert {
  margin-bottom: var(--mtr-space-3);
}
</style>
