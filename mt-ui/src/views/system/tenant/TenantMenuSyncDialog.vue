<template>
  <el-dialog
    :model-value="modelValue"
    :title="t('system.tenant.syncMenusTitle', { name: tenantName })"
    width="920px"
    top="6vh"
    :close-on-click-modal="false"
    destroy-on-close
    class="tenant-sync-dialog"
    @update:model-value="(v) => emit('update:modelValue', v)"
  >
    <ErrorState v-if="loadError" :reason="loadError" @retry="load" />
    <template v-else>
      <div v-if="summary" class="tenant-sync-dialog__stats">
        <el-tag type="info" effect="plain">
          {{ t('system.tenant.syncStatTemplate', { n: summary.templateTotal }) }}
        </el-tag>
        <el-tag type="danger" effect="plain">
          {{ t('system.tenant.syncStatMissing', { n: summary.missingCount }) }}
        </el-tag>
        <el-tag type="warning" effect="plain">
          {{ t('system.tenant.syncStatDrift', { n: summary.driftCount }) }}
        </el-tag>
        <el-tag type="success" effect="plain">
          {{ t('system.tenant.syncStatMatched', { n: summary.matchedCount }) }}
        </el-tag>
        <el-tag v-if="summary.tenantOnlyCount > 0" effect="plain">
          {{ t('system.tenant.syncStatTenantOnly', { n: summary.tenantOnlyCount }) }}
        </el-tag>
      </div>

      <p class="tenant-sync-dialog__hint">{{ t('system.tenant.syncMenusHint') }}</p>

      <el-radio-group v-model="statusFilter" class="tenant-sync-dialog__filter">
        <el-radio-button value="ALL">{{ t('system.tenant.syncFilterAll') }}</el-radio-button>
        <el-radio-button value="MISSING">{{ t('system.tenant.syncFilterMissing') }}</el-radio-button>
        <el-radio-button value="DRIFT">{{ t('system.tenant.syncFilterDrift') }}</el-radio-button>
        <el-radio-button value="MATCHED">{{ t('system.tenant.syncFilterMatched') }}</el-radio-button>
      </el-radio-group>

      <el-table
        ref="tableRef"
        v-loading="loading"
        :element-loading-text="t('common.loadingText')"
        :data="treeData"
        row-key="templateMenuId"
        max-height="420"
        :tree-props="{ children: 'children' }"
        @selection-change="onSelectionChange"
      >
        <el-table-column type="selection" width="48" :selectable="rowSelectable" />
        <el-table-column prop="menuName" :label="t('system.tenant.syncColTemplate')" min-width="180" show-overflow-tooltip />
        <el-table-column prop="menuType" :label="t('field.type')" width="72" align="center">
          <template #default="{ row }">
            <el-tag size="small" :type="MENU_TYPE_MAP[row.menuType]?.type || 'info'">
              {{ MENU_TYPE_MAP[row.menuType]?.label || row.menuType }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="perms" :label="t('field.perms')" min-width="140" show-overflow-tooltip>
          <template #default="{ row }">
            <span class="mono">{{ row.perms || '—' }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="path" :label="t('field.path')" width="120" show-overflow-tooltip>
          <template #default="{ row }">
            <span class="mono">{{ row.path || '—' }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="matchStatus" :label="t('system.tenant.syncColStatus')" width="108" align="center">
          <template #default="{ row }">
            <el-tag size="small" :type="statusTagType(row.matchStatus)">
              {{ t(`system.tenant.syncStatus.${row.matchStatus}`) }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column :label="t('system.tenant.syncColDrift')" min-width="120" show-overflow-tooltip>
          <template #default="{ row }">
            <span v-if="row.driftFields?.length" class="tenant-sync-dialog__drift">
              {{ row.driftFields.map((f) => t(`field.${f}`)).join('、') }}
            </span>
            <span v-else class="text-empty">—</span>
          </template>
        </el-table-column>
      </el-table>

      <el-collapse v-if="tenantOnlyMenus.length" class="tenant-sync-dialog__tenant-only">
        <el-collapse-item :title="t('system.tenant.syncTenantOnlyTitle', { n: tenantOnlyMenus.length })">
          <el-table :data="tenantOnlyMenus" size="small" row-key="menuId">
            <el-table-column prop="menuName" :label="t('field.menuName')" min-width="140" />
            <el-table-column prop="menuType" :label="t('field.type')" width="72" align="center">
              <template #default="{ row }">
                {{ MENU_TYPE_MAP[row.menuType]?.label || row.menuType }}
              </template>
            </el-table-column>
            <el-table-column prop="perms" :label="t('field.perms')" min-width="140" show-overflow-tooltip />
          </el-table>
        </el-collapse-item>
      </el-collapse>

      <div class="tenant-sync-dialog__options">
        <el-checkbox v-model="syncRoleGrants">{{ t('system.tenant.syncRoleGrants') }}</el-checkbox>
        <el-checkbox v-model="applyTemplateUpdates">{{ t('system.tenant.applyTemplateUpdates') }}</el-checkbox>
      </div>
    </template>

    <template #footer>
      <el-button :disabled="submitting" @click="emit('update:modelValue', false)">{{ t('common.actions.cancel') }}</el-button>
      <el-button type="primary" :loading="submitting" :disabled="submitting || !selection.length" @click="submit">
        {{ t('system.tenant.syncSubmit', { n: selection.length }) }}
      </el-button>
    </template>
  </el-dialog>
</template>

<script setup>
import { useI18n } from 'vue-i18n'
import { computed, nextTick, ref, watch } from 'vue'
import ErrorState from '@/components/ErrorState.vue'
import { getTenantMenuSyncPreview, applyTenantMenuSync } from '@/api/tenant'
import { MENU_TYPE_MAP } from '@/utils/constants'
import { notifySuccess } from '@/utils/request'

const { t } = useI18n()

const props = defineProps({
  modelValue: { type: Boolean, default: false },
  tenantId: { type: Number, default: null },
  tenantName: { type: String, default: '' }
})

const emit = defineEmits(['update:modelValue', 'success'])

const loading = ref(false)
const submitting = ref(false)
const loadError = ref('')
const summary = ref(null)
const allItems = ref([])
const tenantOnlyMenus = ref([])
const statusFilter = ref('ALL')
const selection = ref([])
const syncRoleGrants = ref(true)
const applyTemplateUpdates = ref(false)
const tableRef = ref(null)

const filteredItems = computed(() => {
  const items = allItems.value
  if (statusFilter.value === 'ALL') {
    return items
  }
  const filter = statusFilter.value
  const byId = new Map(items.map((i) => [i.templateMenuId, i]))
  const wanted = new Set()
  for (const item of items) {
    if (item.matchStatus === filter) {
      let cur = item
      let guard = 0
      while (cur && guard++ < 64) {
        wanted.add(cur.templateMenuId)
        const pid = cur.parentTemplateMenuId
        cur = pid ? byId.get(pid) : null
      }
    }
  }
  return items.filter((i) => wanted.has(i.templateMenuId))
})

const treeData = computed(() => buildTree(filteredItems.value))

watch(
  () => props.modelValue,
  (open) => {
    if (open && props.tenantId != null) {
      load()
    }
  }
)

/** 拉取平台模板与租户的比对结果 */
async function load() {
  loading.value = true
  loadError.value = ''
  selection.value = []
  try {
    const data = await getTenantMenuSyncPreview(props.tenantId)
    summary.value = data?.summary || null
    allItems.value = Array.isArray(data?.items) ? data.items : []
    tenantOnlyMenus.value = Array.isArray(data?.tenantOnlyMenus) ? data.tenantOnlyMenus : []
    await nextTick()
    preselectMissing()
  } catch (e) {
    loadError.value = e?.msg || t('error.network')
    summary.value = null
    allItems.value = []
    tenantOnlyMenus.value = []
  } finally {
    loading.value = false
  }
}

function buildTree(flat) {
  const map = {}
  const roots = []
  for (const item of flat) {
    map[item.templateMenuId] = { ...item, children: [] }
  }
  for (const item of flat) {
    const node = map[item.templateMenuId]
    const pid = item.parentTemplateMenuId
    if (!pid || !map[pid]) {
      roots.push(node)
    } else {
      map[pid].children.push(node)
    }
  }
  return roots
}

function rowSelectable(row) {
  return row.matchStatus === 'MISSING' || row.matchStatus === 'DRIFT'
}

function statusTagType(status) {
  if (status === 'MISSING') return 'danger'
  if (status === 'DRIFT') return 'warning'
  return 'success'
}

function onSelectionChange(rows) {
  selection.value = rows
}

/** 默认勾选所有「租户缺失」的模板节点 */
function preselectMissing() {
  const table = tableRef.value
  if (!table) return
  table.clearSelection()
  const flat = []
  walkTree(treeData.value, flat)
  for (const row of flat) {
    if (row.matchStatus === 'MISSING') {
      table.toggleRowSelection(row, true)
    }
  }
}

function walkTree(nodes, out) {
  for (const node of nodes) {
    out.push(node)
    if (node.children?.length) {
      walkTree(node.children, out)
    }
  }
}

/** 提交勾选的模板 menuId 列表 */
async function submit() {
  if (!selection.value.length) return
  submitting.value = true
  try {
    const templateMenuIds = selection.value.map((r) => r.templateMenuId)
    const data = await applyTenantMenuSync(props.tenantId, {
      templateMenuIds,
      applyTemplateUpdates: applyTemplateUpdates.value,
      syncRoleGrants: syncRoleGrants.value
    })
    const inserted = Number(data?.menusInserted ?? 0)
    const updated = Number(data?.menusUpdated ?? 0)
    const grants = Number(data?.grantsAdded ?? 0)
    notifySuccess(t('system.tenant.syncMenusSuccess', { inserted, updated, grants }))
    emit('success')
    emit('update:modelValue', false)
  } catch (e) {
    /* 统一处理 */
  } finally {
    submitting.value = false
  }
}
</script>

<style scoped lang="scss">
.tenant-sync-dialog__stats {
  display: flex;
  flex-wrap: wrap;
  gap: var(--mtr-space-2);
  margin-bottom: var(--mtr-space-3);
}

.tenant-sync-dialog__hint {
  margin: 0 0 var(--mtr-space-3);
  font-size: var(--mtr-font-size-sm);
  color: var(--mtr-text-secondary);
  line-height: 1.5;
}

.tenant-sync-dialog__filter {
  margin-bottom: var(--mtr-space-3);
}

.tenant-sync-dialog__drift {
  font-size: var(--mtr-font-size-xs);
  color: var(--mtr-text-secondary);
}

.tenant-sync-dialog__tenant-only {
  margin-top: var(--mtr-space-3);
}

.tenant-sync-dialog__options {
  margin-top: var(--mtr-space-3);
  display: flex;
  flex-wrap: wrap;
  gap: var(--mtr-space-4);
}
</style>