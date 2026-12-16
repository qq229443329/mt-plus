package com.mt.admin;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.mt.framework.cache.CacheStore;
import com.mt.framework.core.BizException;
import com.mt.framework.tenant.TenantContext;
import com.mt.system.entity.SysUser;
import com.mt.system.mapper.SysUserMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.charset.StandardCharsets;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 租户行级隔离：拦截器注入 {@code tenant_id}，跨租户数据不可见；缺失租户上下文时 SQL 被拒绝。
 *
 * @author shang
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("mysql")
class TenantIsolationIT {

    private static final String ADMIN_HASH =
            "$2a$10$7JB720yubVSZvUI0rEqK/.VqGOZTH.ulu33dHOiBE8ByOhJIrdAu2";

    private static final long TENANT_B = 2L;
    private static final long USER_B = 201L;

    @Autowired
    private SysUserMapper userMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private CacheStore cacheStore;

    @Autowired
    private com.mt.framework.security.SessionService sessionService;

    @BeforeEach
    void prepareTenantB() {
        jdbcTemplate.update("DELETE FROM sys_user WHERE tenant_id = ?", TENANT_B);
        jdbcTemplate.update("DELETE FROM sys_tenant WHERE tenant_id = ?", TENANT_B);
        jdbcTemplate.update("""
                INSERT INTO sys_tenant (tenant_id, tenant_code, tenant_name, status, create_by, create_time, del_flag)
                VALUES (?, 'tenantB', '租户B', '0', 0, CURRENT_TIMESTAMP, '0')
                """, TENANT_B);
        jdbcTemplate.update("""
                INSERT INTO sys_user (user_id, tenant_id, dept_id, username, nickname, password, gender, status,
                                      create_by, create_time, del_flag)
                VALUES (?, ?, NULL, 'b_admin', '租户B管理员', ?, '0', '0', 0, CURRENT_TIMESTAMP, '0')
                """, USER_B, TENANT_B, ADMIN_HASH);
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
        jdbcTemplate.update("DELETE FROM sys_user WHERE tenant_id = ?", TENANT_B);
        jdbcTemplate.update("DELETE FROM sys_tenant WHERE tenant_id = ?", TENANT_B);
    }

    @Test
    @DisplayName("租户拦截器注入 tenant_id：租户 1 上下文查不到租户 2 的用户")
    void tenantScopedQueryIsolated() {
        SysUser invisible = TenantContext.runAs(1L, 0L, () -> userMapper.selectByUsername("b_admin"));
        assertThat(invisible).as("租户 1 上下文中不应看到租户 2 的用户").isNull();

        SysUser visible = TenantContext.runAs(TENANT_B, 0L, () -> userMapper.selectByUsername("b_admin"));
        assertThat(visible).isNotNull();
        assertThat(visible.getUserId()).isEqualTo(USER_B);
        assertThat(visible.getTenantId()).isEqualTo(TENANT_B);
    }

    @Test
    @DisplayName("无租户上下文执行带隔离的 SQL → 直接抛异常，不得按 tenantId=0 兜底（F-49 规则 2）")
    void missingContextRejected() {
        // MyBatis 会把插件异常包装为 MyBatisSystemException，故断言根因
        assertThatThrownBy(() -> userMapper.selectByUsername("admin"))
                .hasRootCauseInstanceOf(BizException.class)
                .hasStackTraceContaining("租户上下文缺失");
    }

    @Test
    @DisplayName("sys_tenant 为恒忽略表：无需上下文也可查询（租户开通/登录前置）")
    void sysTenantIsIgnoredTable() {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM sys_tenant WHERE tenant_code = 'tenantB'", Integer.class);
        assertThat(count).isEqualTo(1);
    }

    @Test
    @DisplayName("租户 B 用户登录成功，但无任何授权菜单 → /auth/routers 返回空数组（AC-23-3）")
    void tenantBHasNoMenus() throws Exception {
        MvcResult captchaResult = mockMvc.perform(get("/api/auth/captcha")).andExpect(status().isOk()).andReturn();
        String key = objectMapper.readTree(captchaResult.getResponse().getContentAsString(StandardCharsets.UTF_8))
                .path("data").path("captchaKey").asText();
        String code = cacheStore.get("mt:captcha:" + key);

        String body = objectMapper.writeValueAsString(Map.of(
                "tenantCode", "tenantB", "username", "b_admin", "password", "admin123",
                "captchaKey", key, "captchaCode", code));
        MvcResult loginResult = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.tenantId").value(2))
                .andExpect(jsonPath("$.data.tenantCode").value("tenantB"))
                .andExpect(jsonPath("$.data.isPlatformAdmin").value(false))
                .andReturn();

        String sid = objectMapper.readTree(loginResult.getResponse().getContentAsString(StandardCharsets.UTF_8))
                .path("data").path("sessionId").asText();
        String auth = "Session " + sid;

        mockMvc.perform(get("/api/auth/routers").header("Authorization", auth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").isArray())
                .andExpect(jsonPath("$.data.length()").value(0));

        mockMvc.perform(get("/api/auth/perms").header("Authorization", auth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(0));

        // 会话中的 ownerTenantId 必须是 2，不是平台 0
        JsonNode me = objectMapper.readTree(mockMvc.perform(get("/api/auth/me").header("Authorization", auth))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
        assertThat(me.path("data").path("ownerTenantId").asLong()).isEqualTo(TENANT_B);
        assertThat(me.path("data").path("currentTenantId").asLong()).isEqualTo(TENANT_B);
    }

    @Test
    @DisplayName("租户停用后：已登录会话仍存在，但业务请求被拦截 403 A0303（AC-28-1/28-2）")
    void disabledTenantIsBlocked() throws Exception {
        MvcResult captchaResult = mockMvc.perform(get("/api/auth/captcha")).andExpect(status().isOk()).andReturn();
        String key = objectMapper.readTree(captchaResult.getResponse().getContentAsString(StandardCharsets.UTF_8))
                .path("data").path("captchaKey").asText();
        String code = cacheStore.get("mt:captcha:" + key);
        String body = objectMapper.writeValueAsString(Map.of(
                "tenantCode", "tenantB", "username", "b_admin", "password", "admin123",
                "captchaKey", key, "captchaCode", code));
        MvcResult loginResult = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk()).andReturn();
        String sid = objectMapper.readTree(loginResult.getResponse().getContentAsString(StandardCharsets.UTF_8))
                .path("data").path("sessionId").asText();
        String auth = "Session " + sid;

        // 停用租户（绕过业务层，直接改库）
        jdbcTemplate.update("UPDATE sys_tenant SET status = '1' WHERE tenant_id = ?", TENANT_B);
        // 清掉 60s 状态缓存，模拟"停用立即生效"
        cacheStore.delete("mt:tenant:status:" + TENANT_B);

        mockMvc.perform(get("/api/auth/me").header("Authorization", auth))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("A0303"))
                .andExpect(jsonPath("$.msg").value("所属租户已被停用，请联系平台管理员"));

        // 会话键未被删除（D-07：不主动删会话）
        assertThat(sessionServiceAlive(sid)).isTrue();
    }

    private boolean sessionServiceAlive(String sid) {
        // 会话存放在 SessionStore（生产为 Redis、测试为内存），不在 CacheStore 里
        return sessionService.find(sid) != null;
    }
}
