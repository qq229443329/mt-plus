package com.mt.framework.security;

import com.mt.framework.cache.CacheStore;
import com.mt.framework.core.MtConstants;
import org.springframework.stereotype.Service;

import java.time.Duration;

/**
 * 登录失败锁定。
 * <p>
 * 计数键 {@code mtrbac:loginfail:{tenantId}:{username}}（滚动 TTL = 锁定时长）；
 * 锁定键 {@code mtrbac:loginlock:{tenantId}:{username}}（TTL = 剩余锁定时间）。
 * <p>
 * 关键规则：
 * <ul>
 * <li>锁定期间<b>不校验密码</b>（防通过响应差异探测）；</li>
 * <li>登录成功立即清零；</li>
 * <li>租户编码不存在的尝试<b>不计数</b>。</li>
 * </ul>
 *
 * @author shang
 */
@Service
public class LoginFailGuard {

    private final CacheStore cache;

    public LoginFailGuard(CacheStore cache) {
        this.cache = cache;
    }

    private static String failKey(long tenantId, String username) {
        return MtConstants.KEY_PREFIX + "loginfail:" + tenantId + ":" + username;
    }

    private static String lockKey(long tenantId, String username) {
        return MtConstants.KEY_PREFIX + "loginlock:" + tenantId + ":" + username;
    }

    /**
     * @return 剩余锁定分钟数；0 表示未锁定
     */
    public long lockedRemainMinutes(long tenantId, String username) {
        long ttl = cache.ttlSeconds(lockKey(tenantId, username));
        if (ttl < 0) {
            return 0L;
        }
        long minutes = (ttl + 59) / 60;
        return Math.max(1L, minutes);
    }

    public boolean isLocked(long tenantId, String username) {
        return cache.exists(lockKey(tenantId, username));
    }

    /**
     * 记录一次失败；达到阈值则加锁并清空计数。
     */
    public void onFailure(long tenantId, String username, int maxFail, int lockMinutes) {
        Duration window = Duration.ofMinutes(Math.max(1, lockMinutes));
        long count = cache.increment(failKey(tenantId, username), window);
        if (count >= Math.max(1, maxFail)) {
            cache.set(lockKey(tenantId, username),
                    String.valueOf(System.currentTimeMillis() + window.toMillis()), window);
            cache.delete(failKey(tenantId, username));
        }
    }

    public void onSuccess(long tenantId, String username) {
        cache.delete(failKey(tenantId, username));
        cache.delete(lockKey(tenantId, username));
    }
}
