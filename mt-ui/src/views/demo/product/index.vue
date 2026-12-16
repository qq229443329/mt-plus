<template>
  <div class="page-container">
    <SearchBar :loading="loading" @query="handleQuery" @reset="handleReset">
      <el-form-item :label="t('field.productCode')">
        <el-input v-model="query.productCode" maxlength="30" clearable :placeholder="t('placeholder.productCode')" />
      </el-form-item>
      <el-form-item :label="t('field.productName')">
        <el-input v-model="query.productName" maxlength="60" clearable :placeholder="t('placeholder.productName')" />
      </el-form-item>
      <el-form-item :label="t('field.status')">
        <el-select v-model="query.status" clearable :placeholder="t('field.status')">
          <el-option v-for="item in NORMAL_OPTIONS" :key="item.value" :label="item.label" :value="item.value" />
        </el-select>
      </el-form-item>
    </SearchBar>

    <section class="mtr-card">
      <TableToolbar :total="total" :loading="loading" @refresh="handleRefresh">
        <el-button v-hasPerm="'demo:product:add'" type="primary" @click="openCreate">
          <el-icon><Plus /></el-icon>
          <span>{{ t('demo.product.addTitle') }}</span>
        </el-button>
      </TableToolbar>

      <ErrorState v-if="loadError" :reason="loadError" @retry="loadList" />
      <template v-else>
        <el-table
          v-loading="loading"
          :element-loading-text="t('common.loadingText')"
          :data="list"
          row-key="productId"
          :default-sort="{ prop: 'createTime', order: 'descending' }"
          @sort-change="handleSortChange"
        >
          <el-table-column prop="productCode" :label="t('field.productCode')" width="160">
            <template #default="{ row }">
              <span class="mono">{{ row.productCode }}</span>
            </template>
          </el-table-column>
          <el-table-column prop="productName" :label="t('field.productName')" min-width="200" show-overflow-tooltip />
          <el-table-column prop="price" :label="t('field.price')" width="120" align="right" header-align="right" sortable="custom">
            <template #default="{ row }">{{ formatPrice(row.price) }}</template>
          </el-table-column>
          <el-table-column prop="status" :label="t('field.status')" width="90" align="center">
            <template #default="{ row }">
              <StatusTag :value="row.status" variant="normal" />
            </template>
          </el-table-column>
          <el-table-column prop="createBy" :label="t('field.createBy')" width="120">
            <template #default="{ row }"><CellText :value="row.createBy" /></template>
          </el-table-column>
          <el-table-column prop="createTime" :label="t('field.createdAt')" width="190" align="center" sortable="custom">
            <template #default="{ row }">{{ formatDateTime(row.createTime) }}</template>
          </el-table-column>
          <el-table-column :label="t('common.table.actions')" width="180" fixed="right" align="right">
            <template #default="{ row }">
              <TableActions>
                <TableAction v-if="can('demo:product:edit')" :label="t('common.actions.edit')" icon="Edit" @click="openEdit(row)" perm="demo:product:edit"
                />
                <TableAction v-if="can('demo:product:remove')" :label="t('common.actions.delete')" icon="Delete" danger @click="doRemove(row)" perm="demo:product:remove"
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

    <!-- 新增 / 编辑商品 -->
    <el-dialog
      v-model="formVisible"
      :title="formMode === 'create' ? t('demo.product.addTitle') : t('demo.product.editTitle')"
      width="600px"
      top="15vh"
      :close-on-click-modal="false"
      destroy-on-close
      :before-close="handleFormBeforeClose"
    >
      <el-form ref="formRef" :model="form" :rules="formRules" label-width="96px" scroll-to-error>
        <el-form-item :label="t('field.productCode')" prop="productCode">
          <el-input
            v-model="form.productCode"
            maxlength="30"
            :disabled="formMode === 'edit'"
            :placeholder="t('placeholder.productCodeHint')"
          />
        </el-form-item>
        <el-form-item :label="t('field.productName')" prop="productName">
          <el-input v-model="form.productName" maxlength="100" :placeholder="t('placeholder.productName')" />
        </el-form-item>
        <el-form-item :label="t('field.price')" prop="price">
          <el-input-number v-model="form.price" :min="0" :precision="2" :step="1" controls-position="right" />
        </el-form-item>
        <el-form-item :label="t('field.stock')" prop="stock">
          <el-input-number v-model="form.stock" :min="0" :step="1" controls-position="right" />
        </el-form-item>
        <el-form-item v-if="deptOptions.length > 0" :label="t('field.dept')" prop="deptId">
          <el-tree-select
            v-model="form.deptId"
            :data="deptOptions"
            :props="{ label: 'deptName', children: 'children' }"
            node-key="deptId"
            check-strictly
            clearable
            :placeholder="t('placeholder.dept')"
            class="product__full"
          />
        </el-form-item>
        <el-form-item :label="t('field.status')" prop="status">
          <el-radio-group v-model="form.status">
            <el-radio value="0">{{ t('status.normal') }}</el-radio>
            <el-radio value="1">{{ t('status.disabled') }}</el-radio>
          </el-radio-group>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button :disabled="submitting" @click="formVisible = false">{{ t('common.actions.cancel') }}</el-button>
        <el-button type="primary" :loading="submitting" :disabled="submitting" @click="submitForm">{{ t('common.actions.save') }}</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { useI18n } from 'vue-i18n'

const { t } = useI18n()

import { computed, onBeforeUnmount, onMounted, reactive, ref } from 'vue'
import { ElMessageBox } from 'element-plus'
import { Plus } from '@element-plus/icons-vue'
import SearchBar from '@/components/SearchBar.vue'
import TableToolbar from '@/components/TableToolbar.vue'
import TableActions from '@/components/TableActions.vue'
import TableAction from '@/components/TableAction.vue'
import TablePagination from '@/components/TablePagination.vue'
import StatusTag from '@/components/StatusTag.vue'
import EmptyState from '@/components/EmptyState.vue'
import CellText from '@/components/CellText.vue'
import ErrorState from '@/components/ErrorState.vue'
import { pageProduct, getProduct, createProduct, updateProduct, removeProduct } from '@/api/demo'
import { deptTree } from '@/api/dept'
import { useUserStore } from '@/stores/user'
import { EMPTY_TEXT, formatDateTime, formatPrice } from '@/utils/format'
import { NORMAL_OPTIONS } from '@/utils/constants'
import { requiredText } from '@/utils/validate'
import { notifySuccess, onNeedRefresh } from '@/utils/request'

const userStore = useUserStore()

/** 权限判定（TableAction / 下拉项使用；v-hasPerm 只用于原生元素，见 ui-spec §7.1） */
const can = (code) => userStore.hasPerm(code)


const query = reactive({
  productCode: '',
  productName: '',
  status: '',
  pageNum: 1,
  pageSize: 10,
  orderBy: 'createTime',
  orderDirection: 'desc'
})

const hasCondition = computed(() => !!(query.productCode || query.productName || query.status))

const list = ref([])
const total = ref(0)
const loading = ref(false)
const loadError = ref('')
const deptOptions = ref([])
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
    if (query.productCode) params.productCode = query.productCode.trim()
    if (query.productName) params.productName = query.productName.trim()
    if (query.status) params.status = query.status
    const data = await pageProduct(params, { pageLevel: !firstLoaded })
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
  query.productCode = ''
  query.productName = ''
  query.status = ''
  query.pageNum = 1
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

/** 部门下拉（仅当具备 system:dept:list 时用于数据范围演示，非必填） */
async function loadDeptOptions() {
  if (!userStore.hasPerm('system:dept:list')) return
  try {
    const data = await deptTree()
    deptOptions.value = Array.isArray(data) ? data : []
  } catch (e) {
    deptOptions.value = []
  }
}

/* ---------------- 新增 / 编辑 ---------------- */
const formVisible = ref(false)
const formMode = ref('create')
const submitting = ref(false)
const formRef = ref()

const form = reactive({
  productId: null,
  productCode: '',
  productName: '',
  price: 0,
  stock: 0,
  deptId: null,
  status: '0'
})

const formRules = {
  productCode: [{ required: true, message: requiredText('productCode'), trigger: 'blur' }],
  productName: [{ required: true, message: requiredText('productName'), trigger: 'blur' }],
  price: [{ required: true, message: t('demo.product.priceInvalid'), trigger: 'change' }],
  stock: [{ required: true, message: t('demo.product.stockInvalid'), trigger: 'change' }]
}

function resetForm() {
  form.productId = null
  form.productCode = ''
  form.productName = ''
  form.price = 0
  form.stock = 0
  form.deptId = null
  form.status = '0'
}

function openCreate() {
  resetForm()
  formMode.value = 'create'
  formVisible.value = true
}

async function openEdit(row) {
  resetForm()
  formMode.value = 'edit'
  formVisible.value = true
  try {
    const data = (await getProduct(row.productId)) || {}
    form.productId = data.productId
    form.productCode = data.productCode || ''
    form.productName = data.productName || ''
    form.price = Number(data.price ?? 0)
    form.stock = Number(data.stock ?? 0)
    form.deptId = data.deptId ?? null
    form.status = String(data.status ?? '0')
  } catch (e) {
    formVisible.value = false
  }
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
      await createProduct({
        productCode: form.productCode.trim(),
        productName: form.productName.trim(),
        deptId: form.deptId || null,
        price: Number(form.price || 0),
        stock: Number(form.stock || 0),
        status: form.status
      })
      notifySuccess(t('common.messages.createSuccess'))
      query.pageNum = 1
    } else {
      await updateProduct({
        productId: form.productId,
        productName: form.productName.trim(),
        deptId: form.deptId || null,
        price: Number(form.price || 0),
        stock: Number(form.stock || 0),
        status: form.status
      })
      notifySuccess(t('common.messages.saveSuccess'))
    }
    formVisible.value = false
    loadList()
  } catch (e) {
    /* 弹窗保持打开 */
  } finally {
    submitting.value = false
  }
}

async function doRemove(row) {
  try {
    await ElMessageBox.confirm(t('demo.product.confirmDelete', { name: row.productName }), t('common.messages.tip'), {
      type: 'warning',
      confirmButtonText: t('common.actions.confirm'),
      cancelButtonText: t('common.actions.cancel'),
      confirmButtonClass: 'el-button--danger'
    })
  } catch (e) {
    return
  }
  try {
    await removeProduct(row.productId)
    notifySuccess(t('common.messages.deleteSuccess'))
    loadList()
  } catch (e) {
    /* 统一处理 */
  }
}

onMounted(() => {
  loadList()
  loadDeptOptions()
  unsubscribe = onNeedRefresh(() => loadList())
})

onBeforeUnmount(() => {
  if (unsubscribe) unsubscribe()
})
</script>

<style scoped lang="scss">
.product__full {
  width: 100%;
}
</style>
