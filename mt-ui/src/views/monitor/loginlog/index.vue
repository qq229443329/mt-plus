<template>
  <div class="page-container">
    <SearchBar dense :loading="loading" @query="handleQuery" @reset="handleReset">
      <el-form-item :label="t('field.username')">
        <el-input v-model="query.username" maxlength="30" clearable :placeholder="t('placeholder.username')" />
      </el-form-item>
      <el-form-item :label="t('field.loginIp')">
        <el-input v-model="query.ipaddr" maxlength="50" clearable :placeholder="t('placeholder.loginIp')" />
      </el-form-item>
      <el-form-item :label="t('field.result')">
        <el-select v-model="query.status" clearable :placeholder="t('field.result')">
          <el-option :label="t('status.success')" value="0" />
          <el-option :label="t('status.fail')" value="1" />
        </el-select>
      </el-form-item>
      <el-form-item>
        <el-date-picker
          v-model="timeRange"
          type="daterange"
          format="YYYY-MM-DD"
          value-format="YYYY-MM-DD"
          :range-separator="t('common.dateRange.separator')"
          :start-placeholder="t('common.dateRange.start')"
          :end-placeholder="t('common.dateRange.end')"
          :disabled-date="logDisabledDate"
          @change="handleTimeChange"
        />
      </el-form-item>
    </SearchBar>

    <section class="mtr-card">
      <TableToolbar :title="t('monitor.loginlog.title')" :subtitle="t('common.pagination.total', { total: total })" :loading="loading" @refresh="handleRefresh">
        <template #columns>
          <ColumnSetting v-model="visibleColumns" :columns="columns" :storage-key="columnStorageKey" />
        </template>
      </TableToolbar>

      <ErrorState v-if="loadError" :reason="loadError" @retry="loadList" />
      <template v-else>
        <el-table
          v-loading="loading"
          :element-loading-text="t('common.loadingText')"
          :data="list"
          row-key="infoId"
          :default-sort="{ prop: 'loginTime', order: 'descending' }"
          @sort-change="handleSortChange"
        >
          <el-table-column :label="t('field.index')" width="70" align="center">
            <template #default="{ $index }">{{ (query.pageNum - 1) * query.pageSize + $index + 1 }}</template>
          </el-table-column>
          <el-table-column prop="username" :label="t('field.username')" width="130">
            <template #default="{ row }">
              <span class="mono"><CellText :value="row.username" /></span>
            </template>
          </el-table-column>
          <el-table-column v-if="showTenantColumn" prop="tenantCode" :label="t('field.tenantCode')" width="110">
            <template #default="{ row }">
              <span class="mono"><CellText :value="row.tenantCode" /></span>
            </template>
          </el-table-column>
          <el-table-column v-if="isColumnVisible('ipaddr')" prop="ipaddr" :label="t('field.loginIp')" width="130">
            <template #default="{ row }">
              <span class="mono"><CellText :value="row.ipaddr" /></span>
            </template>
          </el-table-column>
          <el-table-column
            v-if="isColumnVisible('loginLocation')"
            prop="loginLocation"
            :label="t('field.loginLocation')"
            width="120"
            show-overflow-tooltip
          >
            <template #default="{ row }"><CellText :value="row.loginLocation" /></template>
          </el-table-column>
          <el-table-column v-if="isColumnVisible('browser')" prop="browser" :label="t('field.browser')" width="110" show-overflow-tooltip>
            <template #default="{ row }"><CellText :value="row.browser" /></template>
          </el-table-column>
          <el-table-column v-if="isColumnVisible('os')" prop="os" :label="t('field.os')" width="110" show-overflow-tooltip>
            <template #default="{ row }"><CellText :value="row.os" /></template>
          </el-table-column>
          <el-table-column v-if="isColumnVisible('status')" prop="status" :label="t('field.result')" width="90" align="center">
            <template #default="{ row }">
              <el-tag size="small" :type="row.status === '0' ? 'success' : 'danger'">
                {{ row.status === '0' ? t('status.success') : t('status.fail') }}
              </el-tag>
            </template>
          </el-table-column>
          <el-table-column prop="msg" :label="t('field.msgInfo')" min-width="160" show-overflow-tooltip>
            <template #default="{ row }">
              <span v-if="row.status === '0'">{{ EMPTY_TEXT }}</span>
              <span v-else class="text-danger"><CellText :value="row.msg" /></span>
            </template>
          </el-table-column>
          <el-table-column
            v-if="isColumnVisible('loginTime')"
            prop="loginTime"
            :label="t('field.loginTime')"
            width="190"
            align="center"
            sortable="custom"
          >
            <template #default="{ row }">{{ formatDateTime(row.loginTime) }}</template>
          </el-table-column>
          <template #empty>
            <EmptyState :description="t('monitor.loginlog.empty')">
              <el-button link type="primary" @click="handleReset">{{ t('common.actions.resetCondition') }}</el-button>
            </EmptyState>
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
import dayjs from 'dayjs'
import SearchBar from '@/components/SearchBar.vue'
import TableToolbar from '@/components/TableToolbar.vue'
import TablePagination from '@/components/TablePagination.vue'
import EmptyState from '@/components/EmptyState.vue'
import CellText from '@/components/CellText.vue'
import ErrorState from '@/components/ErrorState.vue'
import ColumnSetting from '@/components/ColumnSetting.vue'
import { pageLoginLog } from '@/api/log'
import { useUserStore } from '@/stores/user'
import { EMPTY_TEXT, defaultLogRange, formatDateTime, logDisabledDate } from '@/utils/format'
import { readColumnSetting } from '@/utils/table'
import { notifySuccess, notifyWarning } from '@/utils/request'

const userStore = useUserStore()
const showTenantColumn = computed(() => userStore.isPlatformContext)


const query = reactive({
  username: '',
  ipaddr: '',
  status: '',
  pageNum: 1,
  pageSize: 10,
  orderBy: 'loginTime',
  orderDirection: 'desc'
})
const timeRange = ref(defaultLogRange())

const columnStorageKey = 'mtrb:table-cols:MonitorLoginLog'
const columns = [
  { key: 'username', label: t('field.username'), fixed: true },
  { key: 'ipaddr', label: t('field.loginIp') },
  { key: 'loginLocation', label: t('field.loginLocation') },
  { key: 'browser', label: t('field.browser') },
  { key: 'os', label: t('field.os') },
  { key: 'status', label: t('field.result') },
  { key: 'loginTime', label: t('field.loginTime') }
]
const visibleColumns = ref(readColumnSetting(columnStorageKey, columns))
/** 列是否可见（页面级判定：绑定当前 visibleColumns） */
const isColumnVisible = (key) => visibleColumns.value.includes(key)

const list = ref([])
const total = ref(0)
const loading = ref(false)
const loadError = ref('')
let firstLoaded = false
let unsubscribe = null

/** 时间跨度上限 90 天：超出立即纠正结束时间（F-52 规则 3） */
function handleTimeChange(value) {
  if (!Array.isArray(value) || value.length !== 2 || !value[0]) return
  const start = dayjs(value[0])
  const end = dayjs(value[1])
  if (end.diff(start, 'day') > 90) {
    timeRange.value = [value[0], start.add(90, 'day').format('YYYY-MM-DD HH:mm:ss')]
    notifyWarning(t('monitor.loginlog.spanLimit'))
  }
}

async function loadList() {
  loading.value = true
  loadError.value = ''
  try {
    const params = {
      pageNum: query.pageNum,
      pageSize: query.pageSize,
      orderBy: query.orderBy,
      orderDirection: query.orderDirection
    }
    if (query.username) params.username = query.username.trim()
    if (query.ipaddr) params.ipaddr = query.ipaddr.trim()
    if (query.status) params.status = query.status
    if (Array.isArray(timeRange.value) && timeRange.value[0]) {
      // daterange 只给日期，查询时补足时分秒（G5 第七轮）
      params.beginTime = `${timeRange.value[0]} 00:00:00`
      params.endTime = `${timeRange.value[1]} 23:59:59`
    }
    const data = await pageLoginLog(params, { pageLevel: !firstLoaded })
    list.value = Array.isArray(data?.list) ? data.list : []
    total.value = Number(data?.total || 0)
    firstLoaded = true
    if (list.value.length === 0 && query.pageNum > 1) {
      query.pageNum -= 1
      await loadList()
    }
  } catch (e) {
    loadError.value = e?.msg || t('error.network')
    list.value = []
    total.value = 0
  } finally {
    loading.value = false
  }
}

function handleQuery() {
  query.pageNum = 1
  loadList()
}

function handleReset() {
  query.username = ''
  query.ipaddr = ''
  query.status = ''
  query.pageNum = 1
  query.orderBy = 'loginTime'
  query.orderDirection = 'desc'
  timeRange.value = defaultLogRange()
  loadList()
}

function handleRefresh() {
  loadList().then(() => {
    if (!loadError.value) notifySuccess(t('common.messages.refreshSuccess'))
  })
}

function handleSortChange({ prop, order }) {
  if (prop && order) {
    query.orderBy = prop
    query.orderDirection = order === 'ascending' ? 'asc' : 'desc'
  } else {
    query.orderBy = 'loginTime'
    query.orderDirection = 'desc'
  }
  loadList()
}

onMounted(() => {
  loadList()
})

onBeforeUnmount(() => {
  if (unsubscribe) unsubscribe()
})
</script>
