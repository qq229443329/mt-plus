package com.mt.framework.security;

import com.mt.framework.core.BizException;
import com.mt.framework.core.ErrorCode;
import com.mt.framework.tenant.TenantContext;
import com.mt.framework.tenant.TenantInfo;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * ：{@link OwnershipChecker} 四类判定顺序单测（P-22 回归）。
 * <p>
 * 顺序：范围内 → 跨租户 {@code A0302} → 本租户超范围 {@code A0304} → 不存在 {@code A0203}。
 *
 * @author shang
 */
class OwnershipCheckerTest {

    private OwnershipChecker checker;

    @BeforeEach
    void setUp() {
        checker = new OwnershipChecker();
        TenantContext.set(TenantInfo.builder().ownerTenantId(1L).currentTenantId(1L).userId(1L).build());
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    @Test
    @DisplayName("① 范围内：inScopeLoader 命中则直接返回")
    void inScopeReturnsRow() {
        String row = checker.assertOwned(
                "user",
                1L,
                id -> id == 1L ? "ok" : null,
                id -> true,
                id -> true);
        assertThat(row).isEqualTo("ok");
    }

    @Test
    @DisplayName("② 跨租户：范围外但 existsInOtherTenant → A0302（优先于 A0304）")
    void crossTenantBeforeOutOfScope() {
        assertThatThrownBy(() -> checker.assertOwned(
                "user",
                9L,
                id -> null,
                id -> true,
                id -> id == 9L))
                .isInstanceOf(BizException.class)
                .satisfies(ex -> assertThat(((BizException) ex).getErrorCode()).isEqualTo(ErrorCode.TENANT_MISMATCH));
    }

    @Test
    @DisplayName("③ 本租户超范围：existsInTenant 且无跨租户 → A0304")
    void outOfDataScope() {
        assertThatThrownBy(() -> checker.assertOwned(
                "user",
                2L,
                id -> null,
                id -> id == 2L,
                id -> false))
                .isInstanceOf(BizException.class)
                .satisfies(ex -> assertThat(((BizException) ex).getErrorCode()).isEqualTo(ErrorCode.OUT_OF_DATA_SCOPE));
    }

    @Test
    @DisplayName("④ 不存在：均未命中 → A0203")
    void notFound() {
        assertThatThrownBy(() -> checker.assertOwned(
                "user",
                404L,
                id -> null,
                id -> false,
                id -> false))
                .isInstanceOf(BizException.class)
                .satisfies(ex -> assertThat(((BizException) ex).getErrorCode()).isEqualTo(ErrorCode.NOT_FOUND));
    }
}