<template>
  <div class="page-container">
    <SearchBar :loading="loading" @query="handleQuery" @reset="handleReset">
      <el-form-item :label="t('system.oss.fileName')">
        <el-input v-model="query.fileName" maxlength="100" clearable />
      </el-form-item>
      <el-form-item :label="t('system.oss.originalName')">
        <el-input v-model="query.originalName" maxlength="100" clearable />
      </el-form-item>
      <el-form-item :label="t('system.oss.fileSuffix')">
        <el-input v-model="query.fileSuffix" maxlength="20" clearable :placeholder="t('system.oss.suffixPh')" />
      </el-form-item>
      <el-form-item :label="t('system.oss.serviceName')">
        <el-select v-model="query.serviceName" clearable filterable :placeholder="t('system.oss.serviceName')">
          <el-option v-for="o in providerOptions" :key="o.dictValue" :label="o.dictLabel" :value="o.dictValue" />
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
          clearable
        />
      </el-form-item>
    </SearchBar>

    <section class="mtr-card">
      <TableToolbar :total="total" :loading="loading" @refresh="handleRefresh">
        <el-button v-if="can('system:oss:upload')" type="primary" @click="openUpload('file')">
          {{ t('system.oss.uploadFile') }}
        </el-button>
        <el-button v-if="can('system:oss:upload')" @click="openUpload('image')">
          {{ t('system.oss.uploadImage') }}
        </el-button>
        <el-button
          v-hasPerm="'system:oss:remove'"
          type="danger"
          :disabled="!selectedIds.length"
          @click="doBatchRemove"
        >
          {{ t('common.actions.delete') }}
        </el-button>
        <el-button
          v-hasPerm="['system:oss:config', 'system:oss:config:list']"
          @click="goConfig"
        >{{ t('system.oss.configManage') }}</el-button>
      </TableToolbar>

      <ErrorState v-if="loadError" :reason="loadError" @retry="loadList" />
      <template v-else>
        <el-table
          v-loading="loading"
          :data="list"
          row-key="ossId"
          @selection-change="onSelectionChange"
        >
          <el-table-column type="selection" width="48" align="center" />
          <el-table-column prop="fileName" :label="t('system.oss.fileName')" min-width="140" show-overflow-tooltip />
          <el-table-column prop="originalName" :label="t('system.oss.originalName')" min-width="140" show-overflow-tooltip />
          <el-table-column prop="fileSuffix" :label="t('system.oss.fileSuffix')" width="90" align="center" />
          <el-table-column prop="url" :label="t('system.oss.fileUrl')" min-width="200" show-overflow-tooltip />
          <el-table-column prop="createTime" :label="t('field.createdAt')" width="190" align="center">
            <template #default="{ row }">{{ formatDateTime(row.createTime) }}</template>
          </el-table-column>
          <el-table-column prop="createByName" :label="t('system.oss.uploader')" width="120">
            <template #default="{ row }"><CellText :value="row.createByName" /></template>
          </el-table-column>
          <el-table-column prop="serviceName" :label="t('system.oss.serviceName')" width="120" show-overflow-tooltip>
            <template #default="{ row }">{{ providerLabel(row.serviceName) }}</template>
          </el-table-column>
          <el-table-column :label="t('common.table.actions')" width="160" fixed="right" align="right">
            <template #default="{ row }">
              <TableActions>
                <TableAction
                  v-if="can('system:oss:download')"
                  :label="t('system.oss.download')"
                  icon="Download"
                  @click="doDownload(row)"
                />
                <TableAction
                  v-if="can('system:oss:remove')"
                  :label="t('common.actions.delete')"
                  icon="Delete"
                  danger
                  @click="doRemove(row)"
                />
              </TableActions>
            </template>
          </el-table-column>
          <template #empty>
            <EmptyState :description="hasCondition ? t('common.table.noDataFiltered') : t('common.table.noData')">
              <el-button v-if="hasCondition" link type="primary" @click="handleReset">{{ t('common.actions.resetCondition') }}</el-button>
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

    <OssUploadDialog v-model="uploadVisible" :kind="uploadKind" @success="loadList" />
  </div>
</template>

<script setup>
import { useI18n } from 'vue-i18n'
import { computed, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessageBox } from 'element-plus'
import SearchBar from '@/components/SearchBar.vue'
import TableToolbar from '@/components/TableToolbar.vue'
import TableActions from '@/components/TableActions.vue'
import TableAction from '@/components/TableAction.vue'
import TablePagination from '@/components/TablePagination.vue'
import EmptyState from '@/components/EmptyState.vue'
import CellText from '@/components/CellText.vue'
import ErrorState from '@/components/ErrorState.vue'
import { batchRemoveOss, downloadOss, pageOss, removeOss } from '@/api/oss'
import OssUploadDialog from '@/views/system/oss/OssUploadDialog.vue'
import { useUserStore } from '@/stores/user'
import { formatDateTime } from '@/utils/format'
import { notifySuccess } from '@/utils/request'
import { useOssProviderDict } from '@/utils/ossProvider'

const { t } = useI18n()
const router = useRouter()
const userStore = useUserStore()
const can = (code) => userStore.hasPerm(code)
const { providerOptions, providerLabel, loadProviderDict } = useOssProviderDict()

const query = reactive({
  fileName: '',
  originalName: '',
  fileSuffix: '',
  serviceName: '',
  pageNum: 1,
  pageSize: 10
})
const timeRange = ref(null)
const list = ref([])
const total = ref(0)
const loading = ref(false)
const loadError = ref('')
const selectedIds = ref([])
const uploadVisible = ref(false)
const uploadKind = ref('file')

const hasCondition = computed(
  () =>
    !!(query.fileName || query.originalName || query.fileSuffix || query.serviceName || (timeRange.value && timeRange.value[0]))
)

/**
 * 加载文件分页列表。
 */
async function loadList() {
  loading.value = true
  loadError.value = ''
  try {
    const params = { pageNum: query.pageNum, pageSize: query.pageSize }
    if (query.fileName) params.fileName = query.fileName.trim()
    if (query.originalName) params.originalName = query.originalName.trim()
    if (query.fileSuffix) params.fileSuffix = query.fileSuffix.trim()
    if (query.serviceName) params.serviceName = query.serviceName.trim()
    if (Array.isArray(timeRange.value) && timeRange.value[0]) {
      params.createTimeBegin = `${timeRange.value[0]} 00:00:00`
      params.createTimeEnd = `${timeRange.value[1]} 23:59:59`
    }
    const data = await pageOss(params)
    list.value = Array.isArray(data?.list) ? data.list : []
    total.value = Number(data?.total || 0)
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
  query.fileName = ''
  query.originalName = ''
  query.fileSuffix = ''
  query.serviceName = ''
  timeRange.value = null
  query.pageNum = 1
  loadList()
}

function handleRefresh() {
  loadList()
}

function onSelectionChange(rows) {
  selectedIds.value = rows.map((r) => r.ossId)
}

/** 进入隐藏页「存储配置」（路由由 dynamic.js 提升为 Root 绝对路径） */
function goConfig() {
  router.push('/system/oss/config')
}

/**
 * 打开上传弹窗（先选文件再确定上传）。
 */
function openUpload(kind) {
  uploadKind.value = kind === 'image' ? 'image' : 'file'
  uploadVisible.value = true
}

/**
 * 浏览器触发下载。
 */
async function doDownload(row) {
  try {
    const blob = await downloadOss(row.ossId)
    const url = URL.createObjectURL(blob)
    const a = document.createElement('a')
    a.href = url
    a.download = row.originalName || row.fileName
    a.click()
    URL.revokeObjectURL(url)
  } catch {
    /* request 层已提示 */
  }
}

async function doRemove(row) {
  try {
    await ElMessageBox.confirm(t('system.oss.confirmDeleteOne'), t('common.actions.delete'), {
      type: 'warning',
      confirmButtonText: t('common.actions.confirm'),
      cancelButtonText: t('common.actions.cancel'),
      confirmButtonClass: 'el-button--danger'
    })
    await removeOss(row.ossId)
    notifySuccess(t('common.actions.deleteSuccess'))
    loadList()
  } catch {
    /* cancel */
  }
}

async function doBatchRemove() {
  if (!selectedIds.value.length) return
  try {
    await ElMessageBox.confirm(t('system.oss.confirmDeleteBatch', { n: selectedIds.value.length }), t('common.actions.delete'), {
      type: 'warning',
      confirmButtonText: t('common.actions.confirm'),
      cancelButtonText: t('common.actions.cancel'),
      confirmButtonClass: 'el-button--danger'
    })
    await batchRemoveOss(selectedIds.value)
    notifySuccess(t('common.actions.deleteSuccess'))
    selectedIds.value = []
    loadList()
  } catch {
    /* cancel */
  }
}

onMounted(() => {
  loadProviderDict()
  loadList()
})
</script>
