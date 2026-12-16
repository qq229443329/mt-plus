<template>
  <div class="page-container">
    <SearchBar :loading="loading" @query="handleQuery" @reset="handleReset">
      <el-form-item :label="t('field.deptName')">
        <el-input v-model="query.deptName" maxlength="30" clearable :placeholder="t('system.dept.phName')" />
      </el-form-item>
      <el-form-item :label="t('field.status')">
        <el-select v-model="query.status" clearable :placeholder="t('field.status')">
          <el-option v-for="item in NORMAL_OPTIONS" :key="item.value" :label="item.label" :value="item.value" />
        </el-select>
      </el-form-item>
    </SearchBar>

    <section class="mtr-card">
      <TableToolbar :total="total" :loading="loading" @refresh="handleRefresh">
        <el-button v-hasPerm="'system:dept:add'" type="primary" @click="openCreateRoot">
          <el-icon><Plus /></el-icon>
          <span>{{ t('system.dept.addTitle') }}</span>
        </el-button>
        <el-switch
          v-model="expandAll"
          :active-text="t('common.actions.expandAll')"
          :inactive-text="t('common.actions.collapseAll')"
          class="dept__expand-switch"
          @change="setAllExpanded"
        />
      </TableToolbar>

      <ErrorState v-if="loadError" :reason="loadError" @retry="loadList" />
      <template v-else>
        <el-table
          ref="tableRef"
          v-loading="loading"
          :element-loading-text="t('common.loadingText')"
          :data="treeData"
          row-key="deptId"
          :tree-props="{ children: 'children', hasChildren: 'hasChildren' }"
        >
          <el-table-column prop="deptName" :label="t('field.deptName')" width="240">
            <template #default="{ row }">
              <span class="dept__name" :class="{ 'is-disabled': row.status === '1' }">
                <span>{{ row.deptName }}</span>
                <el-tag v-if="row.status === '1'" size="small" type="info">{{ t('status.disabled') }}</el-tag>
              </span>
            </template>
          </el-table-column>
          <el-table-column prop="orderNum" :label="t('field.orderNum')" width="90" align="right" header-align="right" />
          <el-table-column prop="leader" :label="t('field.owner')" min-width="110">
            <template #default="{ row }"><CellText :value="row.leader" /></template>
          </el-table-column>
          <el-table-column prop="phone" :label="t('field.contactPhone')" width="140">
            <template #default="{ row }"><CellText :value="row.phone" /></template>
          </el-table-column>
          <el-table-column prop="status" :label="t('field.status')" width="90" align="center">
            <template #default="{ row }">
              <StatusTag :value="row.status" variant="normal" />
            </template>
          </el-table-column>
          <el-table-column prop="createTime" :label="t('field.createdAt')" width="170" align="center">
            <template #default="{ row }">{{ formatDateTime(row.createTime) }}</template>
          </el-table-column>
          <el-table-column :label="t('common.table.actions')" width="240" fixed="right" align="right">
            <template #default="{ row }">
              <TableActions>
                <TableAction
                  v-if="can('system:dept:add')"
                  :label="t('system.menu.addChild')"
                  icon="Plus"
                  @click="openCreateChild(row)"
                perm="system:dept:add"
                />
                <TableAction
                  v-if="can('system:dept:edit')"
                  :label="t('common.actions.edit')"
                  icon="Edit"
                  @click="openEdit(row)"
                perm="system:dept:edit"
                />
                <TableAction
                  v-if="can('system:dept:remove')"
                  :label="t('common.actions.delete')"
                  icon="Delete"
                  danger
                  @click="doRemove(row)"
                perm="system:dept:remove"
                />
              </TableActions>
            </template>
          </el-table-column>
          <template #empty>
            <EmptyState :description="t('system.user.noDept')">
              <el-button v-hasPerm="'system:dept:add'" type="primary" @click="openCreateRoot">{{ t('system.dept.addTitle') }}</el-button>
            </EmptyState>
          </template>
        </el-table>
      </template>
    </section>

    <!-- 新增 / 编辑部门 -->
    <el-dialog
      v-model="formVisible"
      :title="formMode === 'create' ? t('system.dept.addTitle') : t('system.dept.editTitle')"
      width="600px"
      top="15vh"
      :close-on-click-modal="false"
      destroy-on-close
      :before-close="handleFormBeforeClose"
    >
      <el-form ref="formRef" :model="form" :rules="formRules" label-width="96px" scroll-to-error>
        <el-form-item :label="t('field.parentDept')" prop="parentId">
          <el-tree-select
            v-model="form.parentId"
            :data="parentOptions"
            :props="{ label: 'deptName', children: 'children', disabled: 'disabled' }"
            node-key="deptId"
            check-strictly
            default-expand-all
            :placeholder="t('system.dept.phParent')"
            class="dept__full"
          />
        </el-form-item>
        <el-form-item :label="t('field.deptName')" prop="deptName">
          <el-input v-model="form.deptName" maxlength="30" :placeholder="t('system.tenant.nameLenHint')" />
        </el-form-item>
        <el-form-item :label="t('field.orderNum')" prop="orderNum">
          <el-input-number v-model="form.orderNum" :min="0" controls-position="right" />
        </el-form-item>
        <el-form-item :label="t('field.owner')" prop="leader">
          <el-input v-model="form.leader" maxlength="30" :placeholder="t('system.dept.phOwner')" />
        </el-form-item>
        <el-form-item :label="t('field.contactPhone')" prop="phone">
          <el-input v-model="form.phone" maxlength="20" :placeholder="t('system.tenant.phContactPhone')" />
        </el-form-item>
        <el-form-item :label="t('field.email')" prop="email">
          <el-input v-model="form.email" maxlength="50" :placeholder="t('system.user.phEmail')" />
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
import StatusTag from '@/components/StatusTag.vue'
import EmptyState from '@/components/EmptyState.vue'
import CellText from '@/components/CellText.vue'
import ErrorState from '@/components/ErrorState.vue'
import { deptTree, createDept, updateDept, removeDept } from '@/api/dept'
import { EMPTY_TEXT, formatDateTime } from '@/utils/format'
import { NORMAL_OPTIONS } from '@/utils/constants'
import { requiredText, emailValidator } from '@/utils/validate'
import { notifySuccess, onNeedRefresh } from '@/utils/request'
import { useUserStore } from '@/stores/user'

const userStore = useUserStore()
const query = reactive({ deptName: '', status: '' })

/** 权限判定（TableAction / 下拉项使用；v-hasPerm 只用于原生元素，见 ui-spec §7.1） */
const can = (code) => userStore.hasPerm(code)

const treeData = ref([])
const total = ref(0)
const loading = ref(false)
const loadError = ref('')
const expandAll = ref(false)
const tableRef = ref()
let firstLoaded = false
let unsubscribe = null

function countNodes(nodes) {
  return (nodes || []).reduce((acc, node) => acc + 1 + countNodes(node.children), 0)
}

function collectExpandable(nodes, acc = []) {
  ;(nodes || []).forEach((node) => {
    if (Array.isArray(node.children) && node.children.length > 0) {
      acc.push(node.deptId)
      collectExpandable(node.children, acc)
    }
  })
  return acc
}

async function loadList() {
  loading.value = true
  loadError.value = ''
  try {
    const params = {}
    if (query.deptName) params.deptName = query.deptName.trim()
    if (query.status) params.status = query.status
    const data = await deptTree(params, { pageLevel: !firstLoaded })
    treeData.value = Array.isArray(data) ? data : []
    total.value = countNodes(treeData.value)
    firstLoaded = true
  } catch (e) {
    loadError.value = e?.msg || t('error.network')
    treeData.value = []
    total.value = 0
  } finally {
    loading.value = false
  }
}

function handleQuery() {
  loadList()
}

function handleReset() {
  query.deptName = ''
  query.status = ''
  loadList()
}

function handleRefresh() {
  loadList().then(() => {
    if (!loadError.value) notifySuccess(t('common.messages.refreshSuccess'))
  })
}

/** 展开/收起全部：命令式控制（普通 tree-props 树不支持受控展开） */
function setAllExpanded(expand) {
  const table = tableRef.value
  if (!table) return
  const walk = (nodes) => {
    ;(nodes || []).forEach((node) => {
      if (Array.isArray(node.children) && node.children.length > 0) {
        table.toggleRowExpansion(node, !!expand)
        walk(node.children)
      }
    })
  }
  walk(treeData.value)
}



/* ---------------- 上级部门选项（编辑时自身及子孙禁用，防环） ---------------- */
const parentOptions = computed(() => {
  const build = (nodes, disabledBranch) =>
    (nodes || []).map((node) => {
      const disabled = disabledBranch || (formMode.value === 'edit' && node.deptId === form.deptId)
      return {
        deptId: node.deptId,
        deptName: node.deptName,
        status: node.status,
        disabled,
        children: build(node.children, disabled)
      }
    })
  return [{ deptId: 0, deptName: t('field.rootCategory'), disabled: false, children: build(treeData.value, false) }]
})

/* ---------------- 新增 / 编辑 ---------------- */
const formVisible = ref(false)
const formMode = ref('create')
const submitting = ref(false)
const formRef = ref()

const form = reactive({
  deptId: null,
  parentId: 0,
  deptName: '',
  orderNum: 0,
  leader: '',
  phone: '',
  email: '',
  status: '0'
})

const formRules = {
  parentId: [{ required: true, message: t('system.dept.parentInvalid'), trigger: 'change' }],
  deptName: [{ required: true, message: requiredText('deptName'), trigger: 'blur' }],
  orderNum: [{ required: true, message: t('validate.orderNumInteger'), trigger: 'blur' }],
  leader: [{ max: 30, message: t('system.dept.ownerMax'), trigger: 'blur' }],
  phone: [{ max: 20, message: t('system.tenant.contactPhoneMax'), trigger: 'blur' }],
  email: [{ validator: emailValidator, trigger: 'blur' }]
}

function resetForm() {
  form.deptId = null
  form.parentId = 0
  form.deptName = ''
  form.orderNum = 0
  form.leader = ''
  form.phone = ''
  form.email = ''
  form.status = '0'
}

function openCreateRoot() {
  resetForm()
  formMode.value = 'create'
  form.parentId = 0
  formVisible.value = true
}

function openCreateChild(row) {
  resetForm()
  formMode.value = 'create'
  form.parentId = row.deptId
  formVisible.value = true
}

function openEdit(row) {
  resetForm()
  formMode.value = 'edit'
  form.deptId = row.deptId
  form.parentId = row.parentId ?? 0
  form.deptName = row.deptName || ''
  form.orderNum = Number(row.orderNum || 0)
  form.leader = row.leader || ''
  form.phone = row.phone || ''
  form.email = row.email || ''
  form.status = String(row.status ?? '0')
  formVisible.value = true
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
    const payload = {
      parentId: form.parentId,
      deptName: form.deptName.trim(),
      orderNum: Number(form.orderNum || 0),
      leader: form.leader || null,
      phone: form.phone || null,
      email: form.email || null,
      status: form.status
    }
    if (formMode.value === 'create') {
      await createDept(payload)
      notifySuccess(t('common.messages.createSuccess'))
    } else {
      await updateDept({ deptId: form.deptId, ...payload })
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
    await ElMessageBox.confirm(t('system.dept.confirmDelete', { name: row.deptName }), t('common.messages.tip'), {
      type: 'warning',
      confirmButtonText: t('common.actions.confirm'),
      cancelButtonText: t('common.actions.cancel'),
      confirmButtonClass: 'el-button--danger'
    })
  } catch (e) {
    return
  }
  try {
    await removeDept(row.deptId)
    notifySuccess(t('common.messages.deleteSuccess'))
    loadList()
  } catch (e) {
    /* 统一处理 */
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
.dept__expand-switch {
  margin-left: var(--mtr-space-2);
}

.dept__name {
  display: inline-flex;
  align-items: center;
  gap: var(--mtr-space-1);
}

.dept__name.is-disabled {
  color: var(--mtr-text-placeholder);
}

.dept__full {
  width: 100%;
}
</style>
