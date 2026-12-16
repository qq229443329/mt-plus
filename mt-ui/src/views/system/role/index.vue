<template>
  <div class="page-container">
    <SearchBar :loading="loading" @query="handleQuery" @reset="handleReset">
      <el-form-item :label="t('field.roleName')">
        <el-input v-model="query.roleName" maxlength="30" clearable :placeholder="t('system.role.phName')" />
      </el-form-item>
      <el-form-item :label="t('field.roleKey')">
        <el-input v-model="query.roleKey" maxlength="100" clearable :placeholder="t('system.role.phKey')" />
      </el-form-item>
      <el-form-item :label="t('field.status')">
        <el-select v-model="query.status" clearable :placeholder="t('field.status')">
          <el-option v-for="item in NORMAL_OPTIONS" :key="item.value" :label="item.label" :value="item.value" />
        </el-select>
      </el-form-item>
    </SearchBar>

    <section class="mtr-card">
      <TableToolbar :total="total" :loading="loading" @refresh="handleRefresh">
        <el-button v-hasPerm="'system:role:add'" type="primary" @click="openCreate">
          <el-icon><Plus /></el-icon>
          <span>{{ t('system.role.addTitle') }}</span>
        </el-button>
      </TableToolbar>

      <ErrorState v-if="loadError" :reason="loadError" @retry="loadList" />
      <template v-else>
        <el-table
          v-loading="loading"
          :element-loading-text="t('common.loadingText')"
          :data="list"
          row-key="roleId"
          :default-sort="{ prop: 'createTime', order: 'descending' }"
          @sort-change="handleSortChange"
        >
          <el-table-column prop="roleName" :label="t('field.roleName')" min-width="200" show-overflow-tooltip>
            <template #default="{ row }">
              <span>{{ row.roleName }}</span>
              <el-tag v-if="row.isTemplate" size="small" type="warning" class="role__tag">{{ t('status.template') }}</el-tag>
              <el-tag v-if="row.roleKey === 'super_admin'" size="small" type="info" class="role__tag">{{ t('status.builtin') }}</el-tag>
            </template>
          </el-table-column>
          <el-table-column prop="roleKey" :label="t('field.roleKey')" min-width="140" show-overflow-tooltip>
            <template #default="{ row }">
              <span class="mono">{{ row.roleKey }}</span>
            </template>
          </el-table-column>
          <el-table-column prop="roleSort" :label="t('field.orderNum')" width="100" align="right" header-align="right" sortable="custom" />
          <el-table-column prop="dataScope" :label="t('field.dataScope')" width="120">
            <template #default="{ row }"><CellText :value="DATA_SCOPE_MAP[row.dataScope]" /></template>
          </el-table-column>
          <el-table-column prop="userCount" :label="t('field.userCount')" width="100" align="right" header-align="right" sortable="custom">
            <template #default="{ row }">{{ toThousands(row.userCount ?? 0) }}</template>
          </el-table-column>
          <el-table-column prop="status" :label="t('field.status')" width="90" align="center">
            <template #default="{ row }">
              <StatusTag :value="row.status" variant="normal" />
            </template>
          </el-table-column>
          <el-table-column prop="createTime" :label="t('field.createdAt')" width="190" align="center" sortable="custom">
            <template #default="{ row }">{{ formatDateTime(row.createTime) }}</template>
          </el-table-column>
          <el-table-column :label="t('common.table.actions')" width="260" fixed="right" align="right">
            <template #default="{ row }">
              <TableActions>
                <TableAction
                  v-if="can('system:role:edit')"
                  :label="t('common.actions.edit')"
                  icon="Edit"
                  @click="openEdit(row)"
                perm="system:role:edit"
                />
                <TableAction
                  v-if="row.roleKey !== 'super_admin' && can('system:role:assignMenu')"
                  :label="t('system.role.grant')"
                  icon="Select"
                  @click="openAssignMenu(row)"
                perm="system:role:assignMenu"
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

    <!-- 新增 / 编辑角色 -->
    <el-dialog
      v-model="formVisible"
      :title="formMode === 'create' ? t('system.role.addTitle') : t('system.role.editTitle')"
      width="600px"
      top="15vh"
      :close-on-click-modal="false"
      destroy-on-close
      :before-close="handleFormBeforeClose"
    >
      <el-form ref="formRef" :model="form" :rules="formRules" label-width="96px" scroll-to-error>
        <el-form-item :label="t('field.roleName')" prop="roleName">
          <el-input v-model="form.roleName" maxlength="30" :placeholder="t('system.tenant.nameLenHint')" />
        </el-form-item>
        <el-form-item :label="t('field.roleKey')" prop="roleKey">
          <el-input
            v-model="form.roleKey"
            maxlength="100"
            :disabled="formMode === 'edit' && form.roleKey === 'super_admin'"
            :placeholder="t('system.role.keyHint')"
          />
        </el-form-item>
        <el-form-item :label="t('field.orderNum')" prop="roleSort">
          <el-input-number v-model="form.roleSort" :min="0" :step="1" controls-position="right" />
        </el-form-item>
        <el-form-item :label="t('field.status')" prop="status">
          <el-radio-group v-model="form.status" :disabled="formMode === 'edit' && form.roleKey === 'super_admin'">
            <el-radio value="0">{{ t('status.normal') }}</el-radio>
            <el-radio value="1">{{ t('status.disabled') }}</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item :label="t('field.remark')" prop="remark">
          <el-input v-model="form.remark" type="textarea" :rows="3" maxlength="500" show-word-limit />
        </el-form-item>
      </el-form>
      <el-alert
        v-if="formMode === 'create'"
        type="info"
        :closable="false"
        show-icon
        :title="t('system.role.addHint')"
      />
      <template #footer>
        <el-button :disabled="submitting" @click="formVisible = false">{{ t('common.actions.cancel') }}</el-button>
        <el-button type="primary" :loading="submitting" :disabled="submitting" @click="submitForm">{{ t('common.actions.save') }}</el-button>
      </template>
    </el-dialog>

    <!-- 菜单授权抽屉（F-33、§4.3） -->
    <el-drawer
      v-model="menuVisible"
      :title="t('system.role.grant')"
      size="560px"
      direction="rtl"
      :close-on-click-modal="false"
      :before-close="handleMenuBeforeClose"
    >
      <div class="role__auth-toolbar">
        <el-button size="small" @click="toggleCheckAll">
          {{ allChecked ? t('common.actions.selectNone') : t('common.actions.selectAll') }}
        </el-button>
        <span class="role__auth-switch">
          <span>{{ t('system.role.parentChildLink') }}</span>
          <el-switch v-model="checkStrictlyOff" size="small" @change="handleStrictlyChange" />
        </span>
        <span class="role__auth-switch">
          <span>{{ t('common.actions.expandCollapse') }}</span>
          <el-switch v-model="expandAll" size="small" @change="handleExpandChange" />
        </span>
      </div>
      <div v-loading="menuLoading" class="role__auth-tree">
        <el-tree
          ref="menuTreeRef"
          :data="menuTreeData"
          show-checkbox
          node-key="menuId"
          :check-strictly="!checkStrictlyOff"
          :default-expand-all="expandAll"
          :props="{ label: 'menuName', children: 'children' }"
          @check="handleTreeCheck"
        >
          <template #default="{ data }">
            <span class="role__auth-node">
              <span>{{ data.menuName }}</span>
              <el-tag size="small" :type="MENU_TYPE_MAP[data.menuType]?.type || 'info'">
                {{ MENU_TYPE_MAP[data.menuType]?.label || data.menuType }}
              </el-tag>
              <span v-if="data.perms" class="mono role__auth-perms">{{ data.perms }}</span>
            </span>
          </template>
        </el-tree>
        <EmptyState v-if="!menuLoading && menuTreeData.length === 0" :description="t('system.role.noMenus')" />
      </div>
      <template #footer>
        <el-button :disabled="menuSubmitting" @click="closeMenuDrawer">{{ t('common.actions.cancel') }}</el-button>
        <el-button type="primary" :loading="menuSubmitting" :disabled="menuSubmitting" @click="submitMenus">
          {{ t('common.actions.save') }}
        </el-button>
      </template>
    </el-drawer>

    <!-- 数据范围弹窗（F-34、§4.4） -->
    <el-dialog
      v-model="scopeVisible"
      :title="t('field.dataScope')"
      width="560px"
      top="15vh"
      :close-on-click-modal="false"
      destroy-on-close
      :before-close="handleScopeBeforeClose"
    >
      <el-radio-group v-model="scopeForm.dataScope" class="role__scope-radios" @change="handleScopeChange">
        <el-radio v-for="item in DATA_SCOPE_OPTIONS" :key="item.value" :value="item.value" class="role__scope-radio">
          {{ item.label }}
        </el-radio>
      </el-radio-group>
      <el-alert
        type="info"
        :closable="false"
        show-icon
        :title="currentScopeDesc"
        class="role__scope-alert"
      />
      <div v-if="scopeForm.dataScope === '2'" class="role__scope-tree">
        <el-input v-model="deptKeyword" :placeholder="t('system.user.searchDept')" clearable maxlength="30" class="role__scope-search" />
        <el-tree
          ref="deptTreeRef"
          :data="deptTreeData"
          show-checkbox
          node-key="deptId"
          :check-strictly="false"
          :props="{ label: 'deptName', children: 'children' }"
          :filter-node-method="filterDeptNode"
        />
        <p v-if="scopeError" class="role__scope-error">{{ scopeError }}</p>
      </div>
      <template #footer>
        <el-button :disabled="scopeSubmitting" @click="scopeVisible = false">{{ t('common.actions.cancel') }}</el-button>
        <el-button type="primary" :loading="scopeSubmitting" :disabled="scopeSubmitting" @click="submitScope">
          {{ t('common.actions.save') }}
        </el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { useI18n } from 'vue-i18n'

const { t } = useI18n()

import { computed, nextTick, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { useDebounceFn } from '@vueuse/core'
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
import { menuTree } from '@/api/menu'
import { deptTree } from '@/api/dept'
import {
  pageRole,
  createRole,
  updateRole,
  updateRoleStatus,
  removeRole,
  getRoleMenus,
  saveRoleMenus,
  getRoleDataScope,
  saveRoleDataScope
} from '@/api/role'
import { EMPTY_TEXT, formatDateTime, toThousands } from '@/utils/format'
import { DATA_SCOPE_MAP, DATA_SCOPE_OPTIONS, MENU_TYPE_MAP, NORMAL_OPTIONS } from '@/utils/constants'
import { PATTERN, requiredText } from '@/utils/validate'
import { notifySuccess, onNeedRefresh } from '@/utils/request'
import { useUserStore } from '@/stores/user'

const userStore = useUserStore()
/** 权限判定（el-dropdown-item 根是组件，v-hasPerm 在其上不生效） */
const can = (code) => userStore.hasPerm(code)
/** 行内「更多」下拉项（按权限 + 内置角色限制动态生成；空数组时下拉不渲染） */
function rowMoreItems(row) {
  const items = []
  if (row.roleKey === 'super_admin') return items
  if (can('system:role:dataScope')) {
    items.push({ label: t('field.dataScope'), icon: 'Filter', command: 'dataScope', perm: 'system:role:dataScope' })
  }
  if (can('system:role:status')) {
    items.push({
      label: row.status === '0' ? t('status.disabled') : t('status.enabled'),
      icon: 'SwitchButton',
      command: 'status',
      perm: 'system:role:status'
    })
  }
  if (can('system:role:remove')) {
    items.push({
      label: t('common.actions.delete'),
      icon: 'Delete',
      command: 'remove',
      perm: 'system:role:remove',
      danger: true,
      divided: true
    })
  }
  return items
}

const query = reactive({
  roleName: '',
  roleKey: '',
  status: '',
  pageNum: 1,
  pageSize: 10,
  orderBy: 'createTime',
  orderDirection: 'desc'
})

const hasCondition = computed(() => !!(query.roleName || query.roleKey || query.status))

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
    if (query.roleName) params.roleName = query.roleName.trim()
    if (query.roleKey) params.roleKey = query.roleKey.trim()
    if (query.status) params.status = query.status
    const data = await pageRole(params, { pageLevel: !firstLoaded })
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
  query.roleName = ''
  query.roleKey = ''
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

/* ---------------- 新增 / 编辑 ---------------- */
const formVisible = ref(false)
const formMode = ref('create')
const submitting = ref(false)
const formRef = ref()

const form = reactive({
  roleId: null,
  roleName: '',
  roleKey: '',
  roleSort: 0,
  status: '0',
  remark: ''
})

const formRules = {
  roleName: [{ required: true, message: requiredText('roleName'), trigger: 'blur' }],
  roleKey: [
    { required: true, message: requiredText('roleKey'), trigger: 'blur' },
    { pattern: PATTERN.roleKey, message: t('validate.roleKeyPattern'), trigger: 'blur' }
  ],
  roleSort: [{ required: true, message: t('validate.orderNumInteger'), trigger: 'blur' }],
  remark: [{ max: 500, message: t('system.tenant.remarkMax'), trigger: 'blur' }]
}

function resetForm() {
  form.roleId = null
  form.roleName = ''
  form.roleKey = ''
  form.roleSort = 0
  form.status = '0'
  form.remark = ''
}

function openCreate() {
  resetForm()
  formMode.value = 'create'
  formVisible.value = true
}

function openEdit(row) {
  resetForm()
  formMode.value = 'edit'
  form.roleId = row.roleId
  form.roleName = row.roleName || ''
  form.roleKey = row.roleKey || ''
  form.roleSort = Number(row.roleSort || 0)
  form.status = String(row.status ?? '0')
  form.remark = row.remark || ''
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
    if (formMode.value === 'create') {
      await createRole({
        roleName: form.roleName.trim(),
        roleKey: form.roleKey.trim(),
        roleSort: Number(form.roleSort || 0),
        status: form.status,
        remark: form.remark || null
      })
      notifySuccess(t('common.messages.createSuccess'))
      query.pageNum = 1
    } else {
      const payload = {
        roleId: form.roleId,
        roleName: form.roleName.trim(),
        roleSort: Number(form.roleSort || 0),
        remark: form.remark || null
      }
      // super_admin 的 roleKey / status 不可修改（F-31 规则 1）
      if (form.roleKey !== 'super_admin') {
        payload.roleKey = form.roleKey.trim()
        payload.status = form.status
      }
      await updateRole(payload)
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

/* ---------------- 菜单授权 ---------------- */
const menuVisible = ref(false)
const menuLoading = ref(false)
const menuSubmitting = ref(false)
const menuTreeRef = ref()
const menuTreeData = ref([])
const expandAll = ref(false)
const checkStrictlyOff = ref(true)
const allChecked = ref(false)
const currentRoleId = ref(null)
const initialChecked = ref([])

async function openAssignMenu(row) {
  currentRoleId.value = row.roleId
  menuVisible.value = true
  menuLoading.value = true
  menuTreeData.value = []
  expandAll.value = false
  checkStrictlyOff.value = true
  try {
    const [tree, granted] = await Promise.all([menuTree(), getRoleMenus(row.roleId)])
    menuTreeData.value = Array.isArray(tree) ? tree : []
    const menuIds = Array.isArray(granted?.menuIds) ? granted.menuIds : []
    await nextTick()
    // 回显规则：只对叶子节点 setCheckedKeys，父节点由组件按子节点推导（§4.3）
    const leafIds = collectLeafIds(menuIds, menuTreeData.value)
    menuTreeRef.value?.setCheckedKeys(leafIds)
    initialChecked.value = currentCheckedIds()
  } catch (e) {
    menuVisible.value = false
  } finally {
    menuLoading.value = false
  }
}

function collectLeafIds(ids, tree) {
  const childMap = new Map()
  const walk = (nodes) => {
    nodes.forEach((node) => {
      childMap.set(node.menuId, Array.isArray(node.children) ? node.children.length : 0)
      if (node.children) walk(node.children)
    })
  }
  walk(tree || [])
  const idSet = new Set(ids)
  return ids.filter((id) => (childMap.get(id) || 0) === 0 && idSet.has(id))
}

function collectAllIds(tree, acc = []) {
  ;(tree || []).forEach((node) => {
    acc.push(node.menuId)
    if (node.children) collectAllIds(node.children, acc)
  })
  return acc
}

function collectAncestors(ids, tree) {
  const parentMap = new Map()
  const walk = (nodes, parentId) => {
    nodes.forEach((node) => {
      parentMap.set(node.menuId, parentId)
      if (node.children) walk(node.children, node.menuId)
    })
  }
  walk(tree || [], 0)
  const result = new Set(ids)
  ids.forEach((id) => {
    let parent = parentMap.get(id)
    while (parent) {
      result.add(parent)
      parent = parentMap.get(parent)
    }
  })
  return Array.from(result)
}

function currentCheckedIds() {
  const tree = menuTreeRef.value
  if (!tree) return []
  return [...tree.getCheckedKeys(), ...tree.getHalfCheckedKeys()]
}

function handleTreeCheck() {
  allChecked.value = currentCheckedIds().length === collectAllIds(menuTreeData.value).length
}

/** el-tree 无内置全展开 API：逐节点操作 */
function handleExpandChange(value) {
  const tree = menuTreeRef.value
  if (!tree) return
  Object.values(tree.store.nodesMap || {}).forEach((node) => {
    node.expanded = !!value
  })
}

function toggleCheckAll() {
  const tree = menuTreeRef.value
  if (!tree) return
  if (allChecked.value) {
    tree.setCheckedKeys([])
    allChecked.value = false
  } else {
    tree.setCheckedKeys(collectAllIds(menuTreeData.value))
    allChecked.value = true
  }
}

function handleStrictlyChange() {
  // 切换联动模式后按当前勾选重设，保持语义一致
  const ids = currentCheckedIds()
  nextTick(() => {
    menuTreeRef.value?.setCheckedKeys(checkStrictlyOff.value ? collectLeafIds(ids, menuTreeData.value) : ids)
  })
}

function handleMenuBeforeClose(done) {
  if (menuSubmitting.value) return
  const changed = JSON.stringify([...currentCheckedIds()].sort()) !== JSON.stringify([...initialChecked.value].sort())
  if (!changed) {
    done()
    return
  }
  ElMessageBox.confirm(t('system.role.confirmDiscardGrant'), t('common.messages.tip'), {
    type: 'warning',
    confirmButtonText: t('common.actions.confirm'),
    cancelButtonText: t('common.actions.cancel')
  })
    .then(() => done())
    .catch(() => {})
}

function closeMenuDrawer() {
  handleMenuBeforeClose(() => {
    menuVisible.value = false
  })
}

async function submitMenus() {
  const tree = menuTreeRef.value
  if (!tree) return
  let ids = [...tree.getCheckedKeys(), ...tree.getHalfCheckedKeys()]
  if (!checkStrictlyOff.value) ids = collectAncestors(ids, menuTreeData.value)
  menuSubmitting.value = true
  try {
    await saveRoleMenus(currentRoleId.value, ids)
    initialChecked.value = currentCheckedIds()
    notifySuccess(t('system.role.grantSaved'))
    menuVisible.value = false
    loadList()
  } catch (e) {
    /* 抽屉保持打开 */
  } finally {
    menuSubmitting.value = false
  }
}

/* ---------------- 数据范围 ---------------- */
const scopeVisible = ref(false)
const scopeSubmitting = ref(false)
const scopeError = ref('')
const deptTreeData = ref([])
const deptTreeRef = ref()
const deptKeyword = ref('')
const currentRoleName = ref('')
const scopeForm = reactive({ dataScope: '5', deptIds: [] })

const currentScopeDesc = computed(() => {
  const hit = DATA_SCOPE_OPTIONS.find((item) => item.value === scopeForm.dataScope)
  return hit ? hit.desc : ''
})

const filterDeptNode = (value, data) => {
  if (!value) return true
  return String(data.deptName || '').includes(value)
}

const applyDeptFilter = useDebounceFn(() => {
  deptTreeRef.value?.filter(deptKeyword.value)
}, 300)

watch(deptKeyword, () => applyDeptFilter())

async function openDataScope(row) {
  currentRoleId.value = row.roleId
  currentRoleName.value = row.roleName
  scopeError.value = ''
  scopeVisible.value = true
  scopeForm.dataScope = '5'
  scopeForm.deptIds = []
  try {
    const [scope, tree] = await Promise.all([getRoleDataScope(row.roleId), deptTree()])
    deptTreeData.value = Array.isArray(tree) ? tree : []
    scopeForm.dataScope = String(scope?.dataScope || '5')
    scopeForm.deptIds = Array.isArray(scope?.deptIds) ? scope.deptIds : []
    await nextTick()
    if (scopeForm.dataScope === '2') deptTreeRef.value?.setCheckedKeys(scopeForm.deptIds)
  } catch (e) {
    scopeVisible.value = false
  }
}

function handleScopeChange(value) {
  scopeError.value = ''
  if (value === '2') {
    nextTick(() => deptTreeRef.value?.setCheckedKeys(scopeForm.deptIds))
  } else {
    scopeForm.deptIds = []
    deptTreeRef.value?.setCheckedKeys([])
  }
}

function handleScopeBeforeClose(done) {
  if (scopeSubmitting.value) return
  done()
}

async function submitScope() {
  scopeError.value = ''
  let deptIds = []
  if (scopeForm.dataScope === '2') {
    deptIds = deptTreeRef.value?.getCheckedKeys() || []
    if (deptIds.length === 0) {
      scopeError.value = t('system.role.scopeRequired')
      return
    }
  }
  scopeSubmitting.value = true
  try {
    await saveRoleDataScope(currentRoleId.value, scopeForm.dataScope, deptIds)
    notifySuccess(t('system.role.scopeSaved'))
    scopeVisible.value = false
    loadList()
  } catch (e) {
    /* 统一处理 */
  } finally {
    scopeSubmitting.value = false
  }
}

/* ---------------- 行操作 ---------------- */
async function handleRowCommand(command, row) {
  if (command === 'dataScope') return openDataScope(row)
  if (command === 'status') return doToggleStatus(row)
  if (command === 'remove') return doRemove(row)
}

async function doToggleStatus(row) {
  const nextStatus = row.status === '0' ? '1' : '0'
  const text =
    nextStatus === '1'
      ? t('system.role.confirmDisable', { name: row.roleName })
      : t('system.role.confirmEnable', { name: row.roleName })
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
    await updateRoleStatus(row.roleId, nextStatus)
    notifySuccess(t('common.messages.success'))
    loadList()
  } catch (e) {
    /* 统一处理 */
  }
}

async function doRemove(row) {
  const count = Number(row.userCount || 0)
  try {
    await ElMessageBox.confirm(
      t('system.role.confirmDelete', { count: count }),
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
    await removeRole(row.roleId)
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
.role__tag {
  margin-left: var(--mtr-space-1);
}

.role__auth-toolbar {
  display: flex;
  align-items: center;
  gap: var(--mtr-space-2);
  margin-bottom: var(--mtr-space-3);
  flex-wrap: wrap;
}

.role__auth-switch {
  display: inline-flex;
  align-items: center;
  gap: var(--mtr-space-1);
  font: var(--mtr-font-xs);
  color: var(--mtr-text-secondary);
}

.role__auth-tree {
  max-height: calc(100vh - 260px);
  overflow: auto;
  border: var(--mtr-border-width) solid var(--mtr-border-light);
  border-radius: var(--mtr-radius-md);
  padding: var(--mtr-space-2);
}

.role__auth-node {
  display: inline-flex;
  align-items: center;
  gap: var(--mtr-space-2);
}

.role__auth-perms {
  font-size: var(--mtr-font-size-xs);
  color: var(--mtr-text-placeholder);
}

.role__scope-radios {
  display: flex;
  flex-direction: column;
  gap: var(--mtr-space-2);
  align-items: flex-start;
}

.role__scope-radio {
  height: 32px;
  margin-right: 0;
}

.role__scope-alert {
  margin: var(--mtr-space-3) 0;
}

.role__scope-tree {
  border: var(--mtr-border-width) solid var(--mtr-border-light);
  border-radius: var(--mtr-radius-md);
  padding: var(--mtr-space-2);
  max-height: 320px;
  overflow: auto;
}

.role__scope-search {
  margin-bottom: var(--mtr-space-2);
}

.role__scope-error {
  font: var(--mtr-font-xs);
  color: var(--mtr-danger);
  margin-top: var(--mtr-space-2);
}
</style>
