package com.mt.framework.cache;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 内存缓存实现（单测或显式 mt.cache.store=memory）。
 * <p>
 * <b>仅限单实例</b>：多实例部署必须使用 {@link RedisCacheStore}，否则会话与权限版本号不一致。
 * 过期采用惰性判定（读时检查并清理），无后台线程。
 *
 * @author shang
 */
@Component
@ConditionalOnProperty(name = "mt.cache.store", havingValue = "memory")
public class InMemoryCacheStore implements CacheStore {

    private record Entry(String value, long expireAtMillis) {
        boolean expired(long now) {
            return expireAtMillis > 0 && now >= expireAtMillis;
        }
    }

    private final Map<String, Entry> store = new ConcurrentHashMap<>();

    private final Map<String, AtomicLong> counters = new ConcurrentHashMap<>();

    @Override
    public String get(String key) {
        Entry entry = store.get(key);
        if (entry == null) {
            return null;
        }
        if (entry.expired(System.currentTimeMillis())) {
            store.remove(key);
            return null;
        }
        return entry.value();
    }

    @Override
    public void set(String key, String value, Duration ttl) {
        long expireAt = (ttl == null || ttl.isZero() || ttl.isNegative())
                ? 0L : System.currentTimeMillis() + ttl.toMillis();
        store.put(key, new Entry(value, expireAt));
    }

    @Override
    public boolean setIfAbsent(String key, String value, Duration ttl) {
        if (get(key) != null) {
            return false;
        }
        set(key, value, ttl);
        return true;
    }

    @Override
    public boolean delete(String key) {
        counters.remove(key);
        return store.remove(key) != null;
    }

    @Override
    public long increment(String key, Duration ttl) {
        AtomicLong counter = counters.computeIfAbsent(key, k -> new AtomicLong(0L));
        long value = counter.incrementAndGet();
        set(key, String.valueOf(value), ttl);
        return value;
    }

    @Override
    public boolean exists(String key) {
        return get(key) != null;
    }

    @Override
    public long ttlSeconds(String key) {
        Entry entry = store.get(key);
        if (entry == null) {
            return -2L;
        }
        if (entry.expireAtMillis() <= 0) {
            return -1L;
        }
        long remain = entry.expireAtMillis() - System.currentTimeMillis();
        if (remain <= 0) {
            store.remove(key);
            return -2L;
        }
        return Math.max(1L, remain / 1000L);
    }

    /** 测试辅助：清空全部数据 */
    public void clearAll() {
        store.clear();
        counters.clear();
    }
}
