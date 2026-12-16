package com.mt.framework.security;

import com.mt.framework.cache.InMemoryCacheStore;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 登录失败锁定计数与阈值行为单测。
 *
 * @author shang
 */
class LoginFailGuardTest {

    private LoginFailGuard guard;

    @BeforeEach
    void setUp() {
        guard = new LoginFailGuard(new InMemoryCacheStore());
    }

    @Test
    @DisplayName("连续失败未达阈值：不锁定")
    void belowThresholdNotLocked() {
        guard.onFailure(1L, "u1", 5, 10);
        guard.onFailure(1L, "u1", 5, 10);
        guard.onFailure(1L, "u1", 5, 10);
        guard.onFailure(1L, "u1", 5, 10);
        assertThat(guard.isLocked(1L, "u1")).isFalse();
    }

    @Test
    @DisplayName("第 max 次失败即锁定")
    void fifthFailureLocksImmediately() {
        for (int i = 0; i < 4; i++) {
            guard.onFailure(1L, "u1", 5, 10);
        }
        guard.onFailure(1L, "u1", 5, 10);
        assertThat(guard.isLocked(1L, "u1")).isTrue();
        assertThat(guard.lockedRemainMinutes(1L, "u1")).isGreaterThanOrEqualTo(1L);
    }

    @Test
    @DisplayName("登录成功清零失败计数与锁定")
    void successClearsState() {
        guard.onFailure(1L, "u1", 2, 10);
        guard.onFailure(1L, "u1", 2, 10);
        assertThat(guard.isLocked(1L, "u1")).isTrue();
        guard.onSuccess(1L, "u1");
        assertThat(guard.isLocked(1L, "u1")).isFalse();
    }

    @Test
    @DisplayName("GAP-03：前 max-1 次失败未锁定（第 5 次正确密码场景：仍可登录）")
    void underMaxFailuresNotLocked() {
        for (int i = 0; i < 4; i++) {
            guard.onFailure(1L, "u1", 5, 10);
        }
        assertThat(guard.isLocked(1L, "u1")).isFalse();
        guard.onSuccess(1L, "u1");
        assertThat(guard.isLocked(1L, "u1")).isFalse();
    }

    @Test
    @DisplayName("GAP-03：第 max 次失败立即锁定（第 6 次请求在业务层返回 423）")
    void maxFailureLocksForNextAttempt() {
        for (int i = 0; i < 5; i++) {
            guard.onFailure(1L, "u1", 5, 10);
        }
        assertThat(guard.isLocked(1L, "u1")).isTrue();
        assertThat(guard.lockedRemainMinutes(1L, "u1")).isGreaterThanOrEqualTo(1L);
    }
}
