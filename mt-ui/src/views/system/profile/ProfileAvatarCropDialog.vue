<template>
  <el-dialog
    v-model="visibleProxy"
    :title="t('profile.avatarDialogTitle')"
    width="720px"
    :close-on-click-modal="false"
    destroy-on-close
    class="profile-avatar-dialog"
    @opened="onDialogOpened"
    @closed="onDialogClosed"
  >
    <div class="profile-avatar-crop">
      <div class="profile-avatar-crop__editor">
        <div class="profile-avatar-crop__stage">
          <img ref="imageRef" :src="imgSrc" alt="" class="profile-avatar-crop__image" />
        </div>
        <div class="profile-avatar-crop__toolbar">
          <el-upload
            :show-file-list="false"
            accept=".png,.jpg,.jpeg,image/png,image/jpeg"
            :auto-upload="false"
            :on-change="onFileChange"
          >
            <el-button>{{ t('profile.avatarPick') }}<el-icon class="profile-avatar-crop__pick-icon"><Upload /></el-icon></el-button>
          </el-upload>
          <el-button-group class="profile-avatar-crop__ops">
            <el-button :icon="Refresh" :title="t('profile.avatarReset')" @click="resetCrop" />
            <el-button :icon="Sort" :title="t('profile.avatarFlipY')" @click="flipVertical" />
            <el-button :icon="Switch" :title="t('profile.avatarFlipX')" @click="flipHorizontal" />
            <el-button :icon="RefreshLeft" :title="t('profile.avatarRotateLeft')" @click="rotateLeft" />
            <el-button :icon="RefreshRight" :title="t('profile.avatarRotateRight')" @click="rotateRight" />
            <el-button :icon="ZoomIn" :title="t('profile.avatarZoomIn')" @click="zoomIn" />
            <el-button :icon="ZoomOut" :title="t('profile.avatarZoomOut')" @click="zoomOut" />
          </el-button-group>
        </div>
      </div>
      <div class="profile-avatar-crop__side">
        <div class="profile-avatar-crop__preview-wrap">
          <div class="profile-avatar-crop__preview" />
        </div>
        <p class="profile-avatar-crop__preview-hint">200 × 200</p>
        <el-button type="primary" class="profile-avatar-crop__submit" :loading="submitting" @click="submit">
          {{ t('profile.avatarSubmit') }}
        </el-button>
      </div>
    </div>
  </el-dialog>
</template>

<script setup>
import { computed, nextTick, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import Cropper from 'cropperjs'
import 'cropperjs/dist/cropper.css'
import {
  Refresh,
  RefreshLeft,
  RefreshRight,
  Sort,
  Switch,
  Upload,
  ZoomIn,
  ZoomOut
} from '@element-plus/icons-vue'
import { ElMessage } from 'element-plus'
import { uploadOss } from '@/api/oss'
import { updateProfile } from '@/api/profile'
import { notifySuccess } from '@/utils/request'
import { requiredText } from '@/utils/validate'

const CROP_SIZE = 200
const IMAGE_MAX = 5 * 1024 * 1024
const IMAGE_EXT = new Set(['png', 'jpg', 'jpeg'])
/** 相对初始显示比例，放大/缩小各最多 10 倍（即 0.1×～10×） */
const ZOOM_LIMIT = 10

const props = defineProps({
  modelValue: { type: Boolean, default: false },
  /** 当前头像地址，用于弹框打开时默认载入 */
  avatarUrl: { type: String, default: '' },
  /** 提交资料时携带的昵称（后端 P2 必填） */
  nickname: { type: String, default: '' },
  phone: { type: String, default: '' },
  email: { type: String, default: '' },
  gender: { type: String, default: '0' }
})

const emit = defineEmits(['update:modelValue', 'success'])

const { t } = useI18n()

const visibleProxy = computed({
  get: () => props.modelValue,
  set: (v) => emit('update:modelValue', v)
})

const imageRef = ref(null)
const imgSrc = ref('')
const submitting = ref(false)
let cropper = null
let objectUrlToRevoke = null
/** 载入/复位后画布相对自然宽度的基准缩放比，用于钳制 zoom */
let baseZoomRatio = 1

/**
 * 弹框打开后初始化裁剪器（需等 img 挂载）
 */
async function onDialogOpened() {
  imgSrc.value = props.avatarUrl || ''
  await nextTick()
  initCropper()
}

/**
 * 销毁裁剪实例并释放本地预览 URL
 */
function onDialogClosed() {
  destroyCropper()
  revokeObjectUrl()
  imgSrc.value = ''
}

function revokeObjectUrl() {
  if (objectUrlToRevoke) {
    URL.revokeObjectURL(objectUrlToRevoke)
    objectUrlToRevoke = null
  }
}

/**
 * 记录当前画布缩放比，作为放大/缩小 10 倍限制的基准
 */
function captureBaseZoomRatio() {
  if (!cropper) return
  const { width, naturalWidth } = cropper.getCanvasData()
  if (naturalWidth > 0) {
    baseZoomRatio = width / naturalWidth
  }
}

/**
 * 限制缩放范围在基准的 1/10～10 倍（含滚轮与按钮触发的 zoom）
 */
function handleCropperZoom(event) {
  const { ratio } = event.detail
  const max = baseZoomRatio * ZOOM_LIMIT
  const min = baseZoomRatio / ZOOM_LIMIT
  if (ratio > max || ratio < min) {
    event.preventDefault()
  }
}

/**
 * 创建 Cropper 实例，固定 1:1 裁剪与 200×200 预览
 */
function initCropper() {
  destroyCropper()
  const el = imageRef.value
  if (!el || !imgSrc.value) return
  baseZoomRatio = 1
  cropper = new Cropper(el, {
    aspectRatio: 1,
    // viewMode 0：允许画布小于裁剪框，初始尺寸也可继续缩小（viewMode 1 会锁定 minCanvas ≥ 裁剪框）
    viewMode: 0,
    dragMode: 'move',
    preview: '.profile-avatar-crop__preview',
    autoCropArea: 1,
    center: true,
    background: true,
    responsive: true,
    restore: false,
    checkCrossOrigin: false,
    checkOrientation: false,
    cropBoxMovable: true,
    cropBoxResizable: true,
    toggleDragModeOnDblclick: false,
    minCropBoxWidth: CROP_SIZE,
    minCropBoxHeight: CROP_SIZE,
    ready() {
      captureBaseZoomRatio()
    },
    zoom: handleCropperZoom
  })
}

function destroyCropper() {
  if (cropper) {
    cropper.destroy()
    cropper = null
  }
}

watch(imgSrc, async () => {
  if (!visibleProxy.value) return
  await nextTick()
  initCropper()
})

function fileExt(name) {
  const i = name.lastIndexOf('.')
  return i >= 0 ? name.slice(i + 1).toLowerCase() : ''
}

/**
 * 校验并载入本地图片
 */
function onFileChange(uploadFile) {
  const raw = uploadFile?.raw
  if (!raw) return
  const ext = fileExt(raw.name)
  if (!IMAGE_EXT.has(ext)) {
    ElMessage.warning(t('system.oss.uploadInvalidImageType'))
    return
  }
  if (raw.size > IMAGE_MAX) {
    ElMessage.warning(t('system.oss.uploadImageTooLarge', { size: t('system.oss.uploadImageMaxSize') }))
    return
  }
  revokeObjectUrl()
  objectUrlToRevoke = URL.createObjectURL(raw)
  imgSrc.value = objectUrlToRevoke
}

/** 顺时针旋转 45° */
function rotateRight() {
  cropper?.rotate(45)
}

/** 逆时针旋转 45° */
function rotateLeft() {
  cropper?.rotate(-45)
}

/** 放大 */
function zoomIn() {
  cropper?.zoom(0.1)
}

/** 缩小 */
function zoomOut() {
  cropper?.zoom(-0.1)
}

/** 复位裁剪与变换 */
function resetCrop() {
  cropper?.reset()
  captureBaseZoomRatio()
}

/** 水平翻转 */
function flipHorizontal() {
  if (!cropper) return
  const scaleX = cropper.getData().scaleX || 1
  cropper.scaleX(scaleX === -1 ? 1 : -1)
}

/** 垂直翻转 */
function flipVertical() {
  if (!cropper) return
  const scaleY = cropper.getData().scaleY || 1
  cropper.scaleY(scaleY === -1 ? 1 : -1)
}

/**
 * 导出 200×200 图片并上传 OSS，再更新个人资料头像字段
 */
function submit() {
  if (!cropper) {
    ElMessage.warning(t('profile.avatarPickFirst'))
    return
  }
  const nickname = (props.nickname || '').trim()
  if (!nickname) {
    ElMessage.warning(requiredText('nickname'))
    return
  }
  submitting.value = true
  const canvas = cropper.getCroppedCanvas({
    width: CROP_SIZE,
    height: CROP_SIZE,
    imageSmoothingEnabled: true,
    imageSmoothingQuality: 'high'
  })
  canvas.toBlob(
    async (blob) => {
      if (!blob) {
        submitting.value = false
        return
      }
      try {
        const file = new File([blob], 'avatar.jpg', { type: 'image/jpeg' })
        const uploaded = (await uploadOss(file, 'image')) || {}
        const url = uploaded.url || ''
        if (!url) {
          ElMessage.error(t('profile.avatarUploadFailed'))
          return
        }
        await updateProfile({
          nickname,
          phone: props.phone || null,
          email: props.email || null,
          gender: props.gender,
          avatar: url
        })
        notifySuccess(t('profile.avatarSaved'))
        emit('success', url)
        visibleProxy.value = false
      } catch (e) {
        /* 统一处理 */
      } finally {
        submitting.value = false
      }
    },
    'image/jpeg',
    0.92
  )
}
</script>

<style scoped lang="scss">
.profile-avatar-crop {
  display: flex;
  gap: var(--mtr-space-4);
  align-items: flex-start;
}

.profile-avatar-crop__editor {
  flex: 1;
  min-width: 0;
}

.profile-avatar-crop__stage {
  width: 100%;
  height: 360px;
  background-color: #1e1e1e;
  background-image:
    linear-gradient(45deg, #2a2a2a 25%, transparent 25%),
    linear-gradient(-45deg, #2a2a2a 25%, transparent 25%),
    linear-gradient(45deg, transparent 75%, #2a2a2a 75%),
    linear-gradient(-45deg, transparent 75%, #2a2a2a 75%);
  background-size: 16px 16px;
  background-position:
    0 0,
    0 8px,
    8px -8px,
    -8px 0;
  overflow: hidden;

  :deep(.cropper-view-box),
  :deep(.cropper-face) {
    border-radius: 0;
  }

  :deep(.cropper-view-box) {
    outline: 1px solid var(--el-color-primary);
    outline-color: rgba(64, 158, 255, 0.9);
  }
}

.profile-avatar-crop__image {
  display: block;
  max-width: 100%;
}

.profile-avatar-crop__toolbar {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: var(--mtr-space-2);
  margin-top: var(--mtr-space-2);
}

.profile-avatar-crop__pick-icon {
  margin-left: 4px;
}

.profile-avatar-crop__ops {
  flex-wrap: wrap;
}

.profile-avatar-crop__side {
  width: 160px;
  flex-shrink: 0;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: var(--mtr-space-3);
  padding-top: var(--mtr-space-2);
}

.profile-avatar-crop__preview-wrap {
  width: 120px;
  height: 120px;
  border-radius: 50%;
  overflow: hidden;
  box-shadow: 0 4px 14px rgba(0, 0, 0, 0.18);
  background: var(--mtr-bg-container);
}

.profile-avatar-crop__preview {
  width: 120px;
  height: 120px;
  overflow: hidden;
}

.profile-avatar-crop__preview-hint {
  margin: 0;
  font: var(--mtr-font-xs);
  color: var(--mtr-text-secondary);
}

.profile-avatar-crop__submit {
  width: 100%;
}
</style>