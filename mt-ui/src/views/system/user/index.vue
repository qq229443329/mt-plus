<template>
  <div class="page-container">
    <div class="user-page">
      <!-- 左侧部门树（可折叠：G5 第三轮，折叠后把 220px 让给表格） -->
      <aside v-if="hasDeptPerm && !appStore.deptTreeCollapsed" class="mtr-card user-page__tree">
        <div class="user-page__tree-head">
          <el-input
            v-model="deptKeyword"
            :placeholder="t('system.user.searchDept')"
            clearable
            maxlength="30"
            class="user-page__tree-search"
          >
            <template #prefix>
              <el-icon><Search /></el-icon>
            </template>
          </el-input>
          <el-tooltip :content="t('system.user.collapseTree')" placement="top">
            <el-button text circle :aria-label="t('system.user.collapseTree')" @click="appStore.toggleDeptTree()">
              <el-icon><Fold /></el-icon>
            </el-button>
          </el-tooltip>
        </div>
        <!-- 「含下级部门」是部门筛选的修饰项，放在部门树顶部（G5 第三轮：不再占用查询区一行） -->
        <el-checkbox
          v-model="query.includeChild"
          :disabled="!query.deptId"
          class="user-page__tree-child"
          @change="handleIncludeChildChange"
        >
          {{ t('system.user.includeChild') }}
        </el-checkbox>
        <div v-loading="deptLoading" class="user-page__tree-body">
          <el-tree
            v-if="deptTreeData.length > 0"
            ref="deptTreeRef"
            :data="deptTreeData"
            :props="{ label: 'deptName', children: 'children' }"
            node-key="deptId"
            default-expand-all
            highlight-current
            :expand-on-click-node="false"
            :filter-node-method="filterDeptNode"
            @node-click="handleDeptClick"
          >
            <template #default="{ data }">
              <span class="user-page__tree-node" :class="{ 'is-disabled': data.status === '1' }">
                <span>{{ data.deptName }}</span>
                <el-tag v-if="data.status === '1'" size="small" type="info">{{ t('status.disabled') }}</el-tag>
              </span>
            </template>
          </el-tree>
          <el-empty v-else :image-size="72" :description="t('system.user.noDept')">
            <el-button v-hasPerm="'system:dept:add'" link type="primary" @click="goDept">{{ t('system.dept.addTitle') }}</el-button>
          </el-empty>
        </div>
      </aside>

      <!-- 右侧列表 -->
      <div class="user-page__main">
        <SearchBar :input-width="'180px'" :loading="loading" @query="handleQuery" @reset="handleReset">
          <el-form-item :label="t('field.username')">
            <el-input v-model="query.username" maxlength="30" clearable :placeholder="t('system.user.phUsername')" />
          </el-form-item>
          <el-form-item :label="t('field.nickname')">
            <el-input v-model="query.nickname" maxlength="30" clearable :placeholder="t('system.user.phNickname')" />
          </el-form-item>
          <el-form-item :label="t('field.phone')">
            <el-input v-model="query.phone" maxlength="20" clearable :placeholder="t('system.user.phPhone')" />
          </el-form-item>
          <el-form-item :label="t('field.status')" v-show="!queryCollapsed">
            <el-select v-model="query.status" clearable :placeholder="t('field.status')">
              <el-option v-for="item in NORMAL_OPTIONS" :key="item.value" :label="item.label" :value="item.value" />
            </el-select>
          </el-form-item>
          <el-form-item v-if="canCollapse">
            <el-button link type="primary" @click="queryCollapsed = !queryCollapsed">
              {{ queryCollapsed ? t('common.actions.expand') : t('common.actions.collapse') }}
            </el-button>
          </el-form-item>
          <template v-if="hasDeptPerm && appStore.deptTreeCollapsed" #extra>
            <el-button @click="appStore.toggleDeptTree()">
              <el-icon><Expand /></el-icon>
              <span>{{ t('system.user.deptTree') }}</span>
            </el-button>
          </template>
        </SearchBar>

        <section class="mtr-card">
          <TableToolbar :total="total" :loading="loading" @refresh="handleRefresh">
            <el-button v-hasPerm="'system:user:add'" type="primary" @click="openCreate">
              <el-icon><Plus /></el-icon>
              <span>{{ t('system.user.addTitle') }}</span>
            </el-button>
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
              row-key="userId"
              :default-sort="{ prop: 'createTime', order: 'descending' }"
              @sort-change="handleSortChange"
            >
              <el-table-column prop="username" :label="t('field.username')" width="110" fixed="left">
                <template #default="{ row }">
                  <span class="mono">{{ row.username }}</span>
                  <el-tag v-if="row.userId === 1" size="small" type="info" class="user-page__builtin">{{ t('status.builtin') }}</el-tag>
                </template>
              </el-table-column>
              <el-table-column
                v-if="isColumnVisible('nickname')"
                prop="nickname"
                :label="t('field.nickname')"
                min-width="120"
                show-overflow-tooltip
              />
              <el-table-column
                v-if="isColumnVisible('deptName')"
                prop="deptName"
                :label="t('field.dept')"
                min-width="90"
                show-overflow-tooltip
              >
                <template #default="{ row }"><CellText :value="row.deptName" /></template>
              </el-table-column>
              <el-table-column v-if="isColumnVisible('roleNames')" prop="roleNames" :label="t('field.role')" min-width="120">
                <template #default="{ row }">
                  <div v-if="row.roleNames && row.roleNames.length > 0" class="user-page__role-cell">
                    <el-tag
                      v-for="name in row.roleNames.slice(0, 2)"
                      :key="name"
                      size="small"
                      class="user-page__role-tag"
                    >
                      {{ name }}
                    </el-tag>
                    <el-tooltip v-if="row.roleNames.length > 2" :content="row.roleNames.join('、')" placement="top">
                      <el-tag size="small" type="info">+{{ row.roleNames.length - 2 }}</el-tag>
                    </el-tooltip>
                  </div>
                  <span v-else class="text-empty">—</span>
                </template>
              </el-table-column>
              <el-table-column v-if="isColumnVisible('phone')" prop="phone" :label="t('field.phone')" width="120">
                <template #default="{ row }"><CellText :value="row.phone" /></template>
              </el-table-column>
              <el-table-column
                v-if="showTenantColumn"
                prop="tenantCode"
                :label="t('field.tenantCode')"
                width="110"
              >
                <template #default="{ row }">
                  <span class="mono"><CellText :value="row.tenantCode" /></span>
                </template>
              </el-table-column>
              <el-table-column v-if="isColumnVisible('status')" prop="status" :label="t('field.status')" width="70" align="center">
                <template #default="{ row }">
                  <StatusTag :value="row.status" variant="normal" />
                </template>
              </el-table-column>
              <!-- 时间列不可压缩：min-width 保证完整显示（不参与自动压缩、不加 tooltip） -->
              <el-table-column
                v-if="isColumnVisible('createTime')"
                prop="createTime"
                :label="t('field.createdAt')"
                min-width="160"
                align="center"
                sortable="custom"
              >
                <template #default="{ row }">{{ formatDateTime(row.createTime) }}</template>
              </el-table-column>
              <el-table-column :label="t('common.table.actions')" width="220" fixed="right" align="right">
                <template #default="{ row }">
                  <TableActions>
                    <TableAction
                      v-if="can('system:user:edit')"
                      :label="t('common.actions.edit')"
                      icon="Edit"
                      @click="openEdit(row)"
                    perm="system:user:edit"
                />
                    <TableAction
                      v-if="can('system:user:assignRole')"
                      :label="t('system.user.assignRole')"
                      icon="Share"
                      @click="openAssignRole(row)"
                    perm="system:user:assignRole"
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
      </div>
    </div>

    <!-- 用户详情抽屉（F-28） -->
    <el-drawer v-model="detailVisible" :title="t('system.user.detailTitle')" size="720px" direction="rtl" :close-on-click-modal="false">
      <el-skeleton v-if="detailLoading" :rows="6" animated />
      <template v-else>
        <el-descriptions :column="2" border>
          <el-descriptions-item :label="t('field.username')"><CellText :value="detail.username" /></el-descriptions-item>
          <el-descriptions-item :label="t('field.nickname')"><CellText :value="detail.nickname" /></el-descriptions-item>
          <el-descriptions-item :label="t('field.dept')"><CellText :value="detail.deptName" /></el-descriptions-item>
          <el-descriptions-item :label="t('field.phone')"><CellText :value="detail.phone" /></el-descriptions-item>
          <el-descriptions-item :label="t('field.email')"><CellText :value="detail.email" /></el-descriptions-item>
          <el-descriptions-item :label="t('field.gender')">{{ genderText(detail.gender) }}</el-descriptions-item>
          <el-descriptions-item :label="t('field.status')">
            <StatusTag :value="detail.status" variant="normal" />
          </el-descriptions-item>
          <el-descriptions-item :label="t('field.createdAt')">{{ formatDateTime(detail.createTime) }}</el-descriptions-item>
        </el-descriptions>
        <h4 class="user-page__section-title">{{ t('field.boundRoles') }}</h4>
        <el-table :data="detail.roles || []" size="small" border>
          <el-table-column prop="roleName" :label="t('field.roleName')" />
          <el-table-column prop="roleKey" :label="t('field.roleKey')">
            <template #default="{ row }">
              <span class="mono">{{ row.roleKey }}</span>
            </template>
          </el-table-column>
          <template #empty>
            <EmptyState :description="t('system.user.noRoles')" />
          </template>
        </el-table>
      </template>
      <template #footer>
        <el-button @click="detailVisible = false">{{ t('common.actions.close') }}</el-button>
      </template>
    </el-drawer>

    <!-- 新增 / 编辑用户 -->
    <el-dialog
      v-model="formVisible"
      :title="formMode === 'create' ? t('system.user.addTitle') : t('system.user.editTitle')"
      width="720px"
      top="15vh"
      :close-on-click-modal="false"
      destroy-on-close
      :before-close="handleFormBeforeClose"
    >
      <el-form ref="formRef" :model="form" :rules="formRules" label-width="96px" scroll-to-error>
        <el-row :gutter="16">
          <el-col :span="12">
            <el-form-item :label="t('field.username')" prop="username">
              <el-input v-model="form.username" maxlength="30" :disabled="formMode === 'edit'" :placeholder="t('placeholder.username')" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item :label="t('field.nickname')" prop="nickname">
              <el-input v-model="form.nickname" maxlength="30" :placeholder="t('system.user.phNickname')" />
            </el-form-item>
          </el-col>
          <el-col v-if="formMode === 'create'" :span="12">
            <el-form-item :label="t('field.password')" prop="password">
              <el-input v-model="form.password" type="password" show-password maxlength="20" :placeholder="t('placeholder.password')" />
            </el-form-item>
          </el-col>
          <el-col v-if="formMode === 'create'" :span="12">
            <el-form-item :label="t('field.confirmPassword')" prop="confirmPassword">
              <el-input v-model="form.confirmPassword" type="password" show-password maxlength="20" :placeholder="t('system.dict.phConfirmPwd')" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item :label="t('field.dept')" prop="deptId">
              <el-tree-select
                v-model="form.deptId"
                :data="deptTreeData"
                :props="{ label: 'deptName', children: 'children' }"
                node-key="deptId"
                check-strictly
                clearable
                :disabled="formMode === 'edit' && form.userId === 1"
                :placeholder="t('system.user.phDept')"
                class="user-page__full"
              />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item :label="t('field.role')" prop="roleIds">
              <el-select
                v-model="form.roleIds"
                multiple
                collapse-tags
                collapse-tags-tooltip
                filterable
                clearable
                :placeholder="t('system.user.phRoles')"
                class="user-page__full"
              >
                <el-option
                  v-for="role in roleList"
                  :key="role.roleId"
                  :label="`${role.roleName}（${role.roleKey}）`"
                  :value="role.roleId"
                />
              </el-select>
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item :label="t('field.phone')" prop="phone">
              <el-input v-model="form.phone" maxlength="20" :placeholder="t('system.user.phPhone')" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item :label="t('field.email')" prop="email">
              <el-input v-model="form.email" maxlength="50" :placeholder="t('system.user.phEmail')" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item :label="t('field.gender')" prop="gender">
              <el-radio-group v-model="form.gender">
                <el-radio v-for="item in GENDER_OPTIONS" :key="item.value" :value="item.value">
                  {{ item.label }}
                </el-radio>
              </el-radio-group>
            </el-form-item>
          </el-col>
          <el-col v-if="formMode === 'create'" :span="12">
            <el-form-item :label="t('field.status')" prop="status">
              <el-radio-group v-model="form.status">
                <el-radio value="0">{{ t('status.normal') }}</el-radio>
                <el-radio value="1">{{ t('status.disabled') }}</el-radio>
              </el-radio-group>
            </el-form-item>
          </el-col>
          <el-col :span="24">
            <el-form-item :label="t('field.remark')" prop="remark">
              <el-input v-model="form.remark" type="textarea" :rows="3" maxlength="500" show-word-limit />
            </el-form-item>
          </el-col>
        </el-row>
      </el-form>
      <template #footer>
        <el-button :disabled="submitting" @click="formVisible = false">{{ t('common.actions.cancel') }}</el-button>
        <el-button type="primary" :loading="submitting" :disabled="submitting" @click="submitForm">{{ t('common.actions.save') }}</el-button>
      </template>
    </el-dialog>

    <!-- 分配角色（F-26） -->
    <el-dialog
      v-model="roleVisible"
      :title="t('system.user.assignRole')"
      width="480px"
      top="15vh"
      :close-on-click-modal="false"
      destroy-on-close
      :before-close="handleRoleBeforeClose"
    >
      <el-select
        v-model="assignRoleIds"
        multiple
        collapse-tags
        collapse-tags-tooltip
        filterable
        clearable
        :placeholder="t('system.user.phRoles')"
        class="user-page__full"
      >
        <el-option
          v-for="role in roleList"
          :key="role.roleId"
          :label="`${role.roleName}（${role.roleKey}）`"
          :value="role.roleId"
        />
      </el-select>
      <template #footer>
        <el-button :disabled="roleSubmitting" @click="roleVisible = false">{{ t('common.actions.cancel') }}</el-button>
        <el-button type="primary" :loading="roleSubmitting" :disabled="roleSubmitting" @click="submitAssignRole">
          {{ t('common.actions.save') }}
        </el-button>
      </template>
    </el-dialog>

    <!-- 重置密码（F-25） -->
    <el-dialog
      v-model="pwdVisible"
      :title="t('system.user.resetPwd')"
      width="480px"
      top="15vh"
      :close-on-click-modal="false"
      destroy-on-close
      :before-close="handlePwdBeforeClose"
    >
      <el-alert
        type="warning"
        :closable="false"
        show-icon
        :title="t('system.user.resetPwdHint')"
        class="user-page__alert"
      />
      <el-form ref="pwdFormRef" :model="pwdForm" :rules="pwdRules" label-width="96px" scroll-to-error>
        <el-form-item :label="t('field.newPassword')" prop="password">
          <el-input v-model="pwdForm.password" type="password" show-password maxlength="20" />
        </el-form-item>
        <el-form-item :label="t('field.confirmNewPassword')" prop="confirmPassword">
          <el-input v-model="pwdForm.confirmPassword" type="password" show-password maxlength="20" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button :disabled="pwdSubmitting" @click="pwdVisible = false">{{ t('common.actions.cancel') }}</el-button>
        <el-button type="primary" :loading="pwdSubmitting" :disabled="pwdSubmitting" @click="submitResetPwd">
          {{ t('common.actions.save') }}
        </el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { useI18n } from 'vue-i18n'

const { t } = useI18n()

import { computed, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { useDebounceFn, useMediaQuery, useWindowSize } from '@vueuse/core'
import { Plus, ArrowDown, Search, Fold, Expand } from '@element-plus/icons-vue'
import SearchBar from '@/components/SearchBar.vue'
import TableToolbar from '@/components/TableToolbar.vue'
import TableActions from '@/components/TableActions.vue'
import TableAction from '@/components/TableAction.vue'
import TablePagination from '@/components/TablePagination.vue'
import StatusTag from '@/components/StatusTag.vue'
import EmptyState from '@/components/EmptyState.vue'
import CellText from '@/components/CellText.vue'
import ErrorState from '@/components/ErrorState.vue'
import ColumnSetting from '@/components/ColumnSetting.vue'
import { deptTree } from '@/api/dept'
import { roleOptions } from '@/api/role'
import {
  pageUser,
  getUser,
  createUser,
  updateUser,
  updateUserStatus,
  resetUserPassword,
  assignUserRoles,
  removeUser
} from '@/api/user'
import { useUserStore } from '@/stores/user'
import { useAppStore } from '@/stores/app'
import { EMPTY_TEXT, formatDateTime } from '@/utils/format'
import { GENDER_OPTIONS, NORMAL_OPTIONS } from '@/utils/constants'
import { PATTERN, requiredText, phoneValidator, emailValidator } from '@/utils/validate'
import { readColumnSetting } from '@/utils/table'
import { notifySuccess, onNeedRefresh } from '@/utils/request'

const router = useRouter()
const userStore = useUserStore()
const appStore = useAppStore()

/**
 * 窄屏（<1400px）自动折叠左侧部门树：1366 下表格可用宽度不足，折叠后腾出 220px
 * 仅"自动折叠"，用户仍可手动展开；回到宽屏不做自动展开（尊重用户选择）
 */
const { width: winWidth } = useWindowSize()
watch(winWidth, (w) => {
  if (w > 0 && w < 1400) appStore.setDeptTreeCollapsed(true)
}, { immediate: true })

/** 权限判定（用于 el-dropdown-item 这类"根是组件"的场景，v-hasPerm 在其上不生效） */
const can = (code) => userStore.hasPerm(code)

/** 行内「更多」下拉项（按权限 + 内置/本人限制动态生成；空数组时下拉不渲染） */
function rowMoreItems(row) {
  const items = []
  const builtin = row.userId === 1
  const self = row.userId === userStore.userId
  if (can('system:user:query')) {
    items.push({ label: t('common.actions.detail'), icon: 'View', command: 'detail', perm: 'system:user:query' })
  }
  if (!builtin && can('system:user:resetPwd')) {
    items.push({ label: t('system.user.resetPwd'), icon: 'Key', command: 'resetPwd', perm: 'system:user:resetPwd' })
  }
  if (!builtin && !self && can('system:user:status')) {
    items.push({
      label: row.status === '0' ? t('status.disabled') : t('status.enabled'),
      icon: 'SwitchButton',
      command: 'status',
      perm: 'system:user:status'
    })
  }
  if (!builtin && !self && can('system:user:remove')) {
    items.push({
      label: t('common.actions.delete'),
      icon: 'Delete',
      command: 'remove',
      perm: 'system:user:remove',
      danger: true,
      divided: true,
      disabled: row.status === '0'
    })
  }
  return items
}

/* ---------------- 查询区 ---------------- */
const query = reactive({
  username: '',
  nickname: '',
  phone: '',
  deptId: null,
  includeChild: false,
  status: '',
  pageNum: 1,
  pageSize: 10,
  orderBy: 'createTime',
  orderDirection: 'desc'
})

const hasCondition = computed(
  () => !!(query.username || query.nickname || query.phone || query.status || query.deptId)
)

// 条件 > 3 的页面在 <1440px 折叠为前 3 项（§3.0(2)）
const isNarrow = useMediaQuery('(max-width: 1439px)')
const queryCollapsed = ref(false)
const canCollapse = computed(() => isNarrow.value)
watch(
  isNarrow,
  (narrow) => {
    queryCollapsed.value = narrow
  },
  { immediate: true }
)

/* ---------------- 列设置 ---------------- */
const columnStorageKey = 'mtrb:table-cols:SystemUser'
const columns = [
  { key: 'username', label: t('field.username'), fixed: true },
  { key: 'nickname', label: t('field.nickname') },
  { key: 'deptName', label: t('field.dept') },
  { key: 'roleNames', label: t('field.role') },
  { key: 'phone', label: t('field.phone'), defaultVisible: false },
  { key: 'status', label: t('field.status') },
  { key: 'createTime', label: t('field.createdAt') }
]
const visibleColumns = ref(readColumnSetting(columnStorageKey, columns))
/** 列是否可见（页面级判定：绑定当前 visibleColumns） */
const isColumnVisible = (key) => visibleColumns.value.includes(key)

/* ---------------- 部门树 ---------------- */
const hasDeptPerm = computed(() => userStore.hasPerm('system:dept:list'))
const deptTreeData = ref([])
const deptLoading = ref(false)
const deptKeyword = ref('')
const deptTreeRef = ref()

const filterDeptNode = (value, data) => {
  if (!value) return true
  return String(data.deptName || '').includes(value)
}

const applyDeptFilter = useDebounceFn(() => {
  deptTreeRef.value?.filter(deptKeyword.value)
}, 300)

watch(deptKeyword, () => applyDeptFilter())

async function loadDeptTree() {
  if (!hasDeptPerm.value) return
  deptLoading.value = true
  try {
    const data = await deptTree()
    deptTreeData.value = Array.isArray(data) ? data : []
  } catch (e) {
    deptTreeData.value = []
  } finally {
    deptLoading.value = false
  }
}

function handleDeptClick(data) {
  // 再次点击同一节点取消选中（P-07）
  if (query.deptId === data.deptId) {
    query.deptId = null
    query.includeChild = false
    deptTreeRef.value?.setCurrentKey(null)
  } else {
    query.deptId = data.deptId
  }
  query.pageNum = 1
  loadList()
}

function goDept() {
  router.push('/system/dept')
}

/** 「含下级部门」勾选变化后立即重查（仅在已选中部门时生效） */
function handleIncludeChildChange() {
  if (!query.deptId) return
  query.pageNum = 1
  loadList()
}

/* ---------------- 列表 ---------------- */
const list = ref([])
const total = ref(0)
const loading = ref(false)
const loadError = ref('')
const showTenantColumn = computed(() => userStore.isPlatformContext)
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
    if (query.username) params.username = query.username.trim()
    if (query.nickname) params.nickname = query.nickname.trim()
    if (query.phone) params.phone = query.phone.trim()
    if (query.status) params.status = query.status
    if (query.deptId) {
      params.deptId = query.deptId
      params.includeChild = !!query.includeChild
    }
    const data = await pageUser(params, { pageLevel: !firstLoaded })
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
  query.nickname = ''
  query.phone = ''
  query.status = ''
  query.deptId = null
  query.includeChild = false
  query.pageNum = 1
  deptTreeRef.value?.setCurrentKey(null)
  loadList()
}

function handleRefresh() {
  loadDeptTree()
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

/* ---------------- 角色下拉 ---------------- */
const roleList = ref([])

async function loadRoles() {
  try {
    const data = await roleOptions()
    roleList.value = Array.isArray(data) ? data : []
  } catch (e) {
    roleList.value = []
  }
}

/* ---------------- 详情 ---------------- */
const detailVisible = ref(false)
const detailLoading = ref(false)
const detail = ref({})

function genderText(value) {
  const hit = GENDER_OPTIONS.find((item) => item.value === String(value))
  return hit ? hit.label : EMPTY_TEXT
}

async function openDetail(row) {
  detailVisible.value = true
  detailLoading.value = true
  detail.value = {}
  try {
    detail.value = (await getUser(row.userId)) || {}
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

const form = reactive({
  userId: null,
  username: '',
  nickname: '',
  password: '',
  confirmPassword: '',
  deptId: null,
  roleIds: [],
  phone: '',
  email: '',
  gender: '0',
  status: '0',
  remark: ''
})

const formRules = computed(() => ({
  username:
    formMode.value === 'create'
      ? [
          { required: true, message: requiredText('username'), trigger: 'blur' },
          { pattern: PATTERN.username, message: t('validate.usernamePattern'), trigger: 'blur' }
        ]
      : [],
  nickname: [
    { required: true, message: requiredText('nickname'), trigger: 'blur' },
    { min: 2, max: 30, message: t('validate.nicknameLength'), trigger: 'blur' }
  ],
  password:
    formMode.value === 'create'
      ? [
          { required: true, message: requiredText('password'), trigger: 'blur' },
          { pattern: PATTERN.password, message: t('validate.passwordPattern'), trigger: 'blur' }
        ]
      : [],
  confirmPassword:
    formMode.value === 'create'
      ? [
          {
            validator: (rule, value, callback) => {
              if (!value) return callback(new Error(requiredText('confirmPassword')))
              if (value !== form.password) return callback(new Error(t('validate.passwordMismatch')))
              return callback()
            },
            trigger: 'blur'
          }
        ]
      : [],
  phone: [{ validator: phoneValidator, trigger: 'blur' }],
  email: [{ validator: emailValidator, trigger: 'blur' }],
  remark: [{ max: 500, message: t('system.tenant.remarkMax'), trigger: 'blur' }]
}))

function resetForm() {
  form.userId = null
  form.username = ''
  form.nickname = ''
  form.password = ''
  form.confirmPassword = ''
  form.deptId = null
  form.roleIds = []
  form.phone = ''
  form.email = ''
  form.gender = '0'
  form.status = '0'
  form.remark = ''
}

function openCreate() {
  resetForm()
  formMode.value = 'create'
  if (query.deptId) form.deptId = query.deptId
  loadRoles()
  formVisible.value = true
}

async function openEdit(row) {
  resetForm()
  formMode.value = 'edit'
  formVisible.value = true
  loadRoles()
  try {
    const data = (await getUser(row.userId)) || {}
    form.userId = data.userId
    form.username = data.username || ''
    form.nickname = data.nickname || ''
    form.deptId = data.deptId ?? null
    form.roleIds = Array.isArray(data.roles) ? data.roles.map((item) => item.roleId) : []
    form.phone = data.phone || ''
    form.email = data.email || ''
    form.gender = String(data.gender ?? '0')
    form.remark = data.remark || ''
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
      await createUser({
        username: form.username.trim(),
        nickname: form.nickname.trim(),
        password: form.password,
        deptId: form.deptId || null,
        roleIds: form.roleIds,
        phone: form.phone || null,
        email: form.email || null,
        gender: form.gender,
        status: form.status,
        remark: form.remark || null
      })
      notifySuccess(t('common.messages.createSuccess'))
      query.pageNum = 1
    } else {
      await updateUser({
        userId: form.userId,
        nickname: form.nickname.trim(),
        deptId: form.deptId || null,
        phone: form.phone || null,
        email: form.email || null,
        gender: form.gender,
        remark: form.remark || null
      })
      notifySuccess(t('common.messages.saveSuccess'))
    }
    formVisible.value = false
    loadList()
  } catch (e) {
    /* 弹窗保持打开（§5.6） */
  } finally {
    submitting.value = false
  }
}

/* ---------------- 分配角色 ---------------- */
const roleVisible = ref(false)
const roleSubmitting = ref(false)
const assignRoleIds = ref([])
const assignUserId = ref(null)

async function openAssignRole(row) {
  assignUserId.value = row.userId
  assignRoleIds.value = []
  roleVisible.value = true
  loadRoles()
  try {
    const data = (await getUser(row.userId)) || {}
    assignRoleIds.value = Array.isArray(data.roles) ? data.roles.map((item) => item.roleId) : []
  } catch (e) {
    roleVisible.value = false
  }
}

function handleRoleBeforeClose(done) {
  if (roleSubmitting.value) return
  done()
}

async function submitAssignRole() {
  if (assignRoleIds.value.length === 0) {
    try {
      await ElMessageBox.confirm(t('system.user.confirmClearRoles'), t('common.messages.tip'), {
        type: 'warning',
        confirmButtonText: t('common.actions.confirm'),
        cancelButtonText: t('common.actions.cancel')
      })
    } catch (e) {
      return
    }
  }
  roleSubmitting.value = true
  try {
    await assignUserRoles(assignUserId.value, assignRoleIds.value)
    notifySuccess(t('system.user.rolesUpdated'))
    roleVisible.value = false
    loadList()
  } catch (e) {
    /* 统一处理 */
  } finally {
    roleSubmitting.value = false
  }
}

/* ---------------- 重置密码 ---------------- */
const pwdVisible = ref(false)
const pwdSubmitting = ref(false)
const pwdFormRef = ref()
const pwdUserId = ref(null)
const pwdTarget = ref({})
const pwdForm = reactive({ password: '', confirmPassword: '' })

const pwdRules = {
  password: [
    { required: true, message: requiredText('newPassword'), trigger: 'blur' },
    { pattern: PATTERN.password, message: t('validate.passwordPattern'), trigger: 'blur' }
  ],
  confirmPassword: [
    {
      validator: (rule, value, callback) => {
        if (!value) return callback(new Error(requiredText('confirmNewPassword')))
        if (value !== pwdForm.password) return callback(new Error(t('validate.passwordMismatch')))
        return callback()
      },
      trigger: 'blur'
    }
  ]
}

async function openResetPwd(row) {
  try {
    await ElMessageBox.confirm(
      t('system.user.confirmResetPwd', { name: row.nickname }),
      t('common.messages.tip'),
      { type: 'warning', confirmButtonText: t('common.actions.confirm'), cancelButtonText: t('common.actions.cancel') }
    )
  } catch (e) {
    return
  }
  pwdUserId.value = row.userId
  pwdTarget.value = row
  pwdForm.password = ''
  pwdForm.confirmPassword = ''
  pwdVisible.value = true
}

function handlePwdBeforeClose(done) {
  if (pwdSubmitting.value) return
  done()
}

async function submitResetPwd() {
  const valid = await pwdFormRef.value?.validate().catch(() => false)
  if (!valid) return
  pwdSubmitting.value = true
  try {
    await resetUserPassword(pwdUserId.value, pwdForm.password)
    notifySuccess(t('system.user.pwdReset'))
    pwdVisible.value = false
  } catch (e) {
    /* 统一处理 */
  } finally {
    pwdSubmitting.value = false
  }
}

/* ---------------- 行操作分发 ---------------- */
async function handleRowCommand(command, row) {
  if (command === 'detail') return openDetail(row)
  if (command === 'resetPwd') return openResetPwd(row)
  if (command === 'status') return doToggleStatus(row)
  if (command === 'remove') return doRemove(row)
}

async function doToggleStatus(row) {
  const nextStatus = row.status === '0' ? '1' : '0'
  const text =
    nextStatus === '1'
      ? t('system.user.confirmDisable', { name: row.nickname })
      : t('system.user.confirmEnable', { name: row.nickname })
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
    await updateUserStatus(row.userId, nextStatus)
    notifySuccess(t('common.messages.success'))
    loadList()
  } catch (e) {
    /* 统一处理 */
  }
}

async function doRemove(row) {
  if (row.status === '0') {
    ElMessage.warning(t('system.user.mustDisableFirst'))
    return
  }
  try {
    await ElMessageBox.confirm(t('system.user.confirmDelete', { name: row.username }), t('common.messages.tip'), {
      type: 'warning',
      confirmButtonText: t('common.actions.confirm'),
      cancelButtonText: t('common.actions.cancel'),
      confirmButtonClass: 'el-button--danger'
    })
  } catch (e) {
    return
  }
  try {
    await removeUser(row.userId)
    notifySuccess(t('common.messages.deleteSuccess'))
    loadList()
  } catch (e) {
    /* 统一处理 */
  }
}

onMounted(() => {
  loadDeptTree()
  loadList()
  unsubscribe = onNeedRefresh(() => loadList())
})

onBeforeUnmount(() => {
  if (unsubscribe) unsubscribe()
})
</script>

<style scoped lang="scss">
.user-page {
  display: flex;
  gap: var(--mtr-space-4);
  align-items: flex-start;
}

.user-page__tree {
  width: 220px;
  flex-shrink: 0;
  display: flex;
  flex-direction: column;
  gap: var(--mtr-space-2);
}

.user-page__tree-head {
  display: flex;
  align-items: center;
  gap: var(--mtr-space-1);
}

.user-page__tree-search {
  flex: 1;
  min-width: 0;
}

.user-page__tree-body {
  max-height: calc(100vh - 220px);
  overflow-y: auto;
}

/* 部门树顶部「含下级部门」（G5 第三轮） */
.user-page__tree-child {
  margin-top: var(--mtr-space-1);
  height: 22px;
}

.user-page__tree-node {
  display: inline-flex;
  align-items: center;
  gap: var(--mtr-space-1);
  font-size: var(--mtr-font-size-body);
}

.user-page__tree-node.is-disabled {
  color: var(--mtr-text-placeholder);
}

.user-page__main {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: var(--mtr-space-4);
}


.user-page__builtin {
  margin-left: var(--mtr-space-1);
}

.user-page__role-tag {
  margin-right: var(--mtr-space-1);
  max-width: 100%;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

/* 角色单元格内允许收缩，避免 tag 溢出到邻列 */
.user-page__role-cell {
  display: flex;
  align-items: center;
  gap: var(--mtr-space-1);
  min-width: 0;
  overflow: hidden;
}

.user-page__full {
  width: 100%;
}

.user-page__section-title {
  font: var(--mtr-font-h2);
  color: var(--mtr-text-primary);
  margin: var(--mtr-space-5) 0 var(--mtr-space-3);
}

.user-page__alert {
  margin-bottom: var(--mtr-space-4);
}
</style>
