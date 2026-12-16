<template>
  <el-dialog
    v-model="visibleProxy"
    :title="kind === 'image' ? t('system.oss.uploadImage') : t('system.oss.uploadFile')"
    width="480px"
    :close-on-click-modal="false"
    destroy-on-close
    @closed="reset"
  >
    <el-form label-width="72px" class="oss-upload-form">
      <el-form-item :label="t('system.oss.fileName')">
        <!-- 文档：选取文件按钮 -->
        <template v-if="kind === 'file'">
          <el-upload
            ref="fileUploadRef"
            :auto-upload="false"
            :show-file-list="false"
            :limit="1"
            accept=".doc,.docx,.xls,.xlsx,.ppt,.pptx,.txt,.pdf"
            :on-change="onFileChange"
            :on-exceed="onExceed"
          >
            <el-button type="primary">{{ t('system.oss.pickFile') }}</el-button>
          </el-upload>
          <div v-if="picked?.name" class="oss-picked-name">{{ picked.name }}</div>
        </template>
        <!-- 图片：方框 + 号 -->
        <el-upload
          v-else
          class="oss-image-uploader"
          :auto-upload="false"
          :show-file-list="false"
          accept=".png,.jpg,.jpeg,image/png,image/jpeg"
          :on-change="onFileChange"
        >
          <div v-if="previewUrl" class="oss-image-preview">
            <img :src="previewUrl" alt="" />
          </div>
          <div v-else class="oss-image-trigger">
            <el-icon :size="28"><Plus /></el-icon>
          </div>
        </el-upload>
      </el-form-item>
    </el-form>

    <p class="oss-upload-hint">
      <template v-if="kind === 'file'">
        {{ t('system.oss.uploadHintPlease') }}
        {{ t('system.oss.uploadHintSizeNotOver') }}
        <span class="oss-upload-em">{{ t('system.oss.uploadFileMaxSize') }}</span>
        {{ t('system.oss.uploadHintFormat') }}
        <span class="oss-upload-em">{{ t('system.oss.uploadFileFormats') }}</span>
        {{ t('system.oss.uploadHintSuffix') }}
      </template>
      <template v-else>
        {{ t('system.oss.uploadHintPlease') }}
        {{ t('system.oss.uploadHintSizeNotOver') }}
        <span class="oss-upload-em">{{ t('system.oss.uploadImageMaxSize') }}</span>
        {{ t('system.oss.uploadHintFormat') }}
        <span class="oss-upload-em">{{ t('system.oss.uploadImageFormats') }}</span>
        {{ t('system.oss.uploadHintSuffix') }}
      </template>
    </p>

    <template #footer>
      <el-button @click="visibleProxy = false">{{ t('common.actions.cancel') }}</el-button>
      <el-button type="primary" :loading="submitting" @click="confirm">
        {{ t('common.actions.confirm') }}
      </el-button>
    </template>
  </el-dialog>
</template>

<script setup>
import { computed, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { Plus } from '@element-plus/icons-vue'
import { ElMessage } from 'element-plus'
import { uploadOss } from '@/api/oss'
import { notifySuccess } from '@/utils/request'

const FILE_MAX = 5 * 1024 * 1024
const IMAGE_MAX = 5 * 1024 * 1024
const FILE_EXT = new Set(['doc', 'docx', 'xls', 'xlsx', 'ppt', 'pptx', 'txt', 'pdf'])
const IMAGE_EXT = new Set(['png', 'jpg', 'jpeg'])

const props = defineProps({
  modelValue: { type: Boolean, default: false },
  /** file | image */
  kind: { type: String, default: 'file' }
})

const emit = defineEmits(['update:modelValue', 'success'])

const { t } = useI18n()

const picked = ref(null)
const previewUrl = ref('')
const submitting = ref(false)
const fileUploadRef = ref(null)

const visibleProxy = computed({
  get: () => props.modelValue,
  set: (v) => emit('update:modelValue', v)
})

watch(
  () => props.modelValue,
  (open) => {
    if (open) {
      reset()
    }
  }
)

/**
 * 从原始文件名解析小写扩展名（不含点）。
 */
function extension(name) {
  if (!name) return ''
  const i = name.lastIndexOf('.')
  if (i < 0 || i === name.length - 1) return ''
  return name.slice(i + 1).toLowerCase()
}

/**
 * 选取文件变更（单文件）。
 */
function onFileChange(uploadFile) {
  const raw = uploadFile?.raw
  if (!raw) return
  const err = validateRaw(raw)
  if (err) {
    ElMessage.warning(err)
    clearPicked()
    return
  }
  setPicked(raw)
}

function onExceed() {
  ElMessage.warning(t('system.oss.uploadSingleOnly'))
}

/**
 * 客户端校验类型与大小。
 */
function validateRaw(raw) {
  const ext = extension(raw.name)
  const k = props.kind === 'image' ? 'image' : 'file'
  if (k === 'image') {
    if (!IMAGE_EXT.has(ext)) {
      return t('system.oss.uploadInvalidImageType')
    }
    if (raw.size > IMAGE_MAX) {
      return t('system.oss.uploadImageTooLarge', { size: t('system.oss.uploadImageMaxSize') })
    }
  } else {
    if (!FILE_EXT.has(ext)) {
      return t('system.oss.uploadInvalidFileType')
    }
    if (raw.size > FILE_MAX) {
      return t('system.oss.uploadFileTooLarge', { size: t('system.oss.uploadFileMaxSize') })
    }
  }
  return ''
}

function setPicked(raw) {
  revokePreview()
  picked.value = raw
  if (props.kind === 'image' && raw) {
    previewUrl.value = URL.createObjectURL(raw)
  }
}

function clearPicked() {
  picked.value = null
  revokePreview()
  fileUploadRef.value?.clearFiles?.()
}

function revokePreview() {
  if (previewUrl.value) {
    URL.revokeObjectURL(previewUrl.value)
    previewUrl.value = ''
  }
}

function reset() {
  clearPicked()
  submitting.value = false
}

/**
 * 确定：提交上传。
 */
async function confirm() {
  if (!picked.value) {
    ElMessage.warning(t('system.oss.uploadPickFirst'))
    return
  }
  const err = validateRaw(picked.value)
  if (err) {
    ElMessage.warning(err)
    return
  }
  submitting.value = true
  try {
    await uploadOss(picked.value, props.kind === 'image' ? 'image' : 'file')
    notifySuccess(t('system.oss.uploadOk'))
    visibleProxy.value = false
    emit('success')
  } catch {
    /* request 层已提示 */
  } finally {
    submitting.value = false
  }
}
</script>

<style scoped lang="scss">
.oss-upload-form {
  margin-bottom: 0;
}

.oss-picked-name {
  margin-top: 8px;
  font-size: 13px;
  color: var(--el-text-color-regular);
  word-break: break-all;
}

.oss-upload-hint {
  margin: 8px 0 0;
  font-size: 13px;
  line-height: 1.6;
  color: var(--el-text-color-secondary);
}

.oss-upload-em {
  color: var(--el-color-danger);
}

.oss-image-uploader {
  :deep(.el-upload) {
    border: 1px dashed var(--el-border-color);
    border-radius: 6px;
    cursor: pointer;
    overflow: hidden;
    transition: border-color 0.2s;
    &:hover {
      border-color: var(--el-color-primary);
    }
  }
}

.oss-image-trigger {
  width: 120px;
  height: 120px;
  display: flex;
  align-items: center;
  justify-content: center;
  color: var(--el-text-color-placeholder);
  background: var(--el-fill-color-blank);
}

.oss-image-preview {
  width: 120px;
  height: 120px;
  display: flex;
  align-items: center;
  justify-content: center;
  img {
    max-width: 100%;
    max-height: 100%;
    object-fit: contain;
  }
}
</style>