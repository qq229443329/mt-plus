package com.mt.framework.cache;

import java.time.Duration;

/**
 * 缓存抽象。
 * <p>
 * 抽出接口的原因（N-07 与可测性）：
 * <ul>
 * <li>生产实现 {@link RedisCacheStore}（多实例共享，会话/版本号/验证码一致）；</li>
 * <li>离线与单测实现 {@link InMemoryCacheStore}（本机 Redis 需密码且凭据未提供
 * 本地仓库也无 embedded-redis 依赖）。</li>
 * </ul>
 * 选择方式：{@code mt.cache.store=redis|memory}（默认 redis）。
 *
 * @author shang
 */
public interface CacheStore {

    String get(String key);

    void set(String key, String value, Duration ttl);

    /**
     * SETNX 语义：仅当键不存在时写入。
     *
     * @return true 表示写入成功（键此前不存在）
     */
    boolean setIfAbsent(String key, String value, Duration ttl);

    boolean delete(String key);

    /**
     * 自增 1（不存在时从 0 开始，返回自增后的值），并刷新 TTL。
     */
    long increment(String key, Duration ttl);

    boolean exists(String key);

    /**
     * 剩余存活秒数：-1 表示无过期时间，-2 表示键不存在（与 Redis TTL 语义一致）。
     */
    long ttlSeconds(String key);
}
