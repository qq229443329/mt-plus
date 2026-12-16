package com.mt.framework.log;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 审计入参脱敏与 2000 字符截断。
 *
 * @author shang
 */
class SensitiveMaskerTest {

    @Test
    @DisplayName("password 等敏感字段替换为 ***")
    void masksSensitiveFields() {
        String json = SensitiveMasker.toMaskedJson(Map.of(
                "username", "admin",
                "password", "PlainSecret1"));
        assertThat(json).contains("\"username\":\"admin\"");
        assertThat(json).contains("\"password\":\"***\"");
        assertThat(json).doesNotContain("PlainSecret1");
    }

    @Test
    @DisplayName("嵌套对象递归脱敏")
    void masksNested() {
        String json = SensitiveMasker.toMaskedJson(Map.of(
                "user", Map.of("newPassword", "x", "nick", "n1")));
        assertThat(json).contains("***");
        assertThat(json).doesNotContain("\"x\"");
        assertThat(json).contains("n1");
    }

    @Test
    @DisplayName("truncate 截断到 MAX_LENGTH=2000")
    void truncatesToMaxLength() {
        String longText = "x".repeat(2500);
        String cut = SensitiveMasker.truncate(longText);
        assertThat(cut).hasSize(SensitiveMasker.MAX_LENGTH);
    }

    @Test
    @DisplayName("isSensitive 字段名包含即命中（忽略大小写）")
    void sensitiveFieldNames() {
        assertThat(SensitiveMasker.isSensitive("oldPassword")).isTrue();
        assertThat(SensitiveMasker.isSensitive("userPhone")).isTrue();
        assertThat(SensitiveMasker.isSensitive("displayName")).isFalse();
    }
}