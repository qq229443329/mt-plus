<template>
  <div class="page-container">
    <SearchBar :loading="loading" @query="handleQuery" @reset="handleReset">
      <el-form-item :label="t('field.tenantCode')">
        <el-input v-model="query.tenantCode" maxlength="20" clearable :placeholder="t('system.tenant.phCode')" />
      </el-form-item>
      <el-form-item :label="t('field.tenantName')">
        <el-input v-model="query.tenantName" maxlength="60" clearable :placeholder="t('system.tenant.phName')" />
      </el-form-item>
      <el-form-item :label="t('field.status')">
        <el-select v-model="query.status" clearable :placeholder="t('field.status')">
          <el-option v-for="item in STATUS_OPTIONS" :key="item.value" :label="item.label" :value="item.value" />
        </el-select>
      </el-form-item>
    </SearchBar>

    <section class="mtr-card">
      <TableToolbar :total="total" :loading="loading" @refresh="handleRefresh">
        <el-button v-hasPerm="'system:tenant:add'" type="primary" @click="openCreate">
          <el-icon><Plus /></el-icon>
          <span>{{ t('system.tenant.addTitle') }}</span>
        </el-button>
      </TableToolbar>

      <ErrorState v-if="loadError" :reason="loadError" @retry="loadList" />
      <template v-else>
        <el-table
          v-loading="loading"
          :element-loading-text="t('common.loadingText')"
          :data="list"
          row-key="tenantId"
          :default-sort="{ prop: 'createTime', order: 'descending' }"
          @sort-change="handleSortChange"
        >
          <el-table-column prop="tenantId" :label="t('field.tenantId')" width="90" align="center" />
          <el-table-column prop="tenantCode" :label="t('field.tenantCode')" width="140">
            <template #default="{ row }">
              <span class="mono"><CellText :value="row.tenantCode" /></span>
            </template>
          </el-table-column>
          <el-table-column prop="tenantName" :label="t('field.tenantName')" min-width="180" show-overflow-tooltip>
            <template #default="{ row }">
              <span>{{ row.tenantName }}</span>
              <el-tag v-if="row.tenantId === 0" size="small" type="info" class="tenant__builtin">{{ t('status.builtin') }}</el-tag>
            </template>
          </el-table-column>
          <el-table-column prop="contactPerson" :label="t('field.contact')" width="120">
            <template #default="{ row }"><CellText :value="row.contactPerson" /></template>
          </el-table-column>
          <el-table-column prop="contactPhone" :label="t('field.contactPhone')" width="130">
            <template #default="{ row }"><CellText :value="row.contactPhone" /></template>
          </el-table-column>
          <el-table-column prop="userCount" :label="t('field.userCount')" width="100" align="right" header-align="right" sortable="custom">
            <template #default="{ row }">{{ toThousands(row.userCount ?? 0) }}</template>
          </el-table-column>
          <el-table-column prop="status" :label="t('field.status')" width="80" align="center">
            <template #default="{ row }">
              <StatusTag :value="row.status" variant="enable" />
            </template>
          </el-table-column>
          <el-table-column prop="createTime" :label="t('field.createdAt')" width="170" align="center" sortable="custom">
            <template #default="{ row }">{{ formatDateTime(row.createTime) }}</template>
          </el-table-column>
          <el-table-column :label="t('common.table.actions')" width="200" fixed="right" align="right">
            <template #default="{ row }">
              <TableActions>
                <TableAction
                  v-if="can('system:tenant:query')"
                  :label="t('common.actions.detail')"
                  icon="View"
                  @click="openDetail(row)"
                perm="system:tenant:query"
                />
                <TableAction
                  v-if="can('system:tenant:edit')"
                  :label="t('common.actions.edit')"
                  icon="Edit"
                  @click="openEdit(row)"
                perm="system:tenant:edit"
                />
                <TableAction
                  :items="rowMoreItems(row)"
                  :label="t('common.actions.more')"
                  @command="(command) => handleRowCommand(command, row)"
                />
              </TableActions>
            </template>
          </el-table-column>
          <template #empty>
            <EmptyState :description="query.tenantCode || query.tenantName || query.status ? t('common.table.noDataFiltered') : t('common.table.noData')">
              <el-button v-if="query.tenantCode || query.tenantName || query.status" link type="primary" @click="handleReset">
                {{ t('common.actions.resetCondition') }}
              </el-button>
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

    <!-- 详情抽屉（F-08） -->
    <el-drawer v-model="detailVisible" :title="t('system.tenant.detailTitle')" size="480px" direction="rtl" :close-on-click-modal="false">
      <el-skeleton v-if="detailLoading" :rows="6" animated />
      <el-descriptions v-else :column="1" border>
        <el-descriptions-item :label="t('field.tenantCode')">
          <span class="mono"><CellText :value="detail.tenantCode" /></span>
        </el-descriptions-item>
        <el-descriptions-item :label="t('field.tenantName')"><CellText :value="detail.tenantName" /></el-descriptions-item>
        <el-descriptions-item :label="t('field.contact')"><CellText :value="detail.contactPerson" /></el-descriptions-item>
        <el-descriptions-item :label="t('field.contactPhone')"><CellText :value="detail.contactPhone" /></el-descriptions-item>
        <el-descriptions-item :label="t('field.contactEmail')"><CellText :value="detail.contactEmail" /></el-descriptions-item>
        <el-descriptions-item :label="t('field.status')">
          <StatusTag :value="detail.status" variant="enable" />
        </el-descriptions-item>
        <el-descriptions-item :label="t('field.userCount')">{{ toThousands(detail.userCount ?? 0) }}</el-descriptions-item>
        <el-descriptions-item :label="t('field.roleCount')">{{ toThousands(detail.roleCount ?? 0) }}</el-descriptions-item>
        <el-descriptions-item :label="t('field.deptCount')">{{ toThousands(detail.deptCount ?? 0) }}</el-descriptions-item>
        <el-descriptions-item :label="t('field.createdAt')">{{ formatDateTime(detail.createTime) }}</el-descriptions-item>
        <el-descriptions-item :label="t('field.remark')"><CellText :value="detail.remark" /></el-descriptions-item>
      </el-descriptions>
      <template #footer>
        <el-button @click="detailVisible = false">{{ t('common.actions.close') }}</el-button>
      </template>
    </el-drawer>

    <!-- 新增 / 编辑弹窗 -->
    <el-dialog
      v-model="formVisible"
      :title="formMode === 'create' ? t('system.tenant.addTitle') : t('system.tenant.editTitle')"
      width="600px"
      top="15vh"
      :close-on-click-modal="false"
      destroy-on-close
      :before-close="handleFormBeforeClose"
    >
      <el-form ref="formRef" :model="form" :rules="formRules" label-width="96px" scroll-to-error>
        <el-form-item :label="t('field.tenantCode')" prop="tenantCode">
          <el-input
            v-model="form.tenantCode"
            maxlength="20"
            :disabled="formMode === 'edit'"
            :title="formMode === 'edit' ? t('system.tenant.codeReadonly') : ''"
            :placeholder="t('system.tenant.codeHint')"
          />
        </el-form-item>
        <el-form-item :label="t('field.tenantName')" prop="tenantName">
          <el-input
            v-model="form.tenantName"
            maxlength="60"
            :disabled="formMode === 'edit' && isBuiltinTenant"
            :title="formMode === 'edit' && isBuiltinTenant ? t('error.codes.A0305') : ''"
            :placeholder="t('system.tenant.phName')"
          />
        </el-form-item>
        <el-form-item :label="t('field.contact')" prop="contactPerson">
          <el-input v-model="form.contactPerson" maxlength="30" :placeholder="t('system.tenant.phContact')" />
        </el-form-item>
        <el-form-item :label="t('field.contactPhone')" prop="contactPhone">
          <el-input v-model="form.contactPhone" maxlength="20" :placeholder="t('system.tenant.phContactPhone')" />
        </el-form-item>
        <el-form-item :label="t('field.contactEmail')" prop="contactEmail">
          <el-input v-model="form.contactEmail" maxlength="100" :placeholder="t('system.tenant.phContactEmail')" />
        </el-form-item>
        <el-form-item v-if="formMode === 'create'" :label="t('field.status')" prop="status">
          <el-radio-group v-model="form.status">
            <el-radio value="0">{{ t('status.enabled') }}</el-radio>
            <el-radio value="1">{{ t('status.disabled') }}</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item :label="t('field.remark')" prop="remark">
          <el-input v-model="form.remark" type="textarea" :rows="3" maxlength="500" show-word-limit />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button :disabled="submitting" @click="closeForm">{{ t('common.actions.cancel') }}</el-button>
        <el-button type="primary" :loading="submitting" :disabled="submitting" @click="submitForm">
          {{ t('common.actions.save') }}
        </el-button>
      </template>
    </el-dialog>

    <!-- 参数配置弹窗（F-06） -->
    <el-dialog
      v-model="configVisible"
      :title="t('system.tenant.config')"
      width="600px"
      top="15vh"
      :close-on-click-modal="false"
      destroy-on-close
      :before-close="handleConfigBeforeClose"
    >
      <el-form label-width="168px" label-position="right" class="tenant__config-form">
        <el-form-item v-for="item in TENANT_CONFIG_ITEMS" :key="item.key" :label="item.label">
          <div class="tenant__config-body">
            <el-switch
              v-if="item.type === 'switch'"
              :model-value="configValues[item.key] === 'true'"
              @update:model-value="(value) => (configValues[item.key] = value ? 'true' : 'false')"
            />
            <el-input-number
              v-else
              class="tenant__config-number"
              :model-value="Number(configValues[item.key])"
              :min="item.min"
              :max="item.max"
              controls-position="right"
              @update:model-value="(value) => (configValues[item.key] = String(value ?? item.defaultValue))"
            />
            <span v-if="item.type === 'switch'" class="tenant__config-switch-text">
              {{ configValues[item.key] === 'true' ? t('status.enabled') : t('status.disabled') }}
            </span>
          </div>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button :disabled="configSubmitting" @click="configVisible = false">{{ t('common.actions.cancel') }}</el-button>
        <el-button type="primary" :loading="configSubmitting" :disabled="configSubmitting" @click="submitConfig">
          {{ t('common.actions.save') }}
        </el-button>
      </template>
    </el-dialog>

    <TenantMenuSyncDialog
      v-model="syncDialogVisible"
      :tenant-id="syncDialogTenantId"
      :tenant-name="syncDialogTenantName"
    />
  </div>
</template>

<script setup>
import { useI18n } from 'vue-i18n'

const { t } = useI18n()

import { computed, onBeforeUnmount, onMounted, reactive, ref } from 'vue'
import { ElMessageBox } from 'element-plus'
import { Plus, ArrowDown } from '@element-plus/icons-vue'
import SearchBar from '@/components/SearchBar.vue'
import TableToolbar from '@/components/TableToolbar.vue'
import TableActions from '@/components/TableActions.vue'
import TableAction from '@/components/TableAction.vue'
import TablePagination from '@/components/TablePagination.vue'
import StatusTag from '@/components/StatusTag.vue'
import EmptyState from '@/components/EmptyState.vue'
import CellText from '@/components/CellText.vue'
import ErrorState from '@/components/ErrorState.vue'
import {
  pageTenant,
  getTenant,
  createTenant,
  updateTenant,
  updateTenantStatus,
  removeTenant,
  getTenantConfig,
  saveTenantConfig
} from '@/api/tenant'
import TenantMenuSyncDialog from './TenantMenuSyncDialog.vue'
import { useTenantSwitch } from '@/composables/useTenantSwitch'
import { useUserStore } from '@/stores/user'
import { EMPTY_TEXT, formatDateTime, toThousands } from '@/utils/format'
import { STATUS_OPTIONS, TENANT_CONFIG_ITEMS } from '@/utils/constants'
import { PATTERN, requiredText, phoneValidator, emailValidator } from '@/utils/validate'
import { notifySuccess, onNeedRefresh } from '@/utils/request'

const { switchTo } = useTenantSwitch()

const userStore = useUserStore()
/** 权限判定（el-dropdown-item 根是组件，v-hasPerm 在其上不生效） */
const can = (code) => userStore.hasPerm(code)
/** 行内「更多」下拉项（按权限 + 平台租户限制动态生成；空数组时下拉不渲染） */
function rowMoreItems(row) {
  const items = []
  const notBuiltin = row.tenantId !== 0
  if (can('system:tenant:config')) {
    items.push({ label: t('system.tenant.config'), icon: 'Tools', command: 'config', perm: 'system:tenant:config' })
  }
  if (notBuiltin && can('system:tenant:edit')) {
    items.push({ label: t('system.tenant.syncMenus'), icon: 'Refresh', command: 'syncMenus', perm: 'system:tenant:edit' })
  }
  if (notBuiltin && can('system:tenant:switch')) {
    items.push({ label: t('system.tenant.switchTenant'), icon: 'Switch', command: 'switch', perm: 'system:tenant:switch' })
  }
  if (notBuiltin && can('system:tenant:status')) {
    items.push({
      label: row.status === '0' ? t('status.disabled') : t('status.enabled'),
      icon: 'SwitchButton',
      command: 'status',
      perm: 'system:tenant:status'
    })
  }
  if (notBuiltin && can('system:tenant:remove')) {
    items.push({
      label: t('common.actions.delete'),
      icon: 'Delete',
      command: 'remove',
      perm: 'system:tenant:remove',
      danger: true,
      divided: true,
      disabled: row.status === '0'
    })
  }
  return items
}

const query = reactive({
  tenantCode: '',
  tenantName: '',
  status: '',
  pageNum: 1,
  pageSize: 10,
  orderBy: 'createTime',
  orderDirection: 'desc'
})

const list = ref([])
const total = ref(0)
const loading = ref(false)
const loadError = ref('')
let firstLoaded = false
let unsubscribe = null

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
    if (query.tenantCode) params.tenantCode = query.tenantCode.trim()
    if (query.tenantName) params.tenantName = query.tenantName.trim()
    if (query.status) params.status = query.status
    const data = await pageTenant(params, { pageLevel: !firstLoaded })
    list.value = Array.isArray(data?.list) ? data.list : []
    total.value = Number(data?.total || 0)
    firstLoaded = true
    // 越界回退（§3.0(4)）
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
  query.tenantCode = ''
  query.tenantName = ''
  query.status = ''
  query.pageNum = 1
  query.orderBy = 'createTime'
  query.orderDirection = 'desc'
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
    query.orderBy = 'createTime'
    query.orderDirection = 'desc'
  }
  loadList()
}

/* ---------------- 详情 ---------------- */
const detailVisible = ref(false)
const detailLoading = ref(false)
const detail = ref({})

async function openDetail(row) {
  detailVisible.value = true
  detailLoading.value = true
  detail.value = {}
  try {
    detail.value = (await getTenant(row.tenantId)) || {}
  } catch (e) {
    detailVisible.value = false
  } finally {
    detailLoading.value = false
  }
}

/* ---------------- 新增 / 编辑 ---------------- */
const formVisible = ref(false)
const formMode = ref('create')
const submitting = ref(false)
const formRef = ref()
const isBuiltinTenant = ref(false)

const form = reactive({
  tenantId: null,
  tenantCode: '',
  tenantName: '',
  contactPerson: '',
  contactPhone: '',
  contactEmail: '',
  status: '0',
  remark: ''
})

const formRules = computed(() => ({
  tenantCode:
    formMode.value === 'create'
      ? [
          { required: true, message: requiredText('tenantCode'), trigger: 'blur' },
          { pattern: PATTERN.tenantCode, message: t('validate.tenantCodePattern'), trigger: 'blur' }
        ]
      : [],
  tenantName: [{ required: true, message: requiredText('tenantName'), trigger: 'blur' }],
  contactPerson: [{ max: 30, message: t('system.tenant.contactMax'), trigger: 'blur' }],
  contactPhone: [{ validator: phoneValidator, trigger: 'blur' }],
  contactEmail: [{ validator: emailValidator, trigger: 'blur' }],
  remark: [{ max: 500, message: t('system.tenant.remarkMax'), trigger: 'blur' }]
}))

function resetForm() {
  form.tenantId = null
  form.tenantCode = ''
  form.tenantName = ''
  form.contactPerson = ''
  form.contactPhone = ''
  form.contactEmail = ''
  form.status = '0'
  form.remark = ''
}

function openCreate() {
  resetForm()
  formMode.value = 'create'
  isBuiltinTenant.value = false
  formVisible.value = true
}

function openEdit(row) {
  resetForm()
  formMode.value = 'edit'
  isBuiltinTenant.value = row.tenantId === 0
  form.tenantId = row.tenantId
  form.tenantCode = row.tenantCode || ''
  form.tenantName = row.tenantName || ''
  form.contactPerson = row.contactPerson || ''
  form.contactPhone = row.contactPhone || ''
  form.contactEmail = row.contactEmail || ''
  form.remark = row.remark || ''
  formVisible.value = true
}

function closeForm() {
  if (submitting.value) return
  formVisible.value = false
}

function handleFormBeforeClose(done) {
  if (submitting.value) return
  done()
}

async function submitForm() {
  const valid = await formRef.value?.validate().catch(() => false)
  if (!valid) return
  submitting.value = true
  try {
    if (formMode.value === 'create') {
      await createTenant({
        tenantCode: form.tenantCode.trim(),
        tenantName: form.tenantName.trim(),
        contactPerson: form.contactPerson || null,
        contactPhone: form.contactPhone || null,
        contactEmail: form.contactEmail || null,
        status: form.status,
        remark: form.remark || null
      })
      notifySuccess(t('common.messages.createSuccess'))
      query.pageNum = 1
    } else {
      await updateTenant({
        tenantId: form.tenantId,
        tenantName: form.tenantName.trim(),
        contactPerson: form.contactPerson || null,
        contactPhone: form.contactPhone || null,
        contactEmail: form.contactEmail || null,
        remark: form.remark || null
      })
      notifySuccess(t('common.messages.saveSuccess'))
    }
    formVisible.value = false
    loadList()
  } catch (e) {
    // 提交失败：弹窗保持打开、表单不清空（§5.6）
  } finally {
    submitting.value = false
  }
}

/* ---------------- 行操作 ---------------- */
async function handleRowCommand(command, row) {
  if (command === 'config') return openConfig(row)
  if (command === 'syncMenus') return doSyncMenus(row)
  if (command === 'switch') return doSwitch(row)
  if (command === 'status') return doToggleStatus(row)
  if (command === 'remove') return doRemove(row)
}

async function doSwitch(row) {
  const ok = await switchTo(row.tenantId)
  if (ok) loadList()
}

const syncDialogVisible = ref(false)
const syncDialogTenantId = ref(null)
const syncDialogTenantName = ref('')

/** 打开菜单同步对比弹窗 */
function doSyncMenus(row) {
  syncDialogTenantId.value = row.tenantId
  syncDialogTenantName.value = row.tenantName
  syncDialogVisible.value = true
}

async function doToggleStatus(row) {
  const nextStatus = row.status === '0' ? '1' : '0'
  const text =
    nextStatus === '1'
      ? t('system.tenant.confirmDisable', { name: row.tenantName })
      : t('system.tenant.confirmEnable', { name: row.tenantName })
  try {
    await ElMessageBox.confirm(text, t('common.messages.tip'), {
      type: 'warning',
      confirmButtonText: t('common.actions.confirm'),
      cancelButtonText: t('common.actions.cancel'),
      confirmButtonClass: nextStatus === '1' ? 'el-button--danger' : 'el-button--primary'
    })
  } catch (e) {
    return
  }
  try {
    await updateTenantStatus(row.tenantId, nextStatus)
    notifySuccess(t('common.messages.success'))
    loadList()
  } catch (e) {
    /* 统一处理 */
  }
}

async function doRemove(row) {
  if (row.status === '0') return
  try {
    await ElMessageBox.confirm(
      t('system.tenant.confirmDelete', { name: row.tenantName }),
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
    await removeTenant(row.tenantId)
    notifySuccess(t('common.messages.deleteSuccess'))
    loadList()
  } catch (e) {
    /* 统一处理 */
  }
}

/* ---------------- 参数配置 ---------------- */
const configVisible = ref(false)
const configSubmitting = ref(false)
const configTenantId = ref(null)
const configValues = reactive({})
const configDefaults = ref({})

async function openConfig(row) {
  configTenantId.value = row.tenantId
  configVisible.value = true
  Object.keys(configValues).forEach((key) => delete configValues[key])
  TENANT_CONFIG_ITEMS.forEach((item) => {
    configValues[item.key] = item.defaultValue
  })
  configDefaults.value = {}
  try {
    const data = await getTenantConfig(row.tenantId)
    configDefaults.value = data?.defaults || {}
    const effective = data?.effective || {}
    TENANT_CONFIG_ITEMS.forEach((item) => {
      const value = effective[item.key] ?? data?.defaults?.[item.key] ?? item.defaultValue
      configValues[item.key] = String(value)
    })
  } catch (e) {
    /* 统一处理 */
  }
}

function handleConfigBeforeClose(done) {
  if (configSubmitting.value) return
  done()
}

async function submitConfig() {
  configSubmitting.value = true
  try {
    const values = {}
    TENANT_CONFIG_ITEMS.forEach((item) => {
      values[item.key] = String(configValues[item.key])
    })
    await saveTenantConfig(configTenantId.value, values)
    notifySuccess(t('system.tenant.configSaved'))
    configVisible.value = false
  } catch (e) {
    /* 统一处理 */
  } finally {
    configSubmitting.value = false
  }
}

onMounted(() => {
  loadList()
  unsubscribe = onNeedRefresh(() => loadList())
})

onBeforeUnmount(() => {
  if (unsubscribe) unsubscribe()
})
</script>

<style scoped lang="scss">
.tenant__builtin {
  margin-left: var(--mtr-space-1);
}

.tenant__config-form {
  :deep(.el-form-item__label) {
    line-height: 32px;
  }
}

.tenant__config-body {
  width: 100%;
  max-width: 320px;
}

.tenant__config-number {
  width: 100%;
}

.tenant__config-switch-text {
  margin-left: var(--mtr-space-2);
  font-size: var(--mtr-font-size-sm);
  color: var(--mtr-text-regular);
}
</style>
