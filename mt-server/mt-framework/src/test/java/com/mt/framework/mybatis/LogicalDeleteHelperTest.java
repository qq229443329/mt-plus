package com.mt.framework.mybatis;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 逻辑删除唯一列改写。
 *
 * @author shang
 */
class LogicalDeleteHelperTest {

    @Test
    @DisplayName("后缀含主键，总长不超过列宽")
    void withinColumnWidth() {
        String v = LogicalDeleteHelper.deletedValue("admin", 12L, 30);
        assertThat(v).isEqualTo("admin_d0000012");
        assertThat(v.length()).isLessThanOrEqualTo(30);
    }

    @Test
    @DisplayName("原值超长时按列宽截断后再加后缀")
    void truncatesLongValue() {
        String original = "a".repeat(40);
        String v = LogicalDeleteHelper.deletedValue(original, 5L, 30);
        assertThat(v.length()).isEqualTo(30);
        assertThat(v).endsWith("_d0000005");
    }

    @Test
    @DisplayName("不同主键产生不同后缀 → 同名多次删除永不冲突")
    void differentPkDifferentValue() {
        String first = LogicalDeleteHelper.deletedValue("user01", 11L, 30);
        String second = LogicalDeleteHelper.deletedValue("user01", 12L, 30);
        assertThat(first).isNotEqualTo(second);
    }

    @Test
    @DisplayName("窄列（tenant_code 20）仍安全")
    void narrowColumn() {
        String v = LogicalDeleteHelper.deletedValue("platform", 3L, LogicalDeleteHelper.MaxLen.TENANT_CODE);
        assertThat(v.length()).isLessThanOrEqualTo(20);
        assertThat(v).endsWith("_d0000003");
    }

    @Test
    @DisplayName("null 原值不抛异常")
    void nullOriginal() {
        assertThat(LogicalDeleteHelper.deletedValue(null, 1L, 30)).isEqualTo("_d0000001");
    }
}
