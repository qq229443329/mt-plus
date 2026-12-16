<template>
  <div class="page-container">
    <SearchBar :loading="loading" @query="handleQuery" @reset="handleReset">
      <el-form-item :label="t('field.menuName')">
        <el-input v-model="query.menuName" maxlength="50" clearable :placeholder="t('system.menu.phName')" />
      </el-form-item>
      <el-form-item :label="t('field.status')">
        <el-select v-model="query.status" clearable :placeholder="t('field.status')">
          <el-option v-for="item in NORMAL_OPTIONS" :key="item.value" :label="item.label" :value="item.value" />
        </el-select>
      </el-form-item>
    </SearchBar>

    <section class="mtr-card">
      <TableToolbar :total="total" :loading="loading" @refresh="handleRefresh">
        <el-button v-hasPerm="'system:menu:add'" type="primary" @click="openCreateRoot">
          <el-icon><Plus /></el-icon>
          <span>{{ t('system.menu.addRoot') }}</span>
        </el-button>
        <el-switch
          v-model="expandAll"
          :active-text="t('common.actions.expandAll')"
          :inactive-text="t('common.actions.collapseAll')"
          class="menu__expand-switch"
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
          row-key="menuId"
          :tree-props="{ children: 'children', hasChildren: 'hasChildren' }"
        >
          <el-table-column prop="menuName" :label="t('field.menuName')" min-width="190">
            <template #default="{ row }">
              <span class="menu__name">
                <el-icon v-if="row.menuType !== 'F' && row.icon" :size="14">
                  <component :is="row.icon" />
                </el-icon>
                <span>{{ row.menuName }}</span>
              </span>
            </template>
          </el-table-column>
          <el-table-column prop="menuType" :label="t('field.type')" width="90" align="center">
            <template #default="{ row }">
              <el-tag size="small" :type="MENU_TYPE_MAP[row.menuType]?.type || 'info'">
                {{ MENU_TYPE_MAP[row.menuType]?.label || row.menuType }}
              </el-tag>
            </template>
          </el-table-column>
          <el-table-column prop="path" :label="t('field.path')" width="150" show-overflow-tooltip>
            <template #default="{ row }">
              <span class="mono"><CellText :value="row.path" /></span>
            </template>
          </el-table-column>
          <el-table-column prop="component" :label="t('field.component')" min-width="160" show-overflow-tooltip>
            <template #default="{ row }">
              <span class="mono"><CellText :value="row.component" /></span>
            </template>
          </el-table-column>
          <el-table-column prop="perms" :label="t('field.perms')" min-width="150">
            <template #default="{ row }">
              <el-tooltip v-if="row.perms" :content="row.perms" placement="top">
                <span class="mono menu__perms">{{ row.perms }}</span>
              </el-tooltip>
              <span v-else><span class="text-empty">—</span></span>
            </template>
          </el-table-column>
          <el-table-column prop="orderNum" :label="t('field.sort')" width="80" align="right" header-align="right" />
          <el-table-column prop="visible" :label="t('status.show')" width="80" align="center">
            <template #default="{ row }">
              <StatusTag :value="row.visible" variant="visible" />
            </template>
          </el-table-column>
          <el-table-column prop="status" :label="t('field.status')" width="80" align="center">
            <template #default="{ row }">
              <StatusTag :value="row.status" variant="normal" />
            </template>
          </el-table-column>
          <el-table-column :label="t('common.table.actions')" width="220" fixed="right" align="right">
            <template #default="{ row }">
              <TableActions>
                <TableAction
                  v-if="row.menuType !== 'F' && can('system:menu:add')"
                  :label="t('common.actions.add')"
                  icon="Plus"
                  @click="openCreateChild(row)"
                perm="system:menu:add"
                />
                <TableAction
                  v-if="can('system:menu:edit')"
                  :label="t('common.actions.edit')"
                  icon="Edit"
                  @click="openEdit(row)"
                perm="system:menu:edit"
                />
                <TableAction
                  v-if="hasChildren(row) && can('system:menu:remove')"
                  :label="t('common.actions.delete')"
                  icon="Delete"
                  danger
                  disabled
                  :tooltip="t('system.menu.hasChildren')"
                perm="system:menu:remove"
                />
                <TableAction
                  v-else-if="!isTemplateNode(row) && can('system:menu:remove')"
                  :label="t('common.actions.delete')"
                  icon="Delete"
                  danger
                  @click="doRemove(row)"
                perm="system:menu:remove"
                />
              </TableActions>
            </template>
          </el-table-column>
          <template #empty>
            <EmptyState :description="t('system.menu.noData')" />
          </template>
        </el-table>
      </template>
    </section>

    <!-- 新增 / 编辑菜单 -->
    <el-dialog
      v-model="formVisible"
      :title="formMode === 'create' ? t('system.menu.addTitle') : t('system.menu.editTitle')"
      width="720px"
      top="15vh"
      :close-on-click-modal="false"
      destroy-on-close
      :before-close="handleFormBeforeClose"
    >
      <el-form ref="formRef" :model="form" :rules="formRules" label-width="96px" scroll-to-error>
        <el-row :gutter="16">
          <el-col :span="12">
            <el-form-item :label="t('field.parentMenu')" prop="parentId">
              <el-tree-select
                v-model="form.parentId"
                :data="parentOptions"
                :props="{ label: 'menuName', children: 'children', disabled: 'disabled' }"
                node-key="menuId"
                check-strictly
                default-expand-all
                :placeholder="t('system.menu.phParent')"
                class="menu__full"
              />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item :label="t('field.menuType')" prop="menuType">
              <el-radio-group v-model="form.menuType" :disabled="typeDisabled" @change="handleTypeChange">
                <el-radio value="M">{{ t('status.dir') }}</el-radio>
                <el-radio value="C">{{ t('status.menu') }}</el-radio>
                <el-radio value="F">{{ t('status.button') }}</el-radio>
              </el-radio-group>
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item :label="t('field.menuName')" prop="menuName">
              <el-input v-model="form.menuName" maxlength="50" :placeholder="t('system.menu.phName')" />
            </el-form-item>
          </el-col>
          <el-col v-if="form.menuType !== 'F'" :span="12">
            <el-form-item :label="t('field.path')" prop="path">
              <el-input v-model="form.path" maxlength="200" :placeholder="t('system.menu.pathAbsolute')" />
            </el-form-item>
          </el-col>
          <el-col v-if="form.menuType === 'C'" :span="12">
            <el-form-item :label="t('field.component')" prop="component">
              <el-input v-model="form.component" maxlength="255" :placeholder="t('system.menu.componentHint')" />
            </el-form-item>
          </el-col>
          <el-col v-if="form.menuType !== 'M'" :span="12">
            <el-form-item :label="t('field.perms')" prop="perms">
              <el-input v-model="form.perms" maxlength="100" :placeholder="t('system.menu.permFormat')" />
            </el-form-item>
          </el-col>
          <el-col v-if="form.menuType !== 'F'" :span="12">
            <el-form-item :label="t('field.icon')" prop="icon">
              <IconSelect v-model="form.icon" />
            </el-form-item>
          </el-col>
          <el-col v-if="form.menuType !== 'F'" :span="12">
            <el-form-item :label="t('field.visibleStatus')" prop="visible">
              <el-radio-group v-model="form.visible">
                <el-radio value="0">{{ t('status.show') }}</el-radio>
                <el-radio value="1">{{ t('status.hide') }}</el-radio>
              </el-radio-group>
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item :label="t('field.menuStatus')" prop="status">
              <el-radio-group v-model="form.status">
                <el-radio value="0">{{ t('status.normal') }}</el-radio>
                <el-radio value="1">{{ t('status.disabled') }}</el-radio>
              </el-radio-group>
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item :label="t('field.orderNum')" prop="orderNum">
              <el-input-number v-model="form.orderNum" :min="0" controls-position="right" />
            </el-form-item>
          </el-col>
        </el-row>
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

import { computed, nextTick, onBeforeUnmount, onMounted, reactive, ref } from 'vue'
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
import IconSelect from '@/components/IconSelect.vue'
import { menuTree, createMenu, updateMenu, removeMenu } from '@/api/menu'
import { EMPTY_TEXT } from '@/utils/format'
import { MENU_TYPE_MAP, NORMAL_OPTIONS, VISIBLE_MAP } from '@/utils/constants'
import { PATTERN, requiredText } from '@/utils/validate'
import { notifySuccess, onNeedRefresh } from '@/utils/request'
import { useUserStore } from '@/stores/user'

const userStore = useUserStore()
const query = reactive({ menuName: '', status: '' })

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
      acc.push(node.menuId)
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
    if (query.menuName) params.menuName = query.menuName.trim()
    if (query.status) params.status = query.status
    const data = await menuTree(params, { pageLevel: !firstLoaded })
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
  query.menuName = ''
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



function hasChildren(row) {
  return Array.isArray(row.children) && row.children.length > 0
}

/**
 * 平台模板节点判定（FE-2）：后端 `GET /system/menu/tree` 必定返回 `tenantId`，
 * `tenantId === 0` 即平台模板节点 → 不渲染「删除」按钮（F-39 规则 3）。
 * 「编辑」按钮保留：ui-spec M4 规则明确「tenant_id=0 模板菜单在平台上下文可编辑（影响未来新租户）」；
 * 后端 A0305 仍作为兜底错误处理。
 */
function isTemplateNode(row) {
  if (row?.tenantId === undefined || row?.tenantId === null) return false
  return Number(row.tenantId) === 0
}

/* ---------------- 上级菜单选项（仅 M/C 可选；编辑时自身及子孙禁用） ---------------- */
const parentOptions = computed(() => {
  const build = (nodes, disabledBranch) =>
    (nodes || [])
      .filter((node) => node.menuType !== 'F')
      .map((node) => {
        const disabled = disabledBranch || (formMode.value === 'edit' && node.menuId === form.menuId)
        return {
          menuId: node.menuId,
          menuName: node.menuName,
          disabled,
          children: build(node.children, disabled)
        }
      })
  return [{ menuId: 0, menuName: t('field.rootCategory'), disabled: false, children: build(treeData.value, false) }]
})

/* ---------------- 新增 / 编辑 ---------------- */
const formVisible = ref(false)
const formMode = ref('create')
const submitting = ref(false)
const formRef = ref()
const typeDisabled = ref(false)

const form = reactive({
  menuId: null,
  parentId: 0,
  menuType: 'C',
  menuName: '',
  path: '',
  component: '',
  perms: '',
  icon: '',
  visible: '0',
  status: '0',
  orderNum: 0
})

const formRules = computed(() => ({
  parentId: [{ required: true, message: t('system.menu.parentInvalid'), trigger: 'change' }],
  menuType: [{ required: true, message: t('system.menu.typeInvalid'), trigger: 'change' }],
  menuName: [{ required: true, message: requiredText('menuName'), trigger: 'blur' }],
  path:
    form.menuType === 'F'
      ? []
      : [{ required: true, message: t('system.menu.pathRequired'), trigger: 'blur' }],
  component:
    form.menuType === 'C' ? [{ required: true, message: t('system.menu.componentRequired'), trigger: 'blur' }] : [],
  perms:
    form.menuType === 'M'
      ? []
      : [
          { required: true, message: requiredText('perms'), trigger: 'blur' },
          { pattern: PATTERN.perms, message: t('validate.permsPattern'), trigger: 'blur' }
        ],
  icon: [{ max: 100, message: t('system.menu.iconMax'), trigger: 'change' }],
  orderNum: [{ required: true, message: t('validate.orderNumInteger'), trigger: 'blur' }]
}))

function resetForm() {
  form.menuId = null
  form.parentId = 0
  form.menuType = 'C'
  form.menuName = ''
  form.path = ''
  form.component = ''
  form.perms = ''
  form.icon = ''
  form.visible = '0'
  form.status = '0'
  form.orderNum = 0
  typeDisabled.value = false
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
  form.parentId = row.menuId
  formVisible.value = true
}

function openEdit(row) {
  resetForm()
  formMode.value = 'edit'
  form.menuId = row.menuId
  form.parentId = row.parentId ?? 0
  form.menuType = row.menuType || 'C'
  form.menuName = row.menuName || ''
  form.path = row.path || ''
  form.component = row.component || ''
  form.perms = row.perms || ''
  form.icon = row.icon || ''
  form.visible = String(row.visible ?? '0')
  form.status = String(row.status ?? '0')
  form.orderNum = Number(row.orderNum || 0)
  typeDisabled.value = hasChildren(row)
  formVisible.value = true
}

/** 切换菜单类型：实时重算显隐与必填，并清空被隐藏字段（防脏数据） */
function handleTypeChange(value) {
  if (value === 'F') {
    form.path = ''
    form.component = ''
    form.icon = ''
    form.visible = '0'
  } else if (value === 'M') {
    form.component = ''
    form.perms = ''
  } else {
    form.component = form.component || ''
  }
  nextTick(() => formRef.value?.clearValidate())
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
      menuType: form.menuType,
      menuName: form.menuName.trim(),
      orderNum: Number(form.orderNum || 0),
      status: form.status,
      visible: form.menuType === 'F' ? '0' : form.visible,
      path: form.menuType === 'F' ? null : form.path.trim(),
      component: form.menuType === 'C' ? form.component.trim() : null,
      perms: form.menuType === 'M' ? null : form.perms.trim(),
      icon: form.menuType === 'F' ? null : form.icon || null
    }
    if (formMode.value === 'create') {
      await createMenu(payload)
      notifySuccess(t('common.messages.createSuccess'))
    } else {
      await updateMenu({ menuId: form.menuId, ...payload })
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
    await ElMessageBox.confirm(
      t('system.menu.confirmDelete', { name: row.menuName }),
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
    await removeMenu(row.menuId)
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
.menu__expand-switch {
  margin-left: var(--mtr-space-2);
}

.menu__name {
  display: inline-flex;
  align-items: center;
  gap: var(--mtr-space-1);
}

.menu__perms {
  font-size: var(--mtr-font-size-xs);
  color: var(--mtr-text-secondary);
}

.menu__full {
  width: 100%;
}
</style>
