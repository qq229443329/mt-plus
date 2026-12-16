package com.mt.framework.cache;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 内存缓存实现（离线 / 单测替身）语义测试，对齐 Redis 行为。
 *
 * @author shang
 */
class InMemoryCacheStoreTest {

    private InMemoryCacheStore store;

    @BeforeEach
    void setUp() {
        store = new InMemoryCacheStore();
    }

    @Test
    @DisplayName("set/get/delete 基本语义")
    void basicOps() {
        store.set("k1", "v1", Duration.ofMinutes(1));
        assertThat(store.get("k1")).isEqualTo("v1");
        assertThat(store.exists("k1")).isTrue();
        assertThat(store.delete("k1")).isTrue();
        assertThat(store.get("k1")).isNull();
        assertThat(store.exists("k1")).isFalse();
    }

    @Test
    @DisplayName("TTL 到期后读不到（惰性过期）")
    void expiry() throws Exception {
        store.set("k2", "v2", Duration.ofMillis(80));
        assertThat(store.get("k2")).isEqualTo("v2");
        Thread.sleep(150);
        assertThat(store.get("k2")).isNull();
        assertThat(store.ttlSeconds("k2")).isEqualTo(-2L);
    }

    @Test
    @DisplayName("ttlSeconds 语义与 Redis 一致：-1 无过期、-2 不存在")
    void ttlSemantics() {
        assertThat(store.ttlSeconds("absent")).isEqualTo(-2L);
        store.set("k3", "v3", null);
        assertThat(store.ttlSeconds("k3")).isEqualTo(-1L);
        store.set("k4", "v4", Duration.ofSeconds(120));
        assertThat(store.ttlSeconds("k4")).isBetween(110L, 120L);
    }

    @Test
    @DisplayName("setIfAbsent 只在键不存在时写入")
    void setIfAbsent() {
        assertThat(store.setIfAbsent("k5", "a", Duration.ofMinutes(1))).isTrue();
        assertThat(store.setIfAbsent("k5", "b", Duration.ofMinutes(1))).isFalse();
        assertThat(store.get("k5")).isEqualTo("a");
    }

    @Test
    @DisplayName("increment 自增并刷新 TTL（权限版本号用法）")
    void increment() {
        assertThat(store.increment("ver", Duration.ofDays(7))).isEqualTo(1L);
        assertThat(store.increment("ver", Duration.ofDays(7))).isEqualTo(2L);
        assertThat(store.get("ver")).isEqualTo("2");
    }
}
