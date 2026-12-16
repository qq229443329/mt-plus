package com.mt.framework.security;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 在线会话 sessionId 脱敏规则。
 *
 * @author shang
 */
class SessionServiceMaskTest {

    @Test
    @DisplayName("maskSessionId：保留前 8 位 + **** 结尾")
    void maskFormat() {
        String raw = "abcdef1234567890abcdef";
        String masked = SessionService.maskSessionId(raw);
        assertThat(masked).hasSize(12);
        assertThat(masked).endsWith("****");
        assertThat(masked).startsWith("abcdef12");
    }

    @Test
    @DisplayName("null 或过短 sessionId → ****")
    void shortOrNullMasked() {
        assertThat(SessionService.maskSessionId(null)).isEqualTo("****");
        assertThat(SessionService.maskSessionId("")).isEqualTo("****");
        assertThat(SessionService.maskSessionId("abc")).isEqualTo("****");
    }
}