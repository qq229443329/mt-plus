import { defineStore } from 'pinia'
import {
  clearAllLockScreenStorage,
  clearLockScreenStorage,
  getLockAuthMarker,
  hashLockPassword,
  readLockPasswordHash,
  readLockScreenVerifier,
  writeLockPasswordHash
} from '@/utils/lockScreen'
import { useTenantSettingsStore } from '@/stores/tenantSettings'

function maxFailAttempts() {
  try {
    return useTenantSettingsStore().maxLockFailAttempts
  } catch {
    return 5
  }
}

/** 解锁尝试结果 */
export const UnlockResult = {
  OK: 'ok',
  WRONG: 'wrong',
  LOCKED_OUT: 'locked_out',
  /** 本地无有效锁屏摘要（会话变化或数据丢失） */
  NO_LOCK_STATE: 'no_lock_state'
}

/**
 * 锁屏状态：遮罩展示、解锁面板；独立锁屏口令摘要存 sessionStorage（按 userId + 会话标记）
 */
export const useLockScreenStore = defineStore('lockScreen', {
  state: () => ({
    /** 是否处于锁屏遮罩 */
    locked: false,
    /** true：解锁表单；false：时钟页 */
    showUnlockForm: false,
    /** 连续解锁失败次数（达上限强制回登录） */
    unlockFailCount: 0
  }),

  getters: {
    unlockAttemptsRemaining: (state) => Math.max(0, maxFailAttempts() - state.unlockFailCount)
  },

  actions: {
    /**
     * 设置锁屏：保存密码摘要并进入遮罩时钟页
     */
    async lock(userId, password) {
      if (!userId || !password) return false
      const marker = getLockAuthMarker()
      if (!marker) return false
      const hash = await hashLockPassword(userId, password, marker)
      writeLockPasswordHash(userId, hash)
      this.unlockFailCount = 0
      this.showUnlockForm = false
      this.locked = true
      return true
    },

    /**
     * 校验锁屏密码；失败累计次数，达到上限返回 locked_out
     * @returns {Promise<'ok'|'wrong'|'locked_out'>}
     */
    async attemptUnlock(userId, password) {
      const max = maxFailAttempts()
      if (this.unlockFailCount >= max) {
        return UnlockResult.LOCKED_OUT
      }
      if (!password) {
        this._recordFailedAttempt()
        return this.unlockFailCount >= max
          ? UnlockResult.LOCKED_OUT
          : UnlockResult.WRONG
      }
      const verifier = readLockScreenVerifier(userId)
      if (!verifier?.hash) {
        return UnlockResult.NO_LOCK_STATE
      }
      const hash = await hashLockPassword(userId, password, verifier.marker)
      if (hash !== verifier.hash) {
        this._recordFailedAttempt()
        return this.unlockFailCount >= max
          ? UnlockResult.LOCKED_OUT
          : UnlockResult.WRONG
      }
      this.unlockFailCount = 0
      return UnlockResult.OK
    },

    _recordFailedAttempt() {
      this.unlockFailCount = Math.min(maxFailAttempts(), this.unlockFailCount + 1)
    },

    openUnlockForm() {
      if (!this.locked) return
      if (this.unlockFailCount >= maxFailAttempts()) return
      this.showUnlockForm = true
    },

    backToClock() {
      this.showUnlockForm = false
    },

    unlockSuccess() {
      this.locked = false
      this.showUnlockForm = false
      this.unlockFailCount = 0
    },

    /** 新登录成功后仅复位 UI 状态（保留 authMarker，由 login 刚写入） */
    clearUiState() {
      this.locked = false
      this.showUnlockForm = false
      this.unlockFailCount = 0
    },

    /**
     * 登出或会话结束：清空锁屏
     */
    reset(userId) {
      clearAllLockScreenStorage(userId)
      this.locked = false
      this.showUnlockForm = false
      this.unlockFailCount = 0
    },

    /**
     * 用户切换或刷新后恢复锁屏状态
     * @param {string|number|null} userId 当前用户
     * @param {string|number|null} previousUserId 上一次用户（用于清理残留）
     */
    restoreForUser(userId, previousUserId) {
      if (previousUserId && previousUserId !== userId) {
        clearLockScreenStorage(previousUserId)
        this.unlockFailCount = 0
      }
      if (!userId) {
        this.reset()
        return
      }
      if (this.unlockFailCount >= maxFailAttempts()) {
        this.reset(userId)
        return
      }
      const hasHash = !!readLockPasswordHash(userId)
      if (this.locked && hasHash) {
        this.showUnlockForm = false
        return
      }
      if (this.locked && !hasHash) {
        this.reset(userId)
      }
    }
  },

  persist: {
    key: 'mtrb:lockScreen',
    storage: sessionStorage,
    paths: ['locked', 'showUnlockForm', 'unlockFailCount']
  }
})