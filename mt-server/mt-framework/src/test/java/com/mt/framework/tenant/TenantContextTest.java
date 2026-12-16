package com.mt.framework.tenant;

import com.mt.framework.core.BizException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 租户上下文单测。
 *
 * @author shang
 */
class TenantContextTest {

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    private static TenantInfo info(long tenantId, long userId) {
        return TenantInfo.builder()
                .ownerTenantId(tenantId)
                .currentTenantId(tenantId)
                .userId(userId)
                .username("u" + userId)
                .build();
    }

    @Test
    @DisplayName("set/get/clear 基本语义")
    void setGetClear() {
        assertThat(TenantContext.isPresent()).isFalse();
        TenantContext.set(info(1L, 10L));
        assertThat(TenantContext.isPresent()).isTrue();
        assertThat(TenantContext.requireTenantId()).isEqualTo(1L);
        assertThat(TenantContext.requireUserId()).isEqualTo(10L);
        TenantContext.clear();
        assertThat(TenantContext.isPresent()).isFalse();
    }

    @Test
    @DisplayName("上下文缺失时 requireTenantId 必须抛异常（禁止 tenantId=0 兜底）")
    void missingContextThrows() {
        assertThatThrownBy(TenantContext::requireTenantId)
                .isInstanceOf(BizException.class)
                .hasMessageContaining("租户上下文缺失");
        assertThatThrownBy(TenantContext::requireUserId)
                .isInstanceOf(BizException.class);
    }

    @Test
    @DisplayName("runAs 嵌套后恢复原上下文")
    void runAsRestoresPrevious() {
        TenantContext.set(info(1L, 10L));
        String inner = TenantContext.runAs(info(2L, 20L), () -> TenantContext.requireTenantId() + ":" + TenantContext.requireUserId());
        assertThat(inner).isEqualTo("2:20");
        assertThat(TenantContext.requireTenantId()).isEqualTo(1L);
        assertThat(TenantContext.requireUserId()).isEqualTo(10L);
    }

    @Test
    @DisplayName("runAs 抛异常时也必须恢复原上下文")
    void runAsRestoresOnException() {
        TenantContext.set(info(1L, 10L));
        assertThatThrownBy(() -> TenantContext.runAs(info(2L, 20L), () -> {
            throw new IllegalStateException("boom");
        })).isInstanceOf(IllegalStateException.class);
        assertThat(TenantContext.requireTenantId()).isEqualTo(1L);
    }

    @Test
    @DisplayName("ownerTenantId 与 currentTenantId 必须分别可读（平台管理员切换租户场景）")
    void ownerAndCurrentAreDistinct() {
        TenantContext.set(TenantInfo.builder()
                .ownerTenantId(0L).currentTenantId(1L).userId(1L).username("admin").platformAdmin(true).build());
        assertThat(TenantContext.requireOwnerTenantId()).isEqualTo(0L);
        assertThat(TenantContext.requireTenantId()).isEqualTo(1L);
        assertThat(TenantContext.isPlatformAdmin()).isTrue();
    }

    @Test
    @DisplayName("ignoreTenant 默认为 false，可显式切换")
    void ignoreTenantToggle() {
        TenantContext.set(info(1L, 10L));
        assertThat(TenantContext.isIgnoreTenant()).isFalse();
        TenantContext.setIgnoreTenant(true);
        assertThat(TenantContext.isIgnoreTenant()).isTrue();
        TenantContext.setIgnoreTenant(false);
        assertThat(TenantContext.isIgnoreTenant()).isFalse();
    }
}
