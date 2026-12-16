import { computed, ref } from 'vue'
import { listDictData } from '@/api/dict'

export const OSS_SERVICE_DICT = 'oss_service_provider'

export const FALLBACK_OSS_PROVIDERS = [
  { dictLabel: '阿里云', dictValue: 'aliyun' },
  { dictLabel: '腾讯云', dictValue: 'tencent' },
  { dictLabel: '华为云', dictValue: 'huawei' },
  { dictLabel: '七牛云', dictValue: 'qiniu' },
  { dictLabel: 'minIO', dictValue: 'minio' },
  { dictLabel: '其他', dictValue: 'other' }
]

/**
 * OSS 服务商字典（下拉与列表展示）。
 */
export function useOssProviderDict() {
  const providerOptions = ref([])

  const providerLabelMap = computed(() => {
    const map = {}
    for (const o of providerOptions.value) {
      map[o.dictValue] = o.dictLabel
    }
    return map
  })

  function providerLabel(value) {
    if (!value) return ''
    return providerLabelMap.value[value] || value
  }

  async function loadProviderDict() {
    try {
      const data = await listDictData(OSS_SERVICE_DICT)
      providerOptions.value = Array.isArray(data) && data.length ? data : FALLBACK_OSS_PROVIDERS
    } catch {
      providerOptions.value = FALLBACK_OSS_PROVIDERS
    }
  }

  return { providerOptions, providerLabel, loadProviderDict }
}