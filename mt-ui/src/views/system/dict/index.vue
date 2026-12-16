<template>
  <div class="page-container">
    <div class="dict">
      <!-- 左栏：字典类型 -->
      <section class="mtr-card dict__left">
        <div class="dict__left-head">
          <el-input v-model="typeKeyword" :placeholder="t('system.dict.searchType')" clearable maxlength="30" @keyup.enter="handleTypeSearch">
            <template #prefix>
              <el-icon><Search /></el-icon>
            </template>
          </el-input>
          <el-button v-hasPerm="'system:dict:add'" type="primary" @click="openTypeCreate">
            <el-icon><Plus /></el-icon>
            <span>{{ t('system.dict.addType') }}</span>
          </el-button>
        </div>
        <el-table
          v-loading="typeLoading"
          :element-loading-text="t('common.loadingText')"
          :data="typeList"
          row-key="dictTypeId"
          highlight-current-row
          :current-row-key="currentType?.dictTypeId"
          @current-change="handleTypeChange"
        >
          <el-table-column prop="dictName" :label="t('field.typeName')" min-width="120" show-overflow-tooltip />
          <el-table-column prop="dictType" :label="t('field.typeCode')" min-width="110" show-overflow-tooltip>
            <template #default="{ row }">
              <span class="mono">{{ row.dictType }}</span>
            </template>
          </el-table-column>
          <el-table-column :label="t('common.table.actions')" width="76" align="right">
            <template #default="{ row }">
              <TableActions>
                <TableAction v-if="can('system:dict:edit')" :label="t('common.actions.edit')" icon="Edit" @click.stop="openTypeEdit(row)" perm="system:dict:edit"
                />
                <TableAction v-if="can('system:dict:remove')" :label="t('common.actions.delete')" icon="Delete" danger @click.stop="removeType(row)" perm="system:dict:remove"
                />
              </TableActions>
            </template>
          </el-table-column>
          <template #empty>
            <EmptyState :description="t('common.table.noData')" />
          </template>
        </el-table>
      </section>

      <!-- 右栏：字典项 -->
      <section class="mtr-card dict__right">
        <SearchBar :loading="dataLoading" @query="handleDataQuery" @reset="handleDataReset">
          <el-form-item :label="t('field.dictLabel')">
            <el-input v-model="dataQuery.dictLabel" maxlength="30" clearable :placeholder="t('system.dict.phLabel')" />
          </el-form-item>
          <el-form-item :label="t('field.status')">
            <el-select v-model="dataQuery.status" clearable :placeholder="t('field.status')">
              <el-option v-for="item in NORMAL_OPTIONS" :key="item.value" :label="item.label" :value="item.value" />
            </el-select>
          </el-form-item>
        </SearchBar>

        <div class="dict__right-body">
          <TableToolbar :title="currentType?.dictName || t('field.dictItem')" :subtitle="t('common.pagination.total', { total: dataTotal })" :loading="dataLoading" @refresh="loadDictData">
            <el-button
              v-hasPerm="'system:dict:add'"
              type="primary"
              :disabled="!currentType"
              @click="openDataCreate"
            >
              <el-icon><Plus /></el-icon>
              <span>{{ t('system.dict.addItemTitle') }}</span>
            </el-button>
          </TableToolbar>

          <el-alert
            v-if="!currentType"
            type="info"
            :closable="false"
            show-icon
            :title="t('system.dict.selectTypeFirst')"
            class="dict__hint"
          />

          <el-table v-loading="dataLoading" :element-loading-text="t('common.loadingText')" :data="dataList" row-key="dictDataId">
            <el-table-column prop="dictLabel" :label="t('field.dictLabel')" min-width="200" show-overflow-tooltip />
            <el-table-column prop="dictValue" :label="t('field.dictValue')" width="140">
              <template #default="{ row }">
                <span class="mono">{{ row.dictValue }}</span>
              </template>
            </el-table-column>
            <el-table-column prop="sort" :label="t('field.sort')" width="80" align="right" header-align="right" />
            <el-table-column prop="status" :label="t('field.status')" width="90" align="center">
              <template #default="{ row }">
                <StatusTag :value="row.status" variant="normal" />
              </template>
            </el-table-column>
            <el-table-column prop="createTime" :label="t('field.createdAt')" width="170" align="center">
              <template #default="{ row }">{{ formatDateTime(row.createTime) }}</template>
            </el-table-column>
            <el-table-column :label="t('common.table.actions')" width="160" align="right">
              <template #default="{ row }">
                <TableActions>
                  <TableAction v-if="can('system:dict:edit')" :label="t('common.actions.edit')" icon="Edit" @click="openDataEdit(row)" perm="system:dict:edit"
                />
                  <TableAction v-if="can('system:dict:remove')" :label="t('common.actions.delete')" icon="Delete" danger @click="removeData(row)" perm="system:dict:remove"
                />
                </TableActions>
              </template>
            </el-table-column>
            <template #empty>
              <EmptyState :description="currentType ? t('system.dict.noItems') : t('system.dict.typeRequired')">
                <el-button
                  v-if="currentType"
                  v-hasPerm="'system:dict:add'"
                  type="primary"
                  @click="openDataCreate"
                >
                  {{ t('system.dict.addItemTitle') }}
                </el-button>
              </EmptyState>
            </template>
          </el-table>

          <TablePagination
            v-if="currentType"
            :total="dataTotal"
            :page-num="dataQuery.pageNum"
            :page-size="dataQuery.pageSize"
            :disabled="dataLoading"
            @update:page-num="dataQuery.pageNum = $event"
            @update:page-size="dataQuery.pageSize = $event"
            @change="loadDictData"
          />
        </div>
      </section>
    </div>

    <!-- 字典类型表单 -->
    <el-dialog
      v-model="typeFormVisible"
      :title="typeFormMode === 'create' ? t('system.dict.addTypeTitle') : t('system.dict.editTypeTitle')"
      width="600px"
      top="15vh"
      :close-on-click-modal="false"
      destroy-on-close
      :before-close="handleTypeFormBeforeClose"
    >
      <el-form ref="typeFormRef" :model="typeForm" :rules="typeRules" label-width="96px" scroll-to-error>
        <el-form-item :label="t('field.typeName')" prop="dictName">
          <el-input v-model="typeForm.dictName" maxlength="30" :placeholder="t('system.dict.phTypeName')" />
        </el-form-item>
        <el-form-item :label="t('field.typeCode')" prop="dictType">
          <el-input
            v-model="typeForm.dictType"
            maxlength="50"
            :disabled="typeFormMode === 'edit'"
            :placeholder="t('system.role.keyHint')"
          />
        </el-form-item>
        <el-form-item :label="t('field.status')" prop="status">
          <el-radio-group v-model="typeForm.status">
            <el-radio value="0">{{ t('status.normal') }}</el-radio>
            <el-radio value="1">{{ t('status.disabled') }}</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item :label="t('field.remark')" prop="remark">
          <el-input v-model="typeForm.remark" type="textarea" :rows="2" maxlength="500" show-word-limit />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button :disabled="typeSubmitting" @click="typeFormVisible = false">{{ t('common.actions.cancel') }}</el-button>
        <el-button type="primary" :loading="typeSubmitting" :disabled="typeSubmitting" @click="submitTypeForm">
          {{ t('common.actions.save') }}
        </el-button>
      </template>
    </el-dialog>

    <!-- 字典项表单 -->
    <el-dialog
      v-model="dataFormVisible"
      :title="dataFormMode === 'create' ? t('system.dict.addItemTitle') : t('system.dict.editItemTitle')"
      width="600px"
      top="15vh"
      :close-on-click-modal="false"
      destroy-on-close
      :before-close="handleDataFormBeforeClose"
    >
      <el-form ref="dataFormRef" :model="dataForm" :rules="dataRules" label-width="96px" scroll-to-error>
        <el-form-item :label="t('field.dictType')">
          <span class="form-static-text mono">{{ currentType?.dictType || EMPTY_TEXT }}</span>
        </el-form-item>
        <el-form-item :label="t('field.dictLabel')" prop="dictLabel">
          <el-input v-model="dataForm.dictLabel" maxlength="30" :placeholder="t('system.dict.phLabel')" />
        </el-form-item>
        <el-form-item :label="t('field.dictValue')" prop="dictValue">
          <el-input v-model="dataForm.dictValue" maxlength="30" :placeholder="t('system.dict.phValue')" />
        </el-form-item>
        <el-form-item :label="t('field.sort')" prop="sort">
          <el-input-number v-model="dataForm.sort" :min="0" controls-position="right" />
        </el-form-item>
        <el-form-item :label="t('field.status')" prop="status">
          <el-radio-group v-model="dataForm.status">
            <el-radio value="0">{{ t('status.normal') }}</el-radio>
            <el-radio value="1">{{ t('status.disabled') }}</el-radio>
          </el-radio-group>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button :disabled="dataSubmitting" @click="dataFormVisible = false">{{ t('common.actions.cancel') }}</el-button>
        <el-button type="primary" :loading="dataSubmitting" :disabled="dataSubmitting" @click="submitDataForm">
          {{ t('common.actions.save') }}
        </el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { useI18n } from 'vue-i18n'

const { t } = useI18n()

import { computed, onBeforeUnmount, onMounted, reactive, ref } from 'vue'
import { ElMessageBox } from 'element-plus'
import { Plus, Search } from '@element-plus/icons-vue'
import SearchBar from '@/components/SearchBar.vue'
import TableToolbar from '@/components/TableToolbar.vue'
import TableActions from '@/components/TableActions.vue'
import TableAction from '@/components/TableAction.vue'
import StatusTag from '@/components/StatusTag.vue'
import EmptyState from '@/components/EmptyState.vue'
import TablePagination from '@/components/TablePagination.vue'
import {
  pageDictType,
  createDictType,
  updateDictType,
  removeDictType,
  pageDictData,
  createDictData,
  updateDictData,
  removeDictData
} from '@/api/dict'
import { EMPTY_TEXT, formatDateTime } from '@/utils/format'
import { NORMAL_OPTIONS } from '@/utils/constants'
import { PATTERN, requiredText } from '@/utils/validate'
import { notifySuccess } from '@/utils/request'
import { useUserStore } from '@/stores/user'

const userStore = useUserStore()
/* ---------------- 左栏：字典类型 ---------------- */

/** 权限判定（TableAction / 下拉项使用；v-hasPerm 只用于原生元素，见 ui-spec §7.1） */
const can = (code) => userStore.hasPerm(code)

const typeKeyword = ref('')
const typeList = ref([])
const typeLoading = ref(false)
const currentType = ref(null)

async function loadTypes() {
  typeLoading.value = true
  try {
    const params = { pageNum: 1, pageSize: 100 }
    if (typeKeyword.value) params.dictName = typeKeyword.value.trim()
    const data = await pageDictType(params)
    typeList.value = Array.isArray(data?.list) ? data.list : []
    if (typeList.value.length > 0) {
      const still = typeList.value.find((item) => item.dictTypeId === currentType.value?.dictTypeId)
      currentType.value = still || typeList.value[0]
      loadDictData()
    } else {
      currentType.value = null
      dataList.value = []
      dataTotal.value = 0
    }
  } catch (e) {
    typeList.value = []
    currentType.value = null
  } finally {
    typeLoading.value = false
  }
}

function handleTypeSearch() {
  currentType.value = null
  loadTypes()
}

function handleTypeChange(row) {
  if (!row) return
  currentType.value = row
  dataQuery.dictLabel = ''
  dataQuery.status = ''
  dataQuery.pageNum = 1
  loadDictData()
}

/* ---------------- 右栏：字典项 ---------------- */
const dataQuery = reactive({ dictLabel: '', status: '', pageNum: 1, pageSize: 10 })
const dataList = ref([])
const dataTotal = ref(0)
const dataLoading = ref(false)

/**
 * 字典项列表：C9 GET /system/dict/data/page（含停用项，服务端 dictLabel/status 筛选与分页）
 */
async function loadDictData() {
  if (!currentType.value) {
    dataList.value = []
    dataTotal.value = 0
    return
  }
  dataLoading.value = true
  try {
    const params = {
      dictType: currentType.value.dictType,
      pageNum: dataQuery.pageNum,
      pageSize: dataQuery.pageSize
    }
    const label = dataQuery.dictLabel?.trim()
    if (label) params.dictLabel = label
    if (dataQuery.status !== '' && dataQuery.status != null) params.status = dataQuery.status
    const data = await pageDictData(params)
    dataList.value = Array.isArray(data?.list) ? data.list : []
    dataTotal.value = Number(data?.total || 0)
    if (dataList.value.length === 0 && dataQuery.pageNum > 1) {
      dataQuery.pageNum -= 1
      await loadDictData()
    }
  } catch (e) {
    dataList.value = []
    dataTotal.value = 0
  } finally {
    dataLoading.value = false
  }
}

function handleDataQuery() {
  dataQuery.pageNum = 1
  loadDictData()
}

function handleDataReset() {
  dataQuery.dictLabel = ''
  dataQuery.status = ''
  dataQuery.pageNum = 1
  loadDictData()
}

/* ---------------- 字典类型表单 ---------------- */
const typeFormVisible = ref(false)
const typeFormMode = ref('create')
const typeSubmitting = ref(false)
const typeFormRef = ref()
const typeForm = reactive({ dictTypeId: null, dictName: '', dictType: '', status: '0', remark: '' })

const typeRules = computed(() => ({
  dictName: [{ required: true, message: requiredText('typeName'), trigger: 'blur' }],
  dictType:
    typeFormMode.value === 'create'
      ? [
          { required: true, message: requiredText('typeCode'), trigger: 'blur' },
          { pattern: PATTERN.dictType, message: t('validate.dictTypePattern'), trigger: 'blur' }
        ]
      : [],
  remark: [{ max: 500, message: t('system.tenant.remarkMax'), trigger: 'blur' }]
}))

function openTypeCreate() {
  typeFormMode.value = 'create'
  typeForm.dictTypeId = null
  typeForm.dictName = ''
  typeForm.dictType = ''
  typeForm.status = '0'
  typeForm.remark = ''
  typeFormVisible.value = true
}

function openTypeEdit(row) {
  typeFormMode.value = 'edit'
  typeForm.dictTypeId = row.dictTypeId
  typeForm.dictName = row.dictName || ''
  typeForm.dictType = row.dictType || ''
  typeForm.status = String(row.status ?? '0')
  typeForm.remark = row.remark || ''
  typeFormVisible.value = true
}

function handleTypeFormBeforeClose(done) {
  if (typeSubmitting.value) return
  done()
}

async function submitTypeForm() {
  const valid = await typeFormRef.value?.validate().catch(() => false)
  if (!valid) return
  typeSubmitting.value = true
  try {
    if (typeFormMode.value === 'create') {
      await createDictType({
        dictName: typeForm.dictName.trim(),
        dictType: typeForm.dictType.trim(),
        status: typeForm.status,
        remark: typeForm.remark || null
      })
      notifySuccess(t('common.messages.createSuccess'))
    } else {
      await updateDictType({
        dictTypeId: typeForm.dictTypeId,
        dictName: typeForm.dictName.trim(),
        status: typeForm.status,
        remark: typeForm.remark || null
      })
      notifySuccess(t('common.messages.saveSuccess'))
    }
    typeFormVisible.value = false
    loadTypes()
  } catch (e) {
    /* 弹窗保持打开 */
  } finally {
    typeSubmitting.value = false
  }
}

async function removeType(row) {
  try {
    await ElMessageBox.confirm(
      t('system.dict.confirmDeleteType', { name: row.dictName }),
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
    await removeDictType(row.dictTypeId)
    notifySuccess(t('common.messages.deleteSuccess'))
    if (currentType.value?.dictTypeId === row.dictTypeId) currentType.value = null
    loadTypes()
  } catch (e) {
    /* 统一处理 */
  }
}

/* ---------------- 字典项表单 ---------------- */
const dataFormVisible = ref(false)
const dataFormMode = ref('create')
const dataSubmitting = ref(false)
const dataFormRef = ref()
const dataForm = reactive({ dictDataId: null, dictLabel: '', dictValue: '', sort: 0, status: '0' })

const dataRules = {
  dictLabel: [{ required: true, message: requiredText('dictLabel'), trigger: 'blur' }],
  dictValue: [{ required: true, message: requiredText('dictValue'), trigger: 'blur' }],
  sort: [{ required: true, message: t('validate.orderNumInteger'), trigger: 'blur' }]
}

function openDataCreate() {
  if (!currentType.value) return
  dataFormMode.value = 'create'
  dataForm.dictDataId = null
  dataForm.dictLabel = ''
  dataForm.dictValue = ''
  dataForm.sort = 0
  dataForm.status = '0'
  dataFormVisible.value = true
}

function openDataEdit(row) {
  dataFormMode.value = 'edit'
  dataForm.dictDataId = row.dictDataId
  dataForm.dictLabel = row.dictLabel || ''
  dataForm.dictValue = row.dictValue || ''
  dataForm.sort = Number(row.sort || 0)
  dataForm.status = String(row.status ?? '0')
  dataFormVisible.value = true
}

function handleDataFormBeforeClose(done) {
  if (dataSubmitting.value) return
  done()
}

async function submitDataForm() {
  const valid = await dataFormRef.value?.validate().catch(() => false)
  if (!valid) return
  dataSubmitting.value = true
  try {
    if (dataFormMode.value === 'create') {
      await createDictData({
        dictType: currentType.value.dictType,
        dictLabel: dataForm.dictLabel.trim(),
        dictValue: dataForm.dictValue.trim(),
        sort: Number(dataForm.sort || 0),
        status: dataForm.status
      })
      notifySuccess(t('common.messages.createSuccess'))
    } else {
      await updateDictData({
        dictDataId: dataForm.dictDataId,
        dictType: currentType.value.dictType,
        dictLabel: dataForm.dictLabel.trim(),
        dictValue: dataForm.dictValue.trim(),
        sort: Number(dataForm.sort || 0),
        status: dataForm.status
      })
      notifySuccess(t('common.messages.saveSuccess'))
    }
    dataFormVisible.value = false
    loadDictData()
  } catch (e) {
    /* 弹窗保持打开 */
  } finally {
    dataSubmitting.value = false
  }
}

async function removeData(row) {
  try {
    await ElMessageBox.confirm(t('system.dict.confirmDeleteItem', { name: row.dictLabel }), t('common.messages.tip'), {
      type: 'warning',
      confirmButtonText: t('common.actions.confirm'),
      cancelButtonText: t('common.actions.cancel'),
      confirmButtonClass: 'el-button--danger'
    })
  } catch (e) {
    return
  }
  try {
    await removeDictData(row.dictDataId)
    notifySuccess(t('common.messages.deleteSuccess'))
    loadDictData()
  } catch (e) {
    /* 统一处理 */
  }
}

onMounted(loadTypes)
</script>

<style scoped lang="scss">
.dict {
  display: flex;
  gap: var(--mtr-space-4);
  align-items: flex-start;
}

.dict__left {
  width: 380px;
  flex-shrink: 0;
}

.dict__left-head {
  display: flex;
  gap: var(--mtr-space-2);
  margin-bottom: var(--mtr-space-3);
}

.dict__right {
  flex: 1;
  min-width: 0;
}

.dict__right-body {
  margin-top: var(--mtr-space-3);
}

.dict__hint {
  margin-bottom: var(--mtr-space-3);
}
</style>
