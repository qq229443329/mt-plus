package com.mt.admin;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.mt.framework.cache.CacheStore;
import com.mt.framework.security.SessionInfo;
import com.mt.framework.security.SessionService;
import com.mt.system.support.TenantProvisioner;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.charset.StandardCharsets;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 会话 Cookie 下发：登录成功后响应头须包含 {@code Set-Cookie}（{@code MT_SID}）及预期属性，保证刷新或新标签仍可维持登录态。
 *
 * @author shang
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("mysql")
class SessionCookieIT {

    private static final long TENANT = 1L;
    private static final long U_ADMIN = 1201L;
    private static final String PWD_HASH =
            "$2a$10$7JB720yubVSZvUI0rEqK/.VqGOZTH.ulu33dHOiBE8ByOhJIrdAu2";
    private static final String PLAIN_PASSWORD = "admin123";

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private SessionService sessionService;
    @Autowired
    private TenantProvisioner tenantProvisioner;
    @Autowired
    private CacheStore cacheStore;

    @BeforeEach
    void prepare() {
        clean();
        jdbcTemplate.update("""
                INSERT INTO sys_tenant (tenant_id, tenant_code, tenant_name, status, create_by, create_time, del_flag)
                VALUES (?, 'tenantA', '租户A', '0', 0, CURRENT_TIMESTAMP, '0')
                """, TENANT);
        tenantProvisioner.provision(TENANT, 1L);
        long roleId = jdbcTemplate.queryForObject(
                "SELECT role_id FROM sys_role WHERE tenant_id=? AND role_key='tenant_admin' AND del_flag='0'",
                Long.class, TENANT);
        jdbcTemplate.update("""
                INSERT INTO sys_user (user_id, tenant_id, dept_id, username, nickname, password, gender, status,
                                      create_by, create_time, del_flag)
                VALUES (?, ?, NULL, 'a_admin', '租户A管理员', ?, '0', '0', 0, CURRENT_TIMESTAMP, '0')
                """, U_ADMIN, TENANT, PWD_HASH);
        jdbcTemplate.update("""
                INSERT INTO sys_user_role (tenant_id, user_id, role_id, create_by, create_time, del_flag)
                VALUES (?, ?, ?, 0, CURRENT_TIMESTAMP, '0')
                """, TENANT, U_ADMIN, roleId);
    }

    @AfterEach
    void tearDown() {
        clean();
    }

    // ==================== 1. 登录下发 Cookie（属性正确）====================

    @Test
    @DisplayName("登录响应含 Set-Cookie：MT_SID / HttpOnly / Path=/ / SameSite=Lax")
    void loginSetsCookie() throws Exception {
        MockHttpServletResponse response = doLogin();
        String setCookie = response.getHeader("Set-Cookie");
        assertThat(setCookie).as("登录必须下发 Set-Cookie（BUG-BE-01 的现场是完全没有）").isNotNull();
        assertThat(setCookie)
                .contains("MT_SID=")
                .containsIgnoringCase("HttpOnly")
                .contains("Path=/")
                .containsIgnoringCase("SameSite=Lax");
        // 默认（http 环境）不应带 Secure，否则浏览器不会回传
        assertThat(setCookie).doesNotContainIgnoringCase("Secure");
        // 会话 id 与响应头 X-Session-Id 一致
        String sid = response.getHeader("X-Session-Id");
        assertThat(setCookie).contains(sid);
    }

    // ==================== 2. 仅 Cookie 兜底可访问 ====================

    @Test
    @DisplayName("只带 Cookie、不带 Authorization 头访问 /api/auth/me → 200（Cookie 兜底生效）")
    void cookieAloneAuthenticates() throws Exception {
        MockHttpServletResponse login = doLogin();
        String sid = login.getHeader("X-Session-Id");

        mockMvc.perform(get("/api/auth/me").cookie(new Cookie("MT_SID", sid)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("00000"))
                .andExpect(jsonPath("$.data.username").value("a_admin"));
    }

    // ==================== 3. 登出清 Cookie ====================

    @Test
    @DisplayName("登出响应 Set-Cookie 含 Max-Age=0（清 Cookie）")
    void logoutClearsCookie() throws Exception {
        MockHttpServletResponse login = doLogin();
        String sid = login.getHeader("X-Session-Id");

        MvcResult result = mockMvc.perform(post("/api/auth/logout")
                        .header("Authorization", "Session " + sid))
                .andExpect(status().isOk())
                .andReturn();
        String setCookie = result.getResponse().getHeader("Set-Cookie");
        assertThat(setCookie).isNotNull();
        assertThat(setCookie)
                .contains("MT_SID=")
                .containsIgnoringCase("Max-Age=0")
                .contains("Path=/");
    }

    // ==================== 4. Header 优先于 Cookie ====================

    @Test
    @DisplayName("Cookie 与 Header 不一致时以 Header 为准")
    void headerTakesPrecedence() throws Exception {
        // 用户 A 的两个会话：sidHeader 走 Header，sidCookie 走 Cookie
        String sidHeader = doLogin().getHeader("X-Session-Id");
        String sidCookie = doLogin().getHeader("X-Session-Id");
        assertThat(sidHeader).isNotEqualTo(sidCookie);

        // 先让 cookie 那个会话失效，Header 那个仍有效
        sessionService.logout(sidCookie);

        // Header 有效 + Cookie 失效 → 仍应 200（证明以 Header 为准）
        mockMvc.perform(get("/api/auth/me")
                        .header("Authorization", "Session " + sidHeader)
                        .cookie(new Cookie("MT_SID", sidCookie)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.username").value("a_admin"));

        // 反向：Header 失效 + Cookie 有效 → 401（不会回退到 Cookie）
        sessionService.logout(sidHeader);
        mockMvc.perform(get("/api/auth/me")
                        .header("Authorization", "Session " + sidHeader)
                        .cookie(new Cookie("MT_SID", sidCookie)))
                .andExpect(status().isUnauthorized());
    }

    // ==================== 5. Secure 开关 ====================

    @Test
    @DisplayName("cookie-secure 默认 false → 不含 Secure；配置语义由 buildSessionCookie 决定")
    void secureFlagFollowsConfig() throws Exception {
        // 默认 profile 下 cookie-secure=false：不应出现 Secure
        assertThat(doLogin().getHeader("Set-Cookie")).doesNotContainIgnoringCase("Secure");
        // Secure=true 的行为由 SessionCookieSecureIT（独立上下文）验证
    }

    // ==================== 工具 ====================

    private MockHttpServletResponse doLogin() throws Exception {
        MvcResult captcha = mockMvc.perform(get("/api/auth/captcha")).andExpect(status().isOk()).andReturn();
        String key = objectMapper.readTree(captcha.getResponse().getContentAsString(StandardCharsets.UTF_8))
                .path("data").path("captchaKey").asText();
        String code = cacheStore.get("mt:captcha:" + key);
        MvcResult login = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "tenantCode", "tenantA", "username", "a_admin",
                                "password", PLAIN_PASSWORD,
                                "captchaKey", key, "captchaCode", code))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("00000"))
                .andReturn();
        return login.getResponse();
    }

    private void clean() {
        jdbcTemplate.update("DELETE FROM sys_user_role WHERE tenant_id = ?", TENANT);
        jdbcTemplate.update("DELETE FROM sys_role_menu WHERE tenant_id = ?", TENANT);
        jdbcTemplate.update("DELETE FROM sys_role WHERE tenant_id = ?", TENANT);
        jdbcTemplate.update("DELETE FROM sys_user WHERE tenant_id = ?", TENANT);
        jdbcTemplate.update("DELETE FROM sys_menu WHERE tenant_id = ?", TENANT);
        jdbcTemplate.update("DELETE FROM sys_dept WHERE tenant_id = ?", TENANT);
        jdbcTemplate.update("DELETE FROM sys_tenant WHERE tenant_id = ?", TENANT);
    }
}
