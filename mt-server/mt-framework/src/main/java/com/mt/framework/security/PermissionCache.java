package com.mt.framework.security;

import com.mt.framework.cache.CacheStore;
import com.mt.framework.core.MtConstants;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.function.Supplier;

/**
 * 权限缓存。
 * <p>
 * 读路径：{@code GET ver} → {@code GET perm:{t}:{u}:v{ver}} → MISS 则回源并 SETEX 300s。
 * 失效路径：{@code INCR ver}（事务提交后执行），旧版本键成为孤儿，由 TTL 自然回收。
 * <p>
 * 为什么不用"删键"：删键与并发回填之间存在竞态（可能回填脏值）；版本号方案中
 * 旧键即使被回填也不可再被读到（键名已变），天然免疫该竞态。
 *
 * @author shang
 */
@Slf4j
@Service
public class PermissionCache {

    /** 缓存值 TTL（秒） */
    private static final Duration CACHE_TTL = Duration.ofSeconds(300);

    /** 版本键 TTL（天） */
    private static final Duration VERSION_TTL = Duration.ofDays(7);

    private final CacheStore cache;

    public PermissionCache(CacheStore cache) {
        this.cache = cache;
    }

    private static String versionKey(long tenantId, long userId) {
        return MtConstants.KEY_PREFIX + "perm:ver:" + tenantId + ":" + userId;
    }

    private static String dataKey(long tenantId, long userId, long version) {
        return MtConstants.KEY_PREFIX + "perm:" + tenantId + ":" + userId + ":v" + version;
    }

    public long currentVersion(long tenantId, long userId) {
        String raw = cache.get(versionKey(tenantId, userId));
        if (raw == null || raw.isBlank()) {
            return 0L;
        }
        try {
            return Long.parseLong(raw);
        } catch (NumberFormatException e) {
            return 0L;
        }
    }

    /**
     * 取权限码集合：命中缓存直接返回，未命中回源并写入缓存。
     */
    public Set<String> getOrLoad(long tenantId, long userId, Supplier<Set<String>> loader) {
        long version = currentVersion(tenantId, userId);
        String cached = cache.get(dataKey(tenantId, userId, version));
        if (cached != null) {
            return decode(cached);
        }
        Set<String> codes = loader.get();
        if (codes == null) {
            codes = Set.of();
        }
        cache.set(dataKey(tenantId, userId, version), encode(codes), CACHE_TTL);
        return codes;
    }

    /**
     * 失效指定用户的权限缓存（必须由调用方在事务 afterCommit 中执行）。
     */
    public void invalidate(long tenantId, Collection<Long> userIds) {
        if (userIds == null || userIds.isEmpty()) {
            return;
        }
        for (Long userId : userIds) {
            if (userId == null) {
                continue;
            }
            long newVersion = cache.increment(versionKey(tenantId, userId), VERSION_TTL);
            log.debug("权限缓存失效：tenantId={}, userId={}, newVersion={}", tenantId, userId, newVersion);
        }
    }

    public void invalidate(long tenantId, long userId) {
        invalidate(tenantId, java.util.List.of(userId));
    }

    private static String encode(Set<String> codes) {
        return String.join("\n", codes);
    }

    private static Set<String> decode(String raw) {
        if (raw.isEmpty()) {
            return Set.of();
        }
        Set<String> result = new LinkedHashSet<>();
        for (String part : raw.split("\n")) {
            if (!part.isBlank()) {
                result.add(part);
            }
        }
        return result;
    }
}
