package com.mt.framework.tenant;

import com.mt.framework.core.BizException;
import com.mt.framework.core.ErrorCode;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 请求体租户标识防篡改。
 * <p>
 * 校验点已前移到 {@code beforeBodyRead} 的<b>原始 JSON 扫描</b>：
 * 因为请求 DTO 多为 record，没有 {@code tenantId} 组件时 Jackson 会静默丢弃该字段。
 *
 * @author shang
 */
class TenantIdGuardAdviceTest {

    private final TenantIdGuardAdvice advice = new TenantIdGuardAdvice();

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    private void loginAs(long tenantId) {
        TenantContext.set(TenantInfo.builder()
                .ownerTenantId(tenantId).currentTenantId(tenantId).userId(10L).username("a_admin").build());
    }

    private void read(String json) {
        try {
            advice.beforeBodyRead(TenantIdGuardAdvice.jsonMessage(json), null, null, null);
        } catch (java.io.IOException e) {
            throw new IllegalStateException(e);
        }
    }

    @Test
    @DisplayName("请求体无 tenantId → 放行")
    void noTenantIdPasses() {
        loginAs(1L);
        read("{\"username\":\"a_dev\",\"nickname\":\"张三\"}");
    }

    @Test
    @DisplayName("tenantId 与会话一致 → 放行（实体填充时仍会强制覆盖）")
    void sameTenantIdPasses() {
        loginAs(1L);
        read("{\"username\":\"a_dev\",\"tenantId\":1}");
    }

    @Test
    @DisplayName("tenantId 与会话不一致 → A0220（AC-27-3）")
    void differentTenantIdRejected() {
        loginAs(1L);
        assertThatThrownBy(() -> read("{\"username\":\"a_dev\",\"tenantId\":2}"))
                .isInstanceOf(BizException.class)
                .extracting(e -> ((BizException) e).getErrorCode())
                .isEqualTo(ErrorCode.ILLEGAL_TENANT_ID);
    }

    @Test
    @DisplayName("字符串形式的 tenantId 不一致同样拦截")
    void stringTenantIdRejected() {
        loginAs(1L);
        assertThatThrownBy(() -> read("{\"username\":\"a_dev\",\"tenantId\":\"2\"}"))
                .isInstanceOf(BizException.class);
    }

    @Test
    @DisplayName("无会话上下文时携带 tenantId → A0220（登录接口不接收 tenantId）")
    void noContextRejected() {
        assertThatThrownBy(() -> read("{\"username\":\"admin\",\"tenantId\":1}"))
                .isInstanceOf(BizException.class)
                .extracting(e -> ((BizException) e).getErrorCode())
                .isEqualTo(ErrorCode.ILLEGAL_TENANT_ID);
    }

    @Test
    @DisplayName("tenantId 为 null → 放行")
    void nullTenantIdPasses() {
        loginAs(1L);
        read("{\"username\":\"a_dev\",\"tenantId\":null}");
    }

    @Test
    @DisplayName("非 JSON 请求体不在此处拦截（交给后续校验）")
    void nonJsonPasses() {
        loginAs(1L);
        read("username=a_dev&tenantId=2");
    }

    @Test
    @DisplayName("空请求体放行")
    void emptyBodyPasses() {
        loginAs(1L);
        read("");
    }

    @Test
    @DisplayName("Map 入参兜底校验同样拦截（双保险）")
    void mapBodyRejected() {
        loginAs(1L);
        assertThatThrownBy(() -> advice.checkMapBody(java.util.Map.of("tenantId", 2L)))
                .isInstanceOf(BizException.class);
        assertThat(advice.checkMapBody(java.util.Map.of("tenantId", 1L))).isNotNull();
    }
}
