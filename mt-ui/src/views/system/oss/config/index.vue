<template>
  <div class="page-container">
    <SearchBar :loading="loading" @query="handleQuery" @reset="handleReset">
      <el-form-item :label="t('system.oss.serviceName')">
        <el-select v-model="query.serviceName" clearable filterable :placeholder="t('system.oss.serviceName')">
          <el-option v-for="o in providerOptions" :key="o.dictValue" :label="o.dictLabel" :value="o.dictValue" />
        </el-select>
      </el-form-item>
      <el-form-item :label="t('system.oss.bucketName')">
        <el-input v-model="query.bucketName" maxlength="100" clearable />
      </el-form-item>
      <el-form-item :label="t('system.oss.isDefault')">
        <el-select v-model="query.isDefault" clearable :placeholder="t('system.oss.isDefault')">
          <el-option :label="t('common.boolean.yes')" value="1" />
          <el-option :label="t('common.boolean.no')" value="0" />
        </el-select>
      </el-form-item>
    </SearchBar>

    <section class="mtr-card">
      <TableToolbar :total="total" :loading="loading" @refresh="handleRefresh">
        <el-button v-hasPerm="'system:oss:config:add'" type="primary" @click="openCreate">
          {{ t('common.actions.add') }}
        </el-button>
        <el-button @click="goBack">{{ t('system.oss.backFileList') }}</el-button>
      </TableToolbar>

      <ErrorState v-if="loadError" :reason="loadError" @retry="loadList" />
      <template v-else>
        <el-table v-loading="loading" :data="list" row-key="configId">
          <el-table-column prop="serviceName" :label="t('system.oss.serviceName')" width="130" show-overflow-tooltip>
            <template #default="{ row }">{{ providerLabel(row.serviceName) }}</template>
          </el-table-column>
          <el-table-column prop="endpoint" :label="t('system.oss.endpoint')" min-width="160" show-overflow-tooltip />
          <el-table-column prop="domain" :label="t('system.oss.domain')" min-width="140" show-overflow-tooltip />
          <el-table-column prop="bucketName" :label="t('system.oss.bucketName')" width="120" show-overflow-tooltip />
          <el-table-column prop="prefix" :label="t('system.oss.prefix')" width="100" show-overflow-tooltip />
          <el-table-column prop="region" :label="t('system.oss.region')" width="100" show-overflow-tooltip />
          <el-table-column prop="accessPolicy" :label="t('system.oss.accessPolicy')" width="100" align="center" />
          <el-table-column prop="isDefault" :label="t('system.oss.isDefault')" width="90" align="center">
            <template #default="{ row }">
              <el-tag size="small" :type="row.isDefault === '1' ? 'success' : 'info'">
                {{ row.isDefault === '1' ? t('common.boolean.yes') : t('common.boolean.no') }}
              </el-tag>
            </template>
          </el-table-column>
          <el-table-column :label="t('common.table.actions')" width="280" fixed="right" align="right">
            <template #default="{ row }">
              <TableActions>
                <TableAction
                  v-if="can('system:oss:config:test')"
                  :label="t('system.oss.configTest')"
                  icon="IconTest"
                  :disabled="rowActing === row.configId"
                  @click="doTest(row)"
                />
                <TableAction
                  v-if="can('system:oss:config:createBucket')"
                  :label="t('system.oss.configCreateBucket')"
                  icon="FolderAdd"
                  :disabled="rowActing === row.configId"
                  @click="doCreateBucket(row)"
                />
                <TableAction
                  v-if="can('system:oss:config:edit')"
                  :label="t('common.actions.edit')"
                  icon="Edit"
                  @click="openEdit(row)"
                />
                <TableAction
                  v-if="can('system:oss:config:remove')"
                  :label="t('common.actions.delete')"
                  icon="Delete"
                  danger
                  @click="doRemove(row)"
                />
              </TableActions>
            </template>
          </el-table-column>
          <template #empty>
            <EmptyState :description="t('common.table.noData')" />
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

    <el-dialog
      v-model="formVisible"
      :title="formMode === 'create' ? t('system.oss.configAdd') : t('system.oss.configEdit')"
      width="640px"
      top="10vh"
      :close-on-click-modal="false"
      destroy-on-close
    >
      <el-form ref="formRef" :model="form" :rules="formRules" label-width="120px" scroll-to-error>
        <el-form-item :label="t('system.oss.serviceName')" prop="serviceName" required>
          <el-select v-model="form.serviceName" filterable :placeholder="t('system.oss.serviceName')">
            <el-option v-for="o in providerOptions" :key="o.dictValue" :label="o.dictLabel" :value="o.dictValue" />
          </el-select>
        </el-form-item>
        <el-form-item :label="t('system.oss.endpoint')" prop="endpoint" required>
          <el-input v-model="form.endpoint" maxlength="255" :placeholder="t('system.oss.endpointPh')" />
        </el-form-item>
        <el-form-item :label="t('system.oss.domain')" prop="domain">
          <el-input v-model="form.domain" maxlength="255" clearable :placeholder="t('system.oss.domainPh')" />
        </el-form-item>
        <el-form-item :label="t('system.oss.accessKey')" prop="accessKey" required>
          <el-input v-model="form.accessKey" maxlength="200" />
        </el-form-item>
        <el-form-item :label="t('system.oss.secretKey')" prop="secretKey" required>
          <el-input v-model="form.secretKey" maxlength="500" />
        </el-form-item>
        <el-form-item :label="t('system.oss.bucketName')" prop="bucketName" required>
          <el-input v-model="form.bucketName" maxlength="100" />
        </el-form-item>
        <el-form-item :label="t('system.oss.prefix')" prop="prefix">
          <el-input v-model="form.prefix" maxlength="200" clearable />
        </el-form-item>
        <el-form-item :label="t('system.oss.accessPolicy')" prop="accessPolicy">
          <el-radio-group v-model="form.accessPolicy">
            <el-radio value="private">{{ t('system.oss.accessPolicyPrivate') }}</el-radio>
            <el-radio value="public">{{ t('system.oss.accessPolicyPublic') }}</el-radio>
            <el-radio value="custom">{{ t('system.oss.accessPolicyCustom') }}</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item :label="t('system.oss.region')" prop="region">
          <el-input v-model="form.region" maxlength="100" clearable />
        </el-form-item>
        <el-form-item :label="t('system.oss.isDefault')" prop="isDefault">
          <el-switch v-model="form.isDefault" active-value="1" inactive-value="0" />
        </el-form-item>
        <el-form-item :label="t('field.remark')" prop="remark">
          <el-input v-model="form.remark" type="textarea" maxlength="500" :rows="2" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button :disabled="submitting" @click="formVisible = false">{{ t('common.actions.cancel') }}</el-button>
        <el-button type="primary" :loading="submitting" @click="submitForm">{{ t('common.actions.save') }}</el-button>
      </template>
    </el-dialog>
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
import ErrorState from '@/components/ErrorState.vue'
import {
  createOssConfig,
  createOssConfigBucket,
  getOssConfig,
  pageOssConfig,
  removeOssConfig,
  testOssConfig,
  updateOssConfig
} from '@/api/oss'
import { useUserStore } from '@/stores/user'
import { useOssProviderDict } from '@/utils/ossProvider'
import { httpUrlOptional, httpUrlRequired, requiredRule } from '@/utils/validate'
import { notifySuccess } from '@/utils/request'

const { t } = useI18n()
const router = useRouter()
const userStore = useUserStore()
const can = (code) => userStore.hasPerm(code)

const { providerOptions, providerLabel, loadProviderDict } = useOssProviderDict()

const query = reactive({
  serviceName: '',
  bucketName: '',
  isDefault: '',
  pageNum: 1,
  pageSize: 10
})

const list = ref([])
const total = ref(0)
const loading = ref(false)
const loadError = ref('')
const rowActing = ref(null)
const formVisible = ref(false)
const formMode = ref('create')
const submitting = ref(false)
const formRef = ref(null)

const form = reactive({
  configId: null,
  serviceName: '',
  endpoint: '',
  domain: '',
  accessKey: '',
  secretKey: '',
  bucketName: '',
  prefix: '',
  accessPolicy: 'private',
  region: '',
  isDefault: '1',
  remark: ''
})

const formRules = computed(() => {
  const sn = t('system.oss.serviceName')
  const ep = t('system.oss.endpoint')
  const ak = t('system.oss.accessKey')
  const sk = t('system.oss.secretKey')
  const bn = t('system.oss.bucketName')
  return {
    serviceName: [requiredRule(sn, 'change')],
    endpoint: httpUrlRequired(ep),
    domain: httpUrlOptional(t('system.oss.domain')),
    accessKey: [requiredRule(ak)],
    secretKey: [requiredRule(sk)],
    bucketName: [requiredRule(bn)]
  }
})

/**
 * 加载配置分页。
 */
async function loadList() {
  loading.value = true
  loadError.value = ''
  try {
    const params = { pageNum: query.pageNum, pageSize: query.pageSize }
    if (query.serviceName) params.serviceName = query.serviceName.trim()
    if (query.bucketName) params.bucketName = query.bucketName.trim()
    if (query.isDefault) params.isDefault = query.isDefault
    const data = await pageOssConfig(params)
    list.value = Array.isArray(data?.list) ? data.list : []
    total.value = Number(data?.total || 0)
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
  query.serviceName = ''
  query.bucketName = ''
  query.isDefault = ''
  query.pageNum = 1
  loadList()
}

function handleRefresh() {
  loadList()
}

function goBack() {
  router.push('/system/oss')
}

function resetForm() {
  form.configId = null
  form.serviceName = ''
  form.endpoint = ''
  form.domain = ''
  form.accessKey = ''
  form.secretKey = ''
  form.bucketName = ''
  form.prefix = ''
  form.accessPolicy = 'private'
  form.region = ''
  form.isDefault = '1'
  form.remark = ''
}

function openCreate() {
  formMode.value = 'create'
  resetForm()
  formVisible.value = true
}

/**
 * 编辑：SecretKey 留空表示不修改。
 */
async function openEdit(row) {
  formMode.value = 'edit'
  resetForm()
  const detail = await getOssConfig(row.configId)
  form.configId = detail.configId
  form.serviceName = detail.serviceName
  form.endpoint = detail.endpoint
  form.domain = detail.domain || ''
  form.accessKey = detail.accessKey || ''
  form.secretKey = detail.secretKey || ''
  form.bucketName = detail.bucketName
  form.prefix = detail.prefix || ''
  form.accessPolicy = detail.accessPolicy || 'private'
  form.region = detail.region || ''
  form.isDefault = detail.isDefault || '0'
  form.remark = detail.remark || ''
  formVisible.value = true
}

async function submitForm() {
  await formRef.value?.validate()
  submitting.value = true
  try {
    const payload = {
      serviceName: form.serviceName.trim(),
      endpoint: form.endpoint.trim(),
      domain: form.domain?.trim() || null,
      accessKey: form.accessKey.trim(),
      secretKey: form.secretKey.trim(),
      bucketName: form.bucketName.trim(),
      prefix: form.prefix?.trim() || null,
      accessPolicy: form.accessPolicy,
      region: form.region?.trim() || null,
      isDefault: form.isDefault,
      remark: form.remark?.trim() || null
    }
    if (formMode.value === 'create') {
      await createOssConfig(payload)
    } else {
      await updateOssConfig({ configId: form.configId, ...payload })
    }
    notifySuccess(t('common.actions.saveSuccess'))
    formVisible.value = false
    loadList()
  } finally {
    submitting.value = false
  }
}

/**
 * 测试存储：本机检查目录；S3/MinIO 校验连接与桶是否存在。
 */
async function doTest(row) {
  rowActing.value = row.configId
  try {
    const data = await testOssConfig(row.configId)
    const status = data?.status
    if (status === 'bucket_missing') {
      notifySuccess(t('system.oss.configTestBucketMissing', { bucket: row.bucketName }))
    } else if (data?.storageType === 'local') {
      notifySuccess(t('system.oss.configTestLocalOk'))
    } else {
      notifySuccess(t('system.oss.configTestOk'))
    }
  } catch {
    /* request */
  } finally {
    rowActing.value = null
  }
}

/**
 * 在 MinIO/S3 上创建配置中的桶（已存在则提示）。
 */
async function doCreateBucket(row) {
  try {
    await ElMessageBox.confirm(
      t('system.oss.configCreateBucketConfirm', { bucket: row.bucketName }),
      t('system.oss.configCreateBucket'),
      { type: 'info', confirmButtonText: t('common.actions.confirm'), cancelButtonText: t('common.actions.cancel') }
    )
  } catch {
    return
  }
  rowActing.value = row.configId
  try {
    const data = await createOssConfigBucket(row.configId)
    const status = data?.status
    if (status === 'created') {
      notifySuccess(t('system.oss.configCreateBucketOk', { bucket: row.bucketName }))
    } else if (status === 'local_ready') {
      notifySuccess(t('system.oss.configCreateBucketLocalOk'))
    } else {
      notifySuccess(t('system.oss.configCreateBucketExists', { bucket: row.bucketName }))
    }
  } catch {
    /* request */
  } finally {
    rowActing.value = null
  }
}

async function doRemove(row) {
  try {
    await ElMessageBox.confirm(t('system.oss.confirmDeleteConfig'), t('common.actions.delete'), {
      type: 'warning',
      confirmButtonClass: 'el-button--danger'
    })
    await removeOssConfig(row.configId)
    notifySuccess(t('common.actions.deleteSuccess'))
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