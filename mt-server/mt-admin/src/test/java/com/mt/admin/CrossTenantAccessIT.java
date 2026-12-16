package com.mt.admin;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import com.mt.framework.security.SessionInfo;
import com.mt.framework.security.SessionService;
import com.mt.system.support.TenantProvisioner;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * <b>越权矩阵（硬门禁）</b>——立项稿成功度量第 2 条的唯一证据来源。
 * <p>
 * 4 类越权，每类都断言 <b>HTTP 状态 + 业务码 + 数据行数/字段</b>：
 * <ol>
 * <li>跨租户读 / 写 → {@code 403 A0302}，且目标数据未被改动；</li>
 * <li>数据范围外（详情 / 写 / 删） → {@code 403 A0304}，且目标数据未被改动；</li>
 * <li>越权按钮对应接口 → {@code 403 A0301}，且无新增行；</li>
 * <li>伪造 {@code tenant_id} → {@code 400 A0220}，且无新增行。</li>
 * </ol>
 * 另含"列表静默过滤"（范围外数据不返回、不报错）。
 *
 * @author shang
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("mysql")
class CrossTenantAccessIT {

    private static final long TENANT_A = 1L;
    private static final long TENANT_B = 2L;

    private static final long DEPT_HQ = 1001L;
    private static final long DEPT_MARKET = 1004L;

    private static final long USER_A_ADMIN = 301L;
    private static final long USER_A_MGR = 302L;
    private static final long USER_A_OTHER = 303L;
    private static final long USER_A_NOPERM = 304L;
    private static final long USER_B_ADMIN = 201L;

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

    private String sidAdminA;
    private String sidMgrA;
    private String sidOtherA;
    private String sidNoPermA;

    @BeforeEach
    void prepare() {
        cleanAll();

        insertTenant(TENANT_A, "tenantA", "租户A");
        insertTenant(TENANT_B, "tenantB", "租户B");

        // 用真实开通逻辑生成菜单副本 + 3 个模板角色 + 98 行授权（同时验证 C-01）
        tenantProvisioner.provision(TENANT_A, 1L);
        tenantProvisioner.provision(TENANT_B, 1L);

        insertDept(DEPT_HQ, TENANT_A, "总部");
        insertDept(DEPT_MARKET, TENANT_A, "市场部");

        long tenantAdminRoleId = roleId(TENANT_A, "tenant_admin");
        insertUser(USER_A_ADMIN, TENANT_A, DEPT_HQ, "a_admin", tenantAdminRoleId);
        insertUser(USER_A_OTHER, TENANT_A, DEPT_MARKET, "a_other", null);
        insertUser(USER_A_NOPERM, TENANT_A, DEPT_MARKET, "a_noperm", null);
        insertUser(USER_B_ADMIN, TENANT_B, null, "b_admin", roleId(TENANT_B, "tenant_admin"));

        // a_other：数据范围=3（本部门），并授予 user 模块的 list/query/edit/remove
        long scopeDeptRoleId = insertScopeRole(TENANT_A, "scope_dept", "3");
        grantUserModule(TENANT_A, scopeDeptRoleId);
        bindRole(TENANT_A, USER_A_OTHER, scopeDeptRoleId);

        // a_mgr：数据范围=3，同样授权（用于"范围内可访问"的正向对照）
        long scopeMgrRoleId = insertScopeRole(TENANT_A, "scope_mgr", "3");
        grantUserModule(TENANT_A, scopeMgrRoleId);
        insertUser(USER_A_MGR, TENANT_A, DEPT_MARKET, "a_mgr", scopeMgrRoleId);

        sidAdminA = session(TENANT_A, USER_A_ADMIN, DEPT_HQ);
        sidMgrA = session(TENANT_A, USER_A_MGR, DEPT_MARKET);
        sidOtherA = session(TENANT_A, USER_A_OTHER, DEPT_MARKET);
        sidNoPermA = session(TENANT_A, USER_A_NOPERM, DEPT_MARKET);
    }

    @AfterEach
    void tearDown() {
        cleanAll();
    }

    // ==================== 1. 跨租户 ====================

    @Test
    @DisplayName("跨租户读 → 403 A0302，且响应不含对方任何业务字段（AC-27-1）")
    void crossTenantRead() throws Exception {
        mockMvc.perform(get("/api/system/user/" + USER_B_ADMIN).header("Authorization", "Session " + sidAdminA))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("A0302"))
                .andExpect(jsonPath("$.msg").value("无权访问其他租户的数据"))
                .andExpect(jsonPath("$.data").doesNotExist())
                .andExpect(jsonPath("$.username").doesNotExist())
                .andExpect(jsonPath("$.nickname").doesNotExist());
        // 数据行数不变
        assertThat(userCount(TENANT_B)).isEqualTo(1);
    }

    @Test
    @DisplayName("跨租户写 → 403 A0302，且目标数据未被改动（AC-27-2）")
    void crossTenantWrite() throws Exception {
        String before = nickname(USER_B_ADMIN);
        String body = objectMapper.writeValueAsString(Map.of("userId", USER_B_ADMIN, "nickname", "被篡改"));
        mockMvc.perform(put("/api/system/user").header("Authorization", "Session " + sidAdminA)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("A0302"));
        assertThat(nickname(USER_B_ADMIN)).isEqualTo(before);
    }

    // ==================== 2. 数据范围外 ====================

    @Test
    @DisplayName("数据范围外详情 → 403 A0304（AC-F28-2）")
    void outOfScopeDetail() throws Exception {
        // a_other 数据范围=3（市场部 1004），a_admin 在总部 1001 → 范围外
        mockMvc.perform(get("/api/system/user/" + USER_A_ADMIN).header("Authorization", "Session " + sidOtherA))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("A0304"))
                .andExpect(jsonPath("$.msg").value("该数据不在您的数据权限范围内"))
                .andExpect(jsonPath("$.data").doesNotExist());
    }

    @Test
    @DisplayName("数据范围外编辑 → 403 A0304，且数据未被改动")
    void outOfScopeEdit() throws Exception {
        String before = nickname(USER_A_ADMIN);
        String body = objectMapper.writeValueAsString(Map.of("userId", USER_A_ADMIN, "nickname", "被篡改"));
        mockMvc.perform(put("/api/system/user").header("Authorization", "Session " + sidOtherA)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("A0304"));
        assertThat(nickname(USER_A_ADMIN)).isEqualTo(before);
    }

    @Test
    @DisplayName("数据范围外删除 → 403 A0304，且 del_flag 仍为 0")
    void outOfScopeDelete() throws Exception {
        mockMvc.perform(delete("/api/system/user/" + USER_A_ADMIN).header("Authorization", "Session " + sidOtherA))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("A0304"));
        assertThat(delFlag(USER_A_ADMIN)).isEqualTo("0");
    }

    @Test
    @DisplayName("范围内详情可正常访问（正向对照：A0304 不是误伤）")
    void inScopeDetailAllowed() throws Exception {
        // a_mgr 与 a_other 同部门 1004
        mockMvc.perform(get("/api/system/user/" + USER_A_OTHER).header("Authorization", "Session " + sidMgrA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("00000"))
                .andExpect(jsonPath("$.data.username").value("a_other"));
    }

    @Test
    @DisplayName("列表静默过滤：范围外数据不返回、不报错（AC-25-1）")
    void listSilentlyFiltered() throws Exception {
        MvcResult result = mockMvc.perform(get("/api/system/user/page?pageSize=50")
                        .header("Authorization", "Session " + sidOtherA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("00000"))
                .andReturn();
        JsonNode data = objectMapper.readTree(result.getResponse()
                .getContentAsString(StandardCharsets.UTF_8)).path("data");
        // 市场部 1004 只有 a_other / a_noperm（a_mgr 也在 1004，共 3 人）；总部 a_admin 不可见
        List<String> usernames = new java.util.ArrayList<>();
        data.path("list").forEach(node -> usernames.add(node.path("username").asText()));
        assertThat(usernames).doesNotContain("a_admin");
        assertThat(usernames).contains("a_other");
    }

    // ==================== 3. 越权按钮 → A0301 ====================

    @Test
    @DisplayName("无权限码调用新增用户接口 → 403 A0301，且无新增行（AC-24-3）")
    void noPermissionOnAddUser() throws Exception {
        long before = userCount(TENANT_A);
        String body = objectMapper.writeValueAsString(Map.of(
                "username", "hacker01", "nickname", "越权", "password", "Hacker123"));
        mockMvc.perform(post("/api/system/user").header("Authorization", "Session " + sidNoPermA)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("A0301"))
                .andExpect(jsonPath("$.msg").value("您没有该操作的权限"));
        assertThat(userCount(TENANT_A)).isEqualTo(before);
    }

    // ==================== 4. 伪造 tenant_id → A0220 ====================

    @Test
    @DisplayName("请求体伪造 tenantId → 400 A0220，且无新增行（AC-27-3）")
    void forgedTenantIdRejected() throws Exception {
        long before = userCount(TENANT_A);
        String body = objectMapper.writeValueAsString(Map.of(
                "username", "forged01", "nickname", "伪造租户", "password", "Forge123",
                "tenantId", TENANT_B));
        mockMvc.perform(post("/api/system/user").header("Authorization", "Session " + sidAdminA)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("A0220"))
                .andExpect(jsonPath("$.msg").value("请求包含非法的租户标识"));
        assertThat(userCount(TENANT_A)).isEqualTo(before);
        assertThat(userCount(TENANT_B)).isEqualTo(1);
    }

    // ==================== 夹具 ====================

    private void cleanAll() {
        for (long tenantId : new long[]{TENANT_A, TENANT_B}) {
            jdbcTemplate.update("DELETE FROM sys_user_role WHERE tenant_id = ?", tenantId);
            jdbcTemplate.update("DELETE FROM sys_role_menu WHERE tenant_id = ?", tenantId);
            jdbcTemplate.update("DELETE FROM sys_role_dept WHERE tenant_id = ?", tenantId);
            jdbcTemplate.update("DELETE FROM sys_role WHERE tenant_id = ?", tenantId);
            jdbcTemplate.update("DELETE FROM sys_user WHERE tenant_id = ?", tenantId);
            jdbcTemplate.update("DELETE FROM sys_dept WHERE tenant_id = ?", tenantId);
            jdbcTemplate.update("DELETE FROM sys_menu WHERE tenant_id = ?", tenantId);
            jdbcTemplate.update("DELETE FROM sys_tenant WHERE tenant_id = ?", tenantId);
        }
    }

    private void insertTenant(long tenantId, String code, String name) {
        jdbcTemplate.update("""
                INSERT INTO sys_tenant (tenant_id, tenant_code, tenant_name, status, create_by, create_time, del_flag)
                VALUES (?, ?, ?, '0', 0, CURRENT_TIMESTAMP, '0')
                """, tenantId, code, name);
    }

    private void insertDept(long deptId, long tenantId, String name) {
        jdbcTemplate.update("""
                INSERT INTO sys_dept (dept_id, tenant_id, parent_id, ancestors, dept_name, order_num, status,
                                      create_by, create_time, del_flag)
                VALUES (?, ?, 0, '0', ?, 1, '0', 0, CURRENT_TIMESTAMP, '0')
                """, deptId, tenantId, name);
    }

    private void insertUser(long userId, long tenantId, Long deptId, String username, Long roleId) {
        jdbcTemplate.update("""
                INSERT INTO sys_user (user_id, tenant_id, dept_id, username, nickname, password, gender, status,
                                      create_by, create_time, del_flag)
                VALUES (?, ?, ?, ?, ?, ?, '0', '0', 0, CURRENT_TIMESTAMP, '0')
                """, userId, tenantId, deptId, username, username + "昵称", PWD_HASH);
        if (roleId != null) {
            bindRole(tenantId, userId, roleId);
        }
    }

    private void bindRole(long tenantId, long userId, long roleId) {
        jdbcTemplate.update("""
                INSERT INTO sys_user_role (tenant_id, user_id, role_id, create_by, create_time, del_flag)
                VALUES (?, ?, ?, 0, CURRENT_TIMESTAMP, '0')
                """, tenantId, userId, roleId);
    }

    private long roleId(long tenantId, String roleKey) {
        return jdbcTemplate.queryForObject(
                "SELECT role_id FROM sys_role WHERE tenant_id = ? AND role_key = ? AND del_flag = '0'",
                Long.class, tenantId, roleKey);
    }

    private long insertScopeRole(long tenantId, String roleKey, String dataScope) {
        jdbcTemplate.update("""
                INSERT INTO sys_role (tenant_id, role_name, role_key, role_sort, data_scope, status,
                                      create_by, create_time, del_flag)
                VALUES (?, ?, ?, 9, ?, '0', 0, CURRENT_TIMESTAMP, '0')
                """, tenantId, roleKey, roleKey, dataScope);
        return jdbcTemplate.queryForObject(
                "SELECT role_id FROM sys_role WHERE tenant_id = ? AND role_key = ? AND del_flag = '0'",
                Long.class, tenantId, roleKey);
    }

    /** 授予 user 模块的 list/query/edit/remove（菜单 1200/1201/1203/1207） */
    private void grantUserModule(long tenantId, long roleId) {
        List<Long> menuIds = jdbcTemplate.queryForList(
                "SELECT menu_id FROM sys_menu WHERE tenant_id = ? AND perms IN "
                        + "('system:user:list','system:user:query','system:user:edit','system:user:remove') "
                        + "AND del_flag = '0'", Long.class, tenantId);
        assertThat(menuIds).as("租户菜单副本必须存在（C-01 复制成功）").hasSize(4);
        for (Long menuId : menuIds) {
            jdbcTemplate.update("""
                    INSERT INTO sys_role_menu (tenant_id, role_id, menu_id, create_by, create_time, del_flag)
                    VALUES (?, ?, ?, 0, CURRENT_TIMESTAMP, '0')
                    """, tenantId, roleId, menuId);
        }
    }

    private String session(long tenantId, long userId, Long deptId) {
        SessionInfo session = SessionInfo.builder()
                .ownerTenantId(tenantId)
                .currentTenantId(tenantId)
                .userId(userId)
                .username("u" + userId)
                .nickname("u" + userId)
                .tenantCode("tenant" + tenantId)
                .tenantName("租户" + tenantId)
                .deptId(deptId)
                .loginIp("127.0.0.1")
                .platformAdmin(false)
                .build();
        sessionService.create(session, 1800, 20);
        return session.getSessionId();
    }

    private long userCount(long tenantId) {
        return jdbcTemplate.queryForObject(
                "SELECT COUNT(1) FROM sys_user WHERE tenant_id = ? AND del_flag = '0'", Long.class, tenantId);
    }

    private String nickname(long userId) {
        return jdbcTemplate.queryForObject(
                "SELECT nickname FROM sys_user WHERE user_id = ?", String.class, userId);
    }

    private String delFlag(long userId) {
        return jdbcTemplate.queryForObject(
                "SELECT del_flag FROM sys_user WHERE user_id = ?", String.class, userId);
    }
}
