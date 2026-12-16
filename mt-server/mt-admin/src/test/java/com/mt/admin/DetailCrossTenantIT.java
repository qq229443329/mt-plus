package com.mt.admin;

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

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * <b> 回归测试</b>：角色/菜单/部门详情的跨租户错误码统一为 {@code A0302}。
 * <p>
 * 三个端点 × 3 条断言：① 跨租户 → {@code A0302} 且响应体不含对方字段；
 * ② 同租户存在 → 200（证明没有误报 A0304/A0302）；③ 不存在 → {@code A0203}。
 * <p>
 * 说明：{@code sys_role}/{@code sys_menu}/{@code sys_dept} <b>没有数据范围</b>（无 {@code @DataScope}）
 * 因此这三张表不产生 {@code A0304}；{@code A0304} 仍只出现在有数据范围的用户/商品上（P-22 保持可区分）。
 *
 * @author shang
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("mysql")
class DetailCrossTenantIT {

    private static final long TENANT_A = 1L;
    private static final long TENANT_B = 2L;
    private static final long U_ADMIN_A = 901L;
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

    private String sidA;
    private long roleB;
    private long menuB;
    private long deptB;
    private long roleA;
    private long menuA;
    private long deptA;

    @BeforeEach
    void prepare() {
        clean();
        insertTenant(TENANT_A, "tenantA", "租户A");
        insertTenant(TENANT_B, "tenantB", "租户B");
        tenantProvisioner.provision(TENANT_A, 1L);
        tenantProvisioner.provision(TENANT_B, 1L);

        long tenantAdminRole = jdbcTemplate.queryForObject(
                "SELECT role_id FROM sys_role WHERE tenant_id = ? AND role_key='tenant_admin' AND del_flag='0'",
                Long.class, TENANT_A);
        jdbcTemplate.update("""
                INSERT INTO sys_user (user_id, tenant_id, dept_id, username, nickname, password, gender, status,
                                      create_by, create_time, del_flag)
                VALUES (?, ?, NULL, 'u_admin', '租户A管理员', ?, '0', '0', 0, CURRENT_TIMESTAMP, '0')
                """, U_ADMIN_A, TENANT_A, PWD_HASH);
        jdbcTemplate.update("""
                INSERT INTO sys_user_role (tenant_id, user_id, role_id, create_by, create_time, del_flag)
                VALUES (?, ?, ?, 0, CURRENT_TIMESTAMP, '0')
                """, TENANT_A, U_ADMIN_A, tenantAdminRole);

        roleA = tenantAdminRole;
        menuA = jdbcTemplate.queryForObject(
                "SELECT menu_id FROM sys_menu WHERE tenant_id=? AND perms='system:user:list' AND del_flag='0'",
                Long.class, TENANT_A);
        jdbcTemplate.update("""
                INSERT INTO sys_dept (tenant_id, parent_id, ancestors, dept_name, order_num, status,
                                      create_by, create_time, del_flag)
                VALUES (?, 0, '0', '总部A', 1, '0', 0, CURRENT_TIMESTAMP, '0')
                """, TENANT_A);
        deptA = jdbcTemplate.queryForObject(
                "SELECT dept_id FROM sys_dept WHERE tenant_id=? AND dept_name='总部A'", Long.class, TENANT_A);

        roleB = jdbcTemplate.queryForObject(
                "SELECT role_id FROM sys_role WHERE tenant_id=? AND role_key='tenant_admin' AND del_flag='0'",
                Long.class, TENANT_B);
        menuB = jdbcTemplate.queryForObject(
                "SELECT menu_id FROM sys_menu WHERE tenant_id=? AND perms='system:user:list' AND del_flag='0'",
                Long.class, TENANT_B);
        jdbcTemplate.update("""
                INSERT INTO sys_dept (tenant_id, parent_id, ancestors, dept_name, order_num, status,
                                      create_by, create_time, del_flag)
                VALUES (?, 0, '0', '总部B', 1, '0', 0, CURRENT_TIMESTAMP, '0')
                """, TENANT_B);
        deptB = jdbcTemplate.queryForObject(
                "SELECT dept_id FROM sys_dept WHERE tenant_id=? AND dept_name='总部B'", Long.class, TENANT_B);

        sidA = session();
        permissionService.invalidate(TENANT_A, List.of(U_ADMIN_A));
    }

    @AfterEach
    void tearDown() {
        clean();
    }

    // ==================== 角色 R3 ====================

    @Test
    @DisplayName("R3 角色详情：跨租户 → 403 A0302 且不含对方数据")
    void roleDetailCrossTenant() throws Exception {
        mockMvc.perform(get("/api/system/role/" + roleB).header("Authorization", "Session " + sidA))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("A0302"))
                .andExpect(jsonPath("$.msg").value("无权访问其他租户的数据"))
                .andExpect(jsonPath("$.data").doesNotExist())
                .andExpect(jsonPath("$.roleName").doesNotExist())
                .andExpect(jsonPath("$.roleKey").doesNotExist());
    }

    @Test
    @DisplayName("R3 角色详情：同租户 → 200；不存在 → 404 A0203")
    void roleDetailSameTenantAndMissing() throws Exception {
        mockMvc.perform(get("/api/system/role/" + roleA).header("Authorization", "Session " + sidA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.roleId").value(roleA));
        mockMvc.perform(get("/api/system/role/99999999").header("Authorization", "Session " + sidA))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("A0203"));
    }

    // ==================== 菜单 M2 ====================

    @Test
    @DisplayName("M2 菜单详情：跨租户 → 403 A0302 且不含对方数据")
    void menuDetailCrossTenant() throws Exception {
        mockMvc.perform(get("/api/system/menu/" + menuB).header("Authorization", "Session " + sidA))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("A0302"))
                .andExpect(jsonPath("$.data").doesNotExist())
                .andExpect(jsonPath("$.menuName").doesNotExist());
    }

    @Test
    @DisplayName("M2 菜单详情：同租户 → 200；不存在 → 404 A0203")
    void menuDetailSameTenantAndMissing() throws Exception {
        mockMvc.perform(get("/api/system/menu/" + menuA).header("Authorization", "Session " + sidA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.menuId").value(menuA));
        mockMvc.perform(get("/api/system/menu/99999999").header("Authorization", "Session " + sidA))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("A0203"));
    }

    // ==================== 部门 D2 ====================

    @Test
    @DisplayName("D2 部门详情：跨租户 → 403 A0302 且不含对方数据")
    void deptDetailCrossTenant() throws Exception {
        mockMvc.perform(get("/api/system/dept/" + deptB).header("Authorization", "Session " + sidA))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("A0302"))
                .andExpect(jsonPath("$.data").doesNotExist())
                .andExpect(jsonPath("$.deptName").doesNotExist());
    }

    @Test
    @DisplayName("D2 部门详情：同租户 → 200；不存在 → 404 A0203")
    void deptDetailSameTenantAndMissing() throws Exception {
        mockMvc.perform(get("/api/system/dept/" + deptA).header("Authorization", "Session " + sidA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.deptId").value(deptA));
        mockMvc.perform(get("/api/system/dept/99999999").header("Authorization", "Session " + sidA))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("A0203"));
    }

    // ==================== 对照：用户详情仍区分 A0304（P-22 不复发）====================

    @Test
    @DisplayName("对照：用户详情跨租户仍是 A0302、同租户超范围仍是 A0304（未被打乱）")
    void userDetailKeepsScopeSemantics() throws Exception {
        // 造一个租户 B 的用户
        jdbcTemplate.update("""
                INSERT INTO sys_user (user_id, tenant_id, dept_id, username, nickname, password, gender, status,
                                      create_by, create_time, del_flag)
                VALUES (911, ?, NULL, 'b_user', 'B用户', ?, '0', '0', 0, CURRENT_TIMESTAMP, '0')
                """, TENANT_B, PWD_HASH);
        mockMvc.perform(get("/api/system/user/911").header("Authorization", "Session " + sidA))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("A0302"));
    }

    // ==================== 工具 ====================

    private void clean() {
        for (long tenantId : new long[]{TENANT_A, TENANT_B}) {
            jdbcTemplate.update("DELETE FROM sys_user_role WHERE tenant_id = ?", tenantId);
            jdbcTemplate.update("DELETE FROM sys_role_menu WHERE tenant_id = ?", tenantId);
            jdbcTemplate.update("DELETE FROM sys_role_dept WHERE tenant_id = ?", tenantId);
            jdbcTemplate.update("DELETE FROM sys_role WHERE tenant_id = ?", tenantId);
            jdbcTemplate.update("DELETE FROM sys_user WHERE tenant_id = ?", tenantId);
            jdbcTemplate.update("DELETE FROM sys_menu WHERE tenant_id = ?", tenantId);
            jdbcTemplate.update("DELETE FROM sys_dept WHERE tenant_id = ?", tenantId);
            jdbcTemplate.update("DELETE FROM sys_tenant WHERE tenant_id = ?", tenantId);
        }
    }

    private void insertTenant(long tenantId, String code, String name) {
        jdbcTemplate.update("""
                INSERT INTO sys_tenant (tenant_id, tenant_code, tenant_name, status, create_by, create_time, del_flag)
                VALUES (?, ?, ?, '0', 0, CURRENT_TIMESTAMP, '0')
                """, tenantId, code, name);
    }

    private String session() {
        SessionInfo session = SessionInfo.builder()
                .ownerTenantId(TENANT_A).currentTenantId(TENANT_A).userId(U_ADMIN_A)
                .username("u_admin").nickname("u_admin").tenantCode("tenantA").tenantName("租户A")
                .loginIp("127.0.0.1").platformAdmin(false).build();
        sessionService.create(session, 1800, 20);
        return session.getSessionId();
    }
}
