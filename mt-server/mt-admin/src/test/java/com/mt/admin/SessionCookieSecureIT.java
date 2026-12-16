package com.mt.admin;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.mt.framework.cache.CacheStore;
import com.mt.system.support.TenantProvisioner;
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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 安全 Cookie：{@code mt.auth.cookie-secure=true} 时，登录下发的 Cookie 须包含 {@code Secure} 属性（独立测试上下文）。
 *
 * @author shang
 */
@SpringBootTest(properties = {"mt.auth.cookie-secure=true"})
@AutoConfigureMockMvc
@ActiveProfiles("mysql")
class SessionCookieSecureIT {

    private static final long TENANT = 1L;
    private static final long U_ADMIN = 1301L;
    private static final String PWD_HASH =
            "$2a$10$7JB720yubVSZvUI0rEqK/.VqGOZTH.ulu33dHOiBE8ByOhJIrdAu2";

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private JdbcTemplate jdbcTemplate;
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

    @Test
    @DisplayName("cookie-secure=true → Set-Cookie 含 Secure（HTTPS 部署要求）")
    void secureFlagPresent() throws Exception {
        MvcResult captcha = mockMvc.perform(get("/api/auth/captcha")).andExpect(status().isOk()).andReturn();
        String key = objectMapper.readTree(captcha.getResponse().getContentAsString(StandardCharsets.UTF_8))
                .path("data").path("captchaKey").asText();
        String code = cacheStore.get("mt:captcha:" + key);

        MvcResult login = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "tenantCode", "tenantA", "username", "a_admin", "password", "admin123",
                                "captchaKey", key, "captchaCode", code))))
                .andExpect(status().isOk())
                .andReturn();

        String setCookie = login.getResponse().getHeader("Set-Cookie");
        assertThat(setCookie).isNotNull();
        assertThat(setCookie)
                .containsIgnoringCase("Secure")
                .containsIgnoringCase("HttpOnly")
                .contains("Path=/")
                .containsIgnoringCase("SameSite=Lax");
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
