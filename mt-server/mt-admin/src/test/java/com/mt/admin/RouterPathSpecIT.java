package com.mt.admin;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.mt.framework.security.PermissionService;
import com.mt.framework.security.SessionInfo;
import com.mt.framework.security.SessionService;
import com.mt.system.support.TenantProvisioner;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 契约 路由 path 规范：
 * <p>
 * <b>父级 M 未授权、子级 C 授权时，子节点作为孤儿根节点下发，`path` 必须是绝对路径</b>
 * （拼上未授权祖先的 path）。否则前端把相对段当根路径解析成 `/user` 而不是 `/system/user`
 * 直接 404/403。
 *
 * @author shang
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("mysql")
class RouterPathSpecIT {

    private static final long TENANT = 1L;
    private static final long U_LIMITED = 1401L;
    private static final String PWD_HASH =
            "$2a$10$7JB720yubVSZvUI0rEqK/.VqGOZTH.ulu33dHOiBE8ByOhJIrdAu2";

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
    private PermissionService permissionService;

    private String sid;

    @BeforeEach
    void prepare() {
        clean();
        jdbcTemplate.update("""
                INSERT INTO sys_tenant (tenant_id, tenant_code, tenant_name, status, create_by, create_time, del_flag)
                VALUES (?, 'tenantA', '租户A', '0', 0, CURRENT_TIMESTAMP, '0')
                """, TENANT);
        tenantProvisioner.provision(TENANT, 1L);

        // 只授权子节点"用户管理"(C)，不授权父节点"系统管理"(M)
        long roleId = insertRole("only_user_page");
        grant(roleId, "system:user:list");
        jdbcTemplate.update("""
                INSERT INTO sys_user (user_id, tenant_id, dept_id, username, nickname, password, gender, status,
                                      create_by, create_time, del_flag)
                VALUES (?, ?, NULL, 'a_limited', '受限用户', ?, '0', '0', 0, CURRENT_TIMESTAMP, '0')
                """, U_LIMITED, TENANT, PWD_HASH);
        jdbcTemplate.update("""
                INSERT INTO sys_user_role (tenant_id, user_id, role_id, create_by, create_time, del_flag)
                VALUES (?, ?, ?, 0, CURRENT_TIMESTAMP, '0')
                """, TENANT, U_LIMITED, roleId);

        SessionInfo session = SessionInfo.builder()
                .ownerTenantId(TENANT).currentTenantId(TENANT).userId(U_LIMITED)
                .username("a_limited").nickname("受限用户").tenantCode("tenantA").tenantName("租户A")
                .loginIp("127.0.0.1").platformAdmin(false).build();
        sessionService.create(session, 1800, 20);
        sid = session.getSessionId();
        permissionService.invalidate(TENANT, List.of(U_LIMITED));
    }

    @AfterEach
    void tearDown() {
        clean();
    }

    @Test
    @DisplayName("父级 M 未授权 + 子级 C 授权 → 孤儿根节点 path 为绝对路径 /system/user")
    void orphanChildGetsAbsolutePath() throws Exception {
        MvcResult result = mockMvc.perform(get("/api/auth/routers")
                        .header("Authorization", "Session " + sid))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode data = objectMapper.readTree(result.getResponse()
                .getContentAsString(StandardCharsets.UTF_8)).path("data");

        assertThat(data.isArray()).isTrue();
        assertThat(data.size()).as("只授权了 1 个 C 节点").isEqualTo(1);
        JsonNode node = data.get(0);
        assertThat(node.path("path").asText())
                .as("孤儿节点必须下发绝对路径（含未授权祖先的 path 前缀）")
                .isEqualTo("/system/user");
        assertThat(node.path("children").size()).isZero();
    }

    private long insertRole(String roleKey) {
        jdbcTemplate.update("""
                INSERT INTO sys_role (tenant_id, role_name, role_key, role_sort, data_scope, status,
                                      create_by, create_time, del_flag)
                VALUES (?, ?, ?, 9, '1', '0', 0, CURRENT_TIMESTAMP, '0')
                """, TENANT, roleKey, roleKey);
        return jdbcTemplate.queryForObject(
                "SELECT role_id FROM sys_role WHERE tenant_id=? AND role_key=? AND del_flag='0'",
                Long.class, TENANT, roleKey);
    }

    private void grant(long roleId, String perms) {
        Long menuId = jdbcTemplate.queryForObject(
                "SELECT menu_id FROM sys_menu WHERE tenant_id=? AND perms=? AND del_flag='0'",
                Long.class, TENANT, perms);
        jdbcTemplate.update("""
                INSERT INTO sys_role_menu (tenant_id, role_id, menu_id, create_by, create_time, del_flag)
                VALUES (?, ?, ?, 0, CURRENT_TIMESTAMP, '0')
                """, TENANT, roleId, menuId);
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
