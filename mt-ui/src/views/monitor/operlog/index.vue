<template>
  <div class="page-container">
    <SearchBar dense :loading="loading" @query="handleQuery" @reset="handleReset">
      <el-form-item :label="t('field.moduleTitle')">
        <el-input v-model="query.title" maxlength="50" clearable :placeholder="t('placeholder.moduleTitle')" />
      </el-form-item>
      <el-form-item :label="t('field.operName')">
        <el-input v-model="query.operName" maxlength="30" clearable :placeholder="t('placeholder.operName')" />
      </el-form-item>
      <el-form-item :label="t('field.businessType')">
        <el-select v-model="query.businessType" clearable :placeholder="t('field.businessType')">
          <el-option
            v-for="item in BUSINESS_TYPE_OPTIONS"
            :key="item.value"
            :label="item.label"
            :value="item.value"
          />
        </el-select>
      </el-form-item>
      <el-form-item v-show="!queryCollapsed" :label="t('field.operStatus')">
        <el-select v-model="query.status" clearable :placeholder="t('field.operStatus')">
          <el-option :label="t('status.normal')" value="0" />
          <el-option :label="t('monitor.operlog.abnormal')" value="1" />
        </el-select>
      </el-form-item>
      <el-form-item v-show="!queryCollapsed">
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
      <template #extra>
        <el-tooltip :content="queryCollapsed ? t('common.actions.expandMore') : t('common.actions.collapseFilters')" placement="top">
          <el-button link type="primary" @click="queryCollapsed = !queryCollapsed">
            {{ queryCollapsed ? t('common.actions.expand') : t('common.actions.collapse') }}
          </el-button>
        </el-tooltip>
      </template>
    </SearchBar>

    <section class="mtr-card">
      <TableToolbar :title="t('monitor.operlog.title')" :subtitle="t('common.pagination.total', { total: total })" :loading="loading" @refresh="handleRefresh">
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
          row-key="operId"
          :default-sort="{ prop: 'operTime', order: 'descending' }"
          @sort-change="handleSortChange"
        >
          <el-table-column :label="t('field.index')" width="70" align="center">
            <template #default="{ $index }">{{ (query.pageNum - 1) * query.pageSize + $index + 1 }}</template>
          </el-table-column>
          <el-table-column prop="title" :label="t('field.moduleTitle')" min-width="130" show-overflow-tooltip />
          <el-table-column
            v-if="isColumnVisible('businessType')"
            prop="businessType"
            :label="t('field.businessType')"
            width="120"
            align="center"
          >
            <template #default="{ row }">
              <el-tag size="small" :type="BUSINESS_TYPE_MAP[row.businessType]?.type || 'info'">
                {{ BUSINESS_TYPE_MAP[row.businessType]?.label || t('status.businessType.0') }}
              </el-tag>
            </template>
          </el-table-column>
          <el-table-column v-if="isColumnVisible('operName')" prop="operName" :label="t('field.operName')" width="100">
            <template #default="{ row }"><CellText :value="row.operName" /></template>
          </el-table-column>
          <el-table-column v-if="isColumnVisible('deptName')" prop="deptName" :label="t('field.dept')" width="110" show-overflow-tooltip>
            <template #default="{ row }"><CellText :value="row.deptName" /></template>
          </el-table-column>
          <el-table-column v-if="showTenantColumn" prop="tenantCode" :label="t('field.tenantCode')" width="110">
            <template #default="{ row }">
              <span class="mono"><CellText :value="row.tenantCode" /></span>
            </template>
          </el-table-column>
          <el-table-column
            v-if="isColumnVisible('requestMethod')"
            prop="requestMethod"
            :label="t('field.requestMethod')"
            width="100"
            align="center"
          >
            <template #default="{ row }">
              <span class="mono"><CellText :value="row.requestMethod" /></span>
            </template>
          </el-table-column>
          <el-table-column v-if="isColumnVisible('status')" prop="status" :label="t('field.operStatus')" width="90" align="center">
            <template #default="{ row }">
              <el-tag size="small" :type="row.status === '0' ? 'success' : 'danger'">
                {{ row.status === '0' ? t('status.normal') : t('monitor.operlog.abnormal') }}
              </el-tag>
            </template>
          </el-table-column>
          <el-table-column
            v-if="isColumnVisible('costTime')"
            prop="costTime"
            :label="t('field.costTime')"
            width="90"
            align="right"
            header-align="right"
            sortable="custom"
          >
            <template #default="{ row }">
              <span :class="{ 'text-warning': Number(row.costTime || 0) > 1000 }">{{ Number(row.costTime || 0) }} ms</span>
            </template>
          </el-table-column>
          <el-table-column
            v-if="isColumnVisible('operTime')"
            prop="operTime"
            :label="t('field.operTime')"
            width="190"
            align="center"
            sortable="custom"
          >
            <template #default="{ row }">{{ formatDateTime(row.operTime) }}</template>
          </el-table-column>
          <el-table-column :label="t('common.table.actions')" width="110" fixed="right" align="right">
            <template #default="{ row }">
              <TableActions>
                <TableAction :label="t('common.actions.detail')" icon="View" @click="openDetail(row)" />
              </TableActions>
            </template>
          </el-table-column>
          <template #empty>
            <EmptyState :description="t('monitor.operlog.empty')">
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

    <!-- 详情抽屉（P-14） -->
    <el-drawer v-model="detailVisible" :title="t('monitor.operlog.detailTitle')" size="720px" direction="rtl" :close-on-click-modal="false">
      <el-descriptions :column="2" border>
        <el-descriptions-item :label="t('field.moduleTitle')"><CellText :value="detail.title" /></el-descriptions-item>
        <el-descriptions-item :label="t('field.businessType')">
          <el-tag size="small" :type="BUSINESS_TYPE_MAP[detail.businessType]?.type || 'info'">
            {{ BUSINESS_TYPE_MAP[detail.businessType]?.label || t('status.businessType.0') }}
          </el-tag>
        </el-descriptions-item>
        <el-descriptions-item :label="t('field.operName')"><CellText :value="detail.operName" /></el-descriptions-item>
        <el-descriptions-item :label="t('field.dept')"><CellText :value="detail.deptName" /></el-descriptions-item>
        <el-descriptions-item :label="t('field.tenant')"><CellText :value="detail.tenantCode" /></el-descriptions-item>
        <el-descriptions-item :label="t('field.requestMethod')">
          <span class="mono"><CellText :value="detail.requestMethod" /></span>
        </el-descriptions-item>
        <el-descriptions-item :label="t('field.requestUrl')" :span="2">
          <span class="mono log__url"><CellText :value="detail.operUrl" /></span>
        </el-descriptions-item>
        <el-descriptions-item :label="t('field.operIp')"><CellText :value="detail.operIp" /></el-descriptions-item>
        <el-descriptions-item :label="t('field.operStatus')">
          <el-tag size="small" :type="detail.status === '0' ? 'success' : 'danger'">
            {{ detail.status === '0' ? t('status.normal') : t('monitor.operlog.abnormal') }}
          </el-tag>
        </el-descriptions-item>
        <el-descriptions-item :label="t('field.costTime')">{{ Number(detail.costTime || 0) }} ms</el-descriptions-item>
        <el-descriptions-item :label="t('field.operTime')">{{ formatDateTime(detail.operTime) }}</el-descriptions-item>
        <el-descriptions-item label="traceId" :span="2">
          <span class="mono"><CellText :value="detail.traceId" /></span>
          <el-button v-if="detail.traceId" link type="primary" size="small" @click="copyText(detail.traceId)">
            <el-icon><CopyDocument /></el-icon>
            <span>{{ t('monitor.operlog.copy') }}</span>
          </el-button>
        </el-descriptions-item>
      </el-descriptions>

      <h4 class="log__section-title">{{ t('monitor.operlog.requestParams') }}</h4>
      <el-input :model-value="prettyJson(detail.operParam)" type="textarea" readonly :rows="8" />

      <h4 class="log__section-title">{{ t('monitor.operlog.responseBody') }}</h4>
      <el-input :model-value="prettyJson(detail.jsonResult)" type="textarea" readonly :rows="8" />

      <template v-if="detail.status === '1'">
        <h4 class="log__section-title">{{ t('monitor.operlog.errorMsg') }}</h4>
        <el-alert type="error" :closable="false" show-icon :title="detail.errorMsg || t('monitor.operlog.unknownError')" />
      </template>

      <template #footer>
        <el-button @click="detailVisible = false">{{ t('common.actions.close') }}</el-button>
      </template>
    </el-drawer>
  </div>
</template>

<script setup>
import { useI18n } from 'vue-i18n'

const { t } = useI18n()

import { computed, onBeforeUnmount, onMounted, reactive, ref } from 'vue'
import dayjs from 'dayjs'
import { CopyDocument } from '@element-plus/icons-vue'
import SearchBar from '@/components/SearchBar.vue'
import TableToolbar from '@/components/TableToolbar.vue'
import TableActions from '@/components/TableActions.vue'
import TableAction from '@/components/TableAction.vue'
import TablePagination from '@/components/TablePagination.vue'
import EmptyState from '@/components/EmptyState.vue'
import CellText from '@/components/CellText.vue'
import ErrorState from '@/components/ErrorState.vue'
import ColumnSetting from '@/components/ColumnSetting.vue'
import { pageOperLog } from '@/api/log'
import { useUserStore } from '@/stores/user'
import {
  EMPTY_TEXT,
  defaultLogRange,
  formatDateTime,
  logDisabledDate,
  prettyJson
} from '@/utils/format'
import { BUSINESS_TYPE_MAP, BUSINESS_TYPE_OPTIONS } from '@/utils/constants'
import { readColumnSetting } from '@/utils/table'
import { notifySuccess, notifyWarning } from '@/utils/request'

const userStore = useUserStore()

/** 权限判定（TableAction / 下拉项使用；v-hasPerm 只用于原生元素，见 ui-spec §7.1） */
const can = (code) => userStore.hasPerm(code)

const showTenantColumn = computed(() => userStore.isPlatformContext)

const query = reactive({
  title: '',
  operName: '',
  businessType: '',
  status: '',
  pageNum: 1,
  pageSize: 10,
  orderBy: 'operTime',
  orderDirection: 'desc'
})
const timeRange = ref(defaultLogRange())
/** 条件较多（5 个）：默认只显示前 3 个，其余折叠（G5 第六轮，避免查询区两行） */
const queryCollapsed = ref(true)

const columnStorageKey = 'mtrb:table-cols:MonitorOperLog'
const columns = [
  { key: 'title', label: t('field.moduleTitle'), fixed: true },
  { key: 'businessType', label: t('field.businessType') },
  { key: 'operName', label: t('field.operName') },
  { key: 'deptName', label: t('field.dept') },
  { key: 'requestMethod', label: t('field.requestMethod') },
  { key: 'status', label: t('field.operStatus') },
  { key: 'costTime', label: t('field.costTime') },
  { key: 'operTime', label: t('field.operTime') }
]
const visibleColumns = ref(readColumnSetting(columnStorageKey, columns))
/** 列是否可见（页面级判定：绑定当前 visibleColumns） */
const isColumnVisible = (key) => visibleColumns.value.includes(key)

const list = ref([])
const total = ref(0)
const loading = ref(false)
const loadError = ref('')
let firstLoaded = false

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
    if (query.title) params.title = query.title.trim()
    if (query.operName) params.operName = query.operName.trim()
    if (query.businessType) params.businessType = query.businessType
    if (query.status) params.status = query.status
    if (Array.isArray(timeRange.value) && timeRange.value[0]) {
      // daterange 只给日期，查询时补足时分秒（G5 第七轮）
      params.beginTime = `${timeRange.value[0]} 00:00:00`
      params.endTime = `${timeRange.value[1]} 23:59:59`
    }
    const data = await pageOperLog(params, { pageLevel: !firstLoaded })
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
  query.title = ''
  query.operName = ''
  query.businessType = ''
  query.status = ''
  query.pageNum = 1
  query.orderBy = 'operTime'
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
    query.orderBy = 'operTime'
    query.orderDirection = 'desc'
  }
  loadList()
}

/* ---------------- 详情 ---------------- */
const detailVisible = ref(false)
const detail = ref({})

function openDetail(row) {
  detail.value = row || {}
  detailVisible.value = true
}

async function copyText(text) {
  try {
    await navigator.clipboard.writeText(text)
    notifySuccess(t('monitor.operlog.copied'))
  } catch (e) {
    notifyWarning(t('monitor.operlog.copyFailed'))
  }
}

onMounted(() => {
  loadList()
})
</script>

<style scoped lang="scss">
.log__url {
  word-break: break-all;
  white-space: normal;
}

.log__section-title {
  font: var(--mtr-font-h2);
  color: var(--mtr-text-primary);
  margin: var(--mtr-space-5) 0 var(--mtr-space-3);
}
</style>
