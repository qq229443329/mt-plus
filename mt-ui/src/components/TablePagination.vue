<template>
  <div class="table-pager">
    <el-pagination
      background
      :total="total"
      :page-sizes="pageSizes"
      :current-page="pageNum"
      :page-size="pageSize"
      :disabled="disabled"
      layout="total, sizes, prev, pager, next, jumper"
      @current-change="handleCurrentChange"
      @size-change="handleSizeChange"
    />
  </div>
</template>

<script setup>
const props = defineProps({
  total: { type: Number, default: 0 },
  pageNum: { type: Number, default: 1 },
  pageSize: { type: Number, default: 10 },
  pageSizes: { type: Array, default: () => [10, 20, 50, 100] },
  disabled: { type: Boolean, default: false }
})
const emit = defineEmits(['update:pageNum', 'update:pageSize', 'change'])

function handleCurrentChange(value) {
  emit('update:pageNum', value)
  emit('change')
}

/** pageSize 变化时 pageNum 重置为 1（§3.0(4)） */
function handleSizeChange(value) {
  emit('update:pageSize', value)
  if (props.pageNum !== 1) emit('update:pageNum', 1)
  emit('change')
}
</script>
