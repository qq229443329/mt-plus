package com.mt.admin;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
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
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * <b>权限/数据范围缓存失效实测</b>。
 * <p>
 * 目标：证明"改授权 / 删角色 / 停用角色 / 停用用户 / 改数据范围"后
 * <b>已登录用户在 ≤5 秒内（实测通常 &lt; 1 秒）立即生效</b>，且<b>无需重新登录</b>。
 * 每个用例都记录并打印实际耗时（毫秒），作为验收证据。
 * <p>
 * 另含菜单树 {@code tenantId} 断言。
 *
 * @author shang
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("mysql")
class RolePermissionInvalidationIT {

    private static final long TENANT = 1L;
    private static final long DEPT_HQ = 1001L;
    private static final long DEPT_MARKET = 1004L;

    private static final long U_ADMIN = 401L;
    private static final long U_DEV = 402L;
    private static final long U_MGR = 403L;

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
    private com.mt.framework.security.PermissionService permissionService;

    @Autowired
    private com.mt.framework.security.DataScopeService dataScopeService;

    private String sidAdmin;
    private String sidDev;
    private String sidMgr;
    private long roleDev;
    private long roleMgr;

    @BeforeEach
    void prepare() {
        clean();

        jdbcTemplate.update("""
                INSERT INTO sys_tenant (tenant_id, tenant_code, tenant_name, status, create_by, create_time, del_flag)
                VALUES (?, 'tenantA', '租户A', '0', 0, CURRENT_TIMESTAMP, '0')
                """, TENANT);
        tenantProvisioner.provision(TENANT, 1L);

        insertDept(DEPT_HQ, "总部");
        insertDept(DEPT_MARKET, "市场部");

        long tenantAdminRole = roleId("tenant_admin");
        insertUser(U_ADMIN, DEPT_HQ, "u_admin", tenantAdminRole);
        insertUser(U_DEV, DEPT_MARKET, "a_dev", null);
        insertUser(U_MGR, DEPT_MARKET, "a_mgr", null);

        roleDev = insertRole("r_dev", "5");
        grant(roleDev, "system:user:list");
        bind(U_DEV, roleDev);

        roleMgr = insertRole("r_scope", "3");
        grant(roleMgr, "system:user:list");
        bind(U_MGR, roleMgr);

        sidAdmin = session(U_ADMIN, DEPT_HQ);
        sidDev = session(U_DEV, DEPT_MARKET);
        sidMgr = session(U_MGR, DEPT_MARKET);

        // 关键：权限/数据范围缓存按 (tenantId,userId) 命中，测试内重建角色后必须显式失效，
        // 否则上一个用例的缓存会污染本用例的初始断言（生产由"角色变更→INCR 版本"负责）
        permissionService.invalidate(TENANT, List.of(U_ADMIN, U_DEV, U_MGR));
        dataScopeService.invalidate(TENANT, List.of(U_ADMIN, U_DEV, U_MGR));
    }

    @AfterEach
    void tearDown() {
        clean();
    }

    // ==================== 1. 改授权 → 立即生效 ====================

    @Test
    @DisplayName("改角色授权 → 已登录用户 /auth/perms 立即变化（旧码消失、新码生效，实测耗时）")
    void assignMenuTakesEffectImmediately() throws Exception {
        assertThat(perms(sidDev)).contains("system:user:list").doesNotContain("system:dept:list");

        long start = System.nanoTime();
        String body = objectMapper.writeValueAsString(Map.of(
                "menuIds", List.of(menuIdByPerms("system:dept:list"))));
        mockMvc.perform(put("/api/system/role/" + roleDev + "/menus")
                        .header("Authorization", "Session " + sidAdmin)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("00000"));

        // 立即（不重新登录）用同一会话请求
        List<String> codes = perms(sidDev);
        long elapsedMs = (System.nanoTime() - start) / 1_000_000;
        System.out.println("### [US-17] 改授权后权限生效耗时 = " + elapsedMs + " ms");

        assertThat(codes).contains("system:dept:list").doesNotContain("system:user:list");
        assertThat(elapsedMs).as("必须在 5 秒内生效").isLessThan(5000L);
    }

    @Test
    @DisplayName("清空角色授权 → 该用户立即失去全部权限码（AC-17-3）")
    void clearMenusTakesEffectImmediately() throws Exception {
        assertThat(perms(sidDev)).contains("system:user:list");

        long start = System.nanoTime();
        mockMvc.perform(put("/api/system/role/" + roleDev + "/menus")
                        .header("Authorization", "Session " + sidAdmin)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"menuIds\":[]}"))
                .andExpect(status().isOk());

        List<String> codes = perms(sidDev);
        long elapsedMs = (System.nanoTime() - start) / 1_000_000;
        System.out.println("### [AC-17-3] 清空授权后权限生效耗时 = " + elapsedMs + " ms");

        assertThat(codes).isEmpty();
        assertThat(elapsedMs).isLessThan(5000L);

        // 菜单路由也立即为空（AC-17-3 后半）
        MvcResult routers = mockMvc.perform(get("/api/auth/routers")
                        .header("Authorization", "Session " + sidDev))
                .andExpect(status().isOk()).andReturn();
        assertThat(objectMapper.readTree(routers.getResponse()
                .getContentAsString(StandardCharsets.UTF_8)).path("data").size()).isZero();
    }

    // ==================== 2. 删角色 → 立即回收 ====================

    @Test
    @DisplayName("删除角色 → 绑定用户权限立即回收（AC-19-2，实测耗时）")
    void deleteRoleTakesEffectImmediately() throws Exception {
        assertThat(perms(sidDev)).contains("system:user:list");

        long start = System.nanoTime();
        mockMvc.perform(delete("/api/system/role/" + roleDev)
                        .header("Authorization", "Session " + sidAdmin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("00000"))
                .andExpect(jsonPath("$.data.affectedUserCount").value(1));

        List<String> codes = perms(sidDev);
        long elapsedMs = (System.nanoTime() - start) / 1_000_000;
        System.out.println("### [AC-19-2] 删角色后权限回收耗时 = " + elapsedMs + " ms");

        assertThat(codes).doesNotContain("system:user:list");
        assertThat(elapsedMs).isLessThan(5000L);

        // 且接口立即 403 A0301（US-19 AC-19-2）
        mockMvc.perform(get("/api/system/user/page").header("Authorization", "Session " + sidDev))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("A0301"));
    }

    // ==================== 3. 停用角色 → 立即收缩 ====================

    @Test
    @DisplayName("停用角色 → 该角色带来的权限立即失效（AC-18-4 / AC-26-3）")
    void disableRoleTakesEffectImmediately() throws Exception {
        assertThat(perms(sidDev)).contains("system:user:list");

        long start = System.nanoTime();
        mockMvc.perform(put("/api/system/role/status")
                        .header("Authorization", "Session " + sidAdmin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("roleId", roleDev, "status", "1"))))
                .andExpect(status().isOk());

        List<String> codes = perms(sidDev);
        long elapsedMs = (System.nanoTime() - start) / 1_000_000;
        System.out.println("### [AC-18-4] 停用角色后权限失效耗时 = " + elapsedMs + " ms");

        assertThat(codes).doesNotContain("system:user:list");
        assertThat(elapsedMs).isLessThan(5000L);
    }

    // ==================== 4. 停用用户 → A0236 ====================

    @Test
    @DisplayName("停用用户 → 旧会话立即失效且返回 A0236（AC-15-2，实测耗时）")
    void disableUserTakesEffectImmediately() throws Exception {
        mockMvc.perform(get("/api/auth/me").header("Authorization", "Session " + sidDev))
                .andExpect(status().isOk());

        long start = System.nanoTime();
        mockMvc.perform(put("/api/system/user/status")
                        .header("Authorization", "Session " + sidAdmin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("userId", U_DEV, "status", "1"))))
                .andExpect(status().isOk());

        MvcResult result = mockMvc.perform(get("/api/auth/me")
                        .header("Authorization", "Session " + sidDev))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("A0236"))
                .andExpect(jsonPath("$.msg").value("账号已被停用，请联系管理员"))
                .andReturn();
        long elapsedMs = (System.nanoTime() - start) / 1_000_000;
        System.out.println("### [AC-15-2] 停用用户后旧会话失效耗时 = " + elapsedMs + " ms, body="
                + result.getResponse().getContentAsString(StandardCharsets.UTF_8));

        assertThat(elapsedMs).isLessThan(5000L);
        // 会话键已删除（立即失效，不是"下次请求才拦"）
        assertThat(sessionService.find(sidDev)).isNull();
        // D-QA-02：墓碑必须存在且原因为 disabled（否则旧 sessionId 只能得到 A0230）
        assertThat(sessionService.tombReason(sidDev)).isEqualTo("disabled");
        // 该用户已无任何活跃会话（等价于 Redis 中 mt:sess:{t}:{sid} / loc / index 均已清理）
        assertThat(sessionService.listOnline(TENANT, U_DEV)).isEmpty();
    }

    @Test
    @DisplayName("D-QA-04：/auth/perms 返回 C 菜单码 + F 按钮码（AC-23-2 的 8 个码）")
    void permsIncludeMenuNodeCodes() throws Exception {
        // 只授权 1200（C：system:user:list）+ 1201~1207（7 个 F 按钮码）
        long role = insertRole("r_menu_only", "5");
        List<Long> menuIds = jdbcTemplate.queryForList(
                "SELECT menu_id FROM sys_menu WHERE tenant_id = ? AND del_flag = '0' AND ("
                        + "perms = 'system:user:list' OR perms LIKE 'system:user:%' AND menu_type = 'F')",
                Long.class, TENANT);
        assertThat(menuIds).hasSize(8);
        for (Long menuId : menuIds) {
            jdbcTemplate.update("""
                    INSERT INTO sys_role_menu (tenant_id, role_id, menu_id, create_by, create_time, del_flag)
                    VALUES (?, ?, ?, 0, CURRENT_TIMESTAMP, '0')
                    """, TENANT, role, menuId);
        }
        long userId = 409L;
        insertUser(userId, DEPT_MARKET, "a_menu_only", role);
        permissionService.invalidate(TENANT, List.of(userId));
        String sid = session(userId, DEPT_MARKET);

        List<String> codes = perms(sid);
        assertThat(codes).hasSize(8);
        // C 节点（菜单）的 perms 必须返回，不能"仅 F 节点"
        assertThat(codes).contains("system:user:list");
        assertThat(codes).contains("system:user:query", "system:user:add", "system:user:edit",
                "system:user:status", "system:user:resetPwd", "system:user:assignRole",
                "system:user:remove");
    }

    // ==================== 5. 数据范围变更 → 立即生效 ====================

    @Test
    @DisplayName("改角色数据范围 → 已登录用户的过滤条件立即变化（实测耗时）")
    void dataScopeChangeTakesEffectImmediately() throws Exception {
        // 初始：scope=3（本部门 1004）→ 看不到总部 1001 的 u_admin
        List<String> before = usernames(sidMgr);
        assertThat(before).contains("a_mgr", "a_dev").doesNotContain("u_admin");

        long start = System.nanoTime();
        mockMvc.perform(put("/api/system/role/" + roleMgr + "/data-scope")
                        .header("Authorization", "Session " + sidAdmin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"dataScope\":\"1\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.dataScope").value("1"));

        List<String> after = usernames(sidMgr);
        long elapsedMs = (System.nanoTime() - start) / 1_000_000;
        System.out.println("### [AC-21] 改数据范围后过滤生效耗时 = " + elapsedMs + " ms；before=" + before
                + " after=" + after);

        assertThat(after).contains("u_admin");
        assertThat(elapsedMs).as("必须在 5 秒内生效").isLessThan(5000L);
    }

    @Test
    @DisplayName("数据范围=2 自定义部门 → 立即按配置部门过滤")
    void customDeptScopeTakesEffectImmediately() throws Exception {
        long start = System.nanoTime();
        mockMvc.perform(put("/api/system/role/" + roleMgr + "/data-scope")
                        .header("Authorization", "Session " + sidAdmin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                Map.of("dataScope", "2", "deptIds", List.of(DEPT_HQ)))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.deptIds.length()").value(1));

        List<String> after = usernames(sidMgr);
        long elapsedMs = (System.nanoTime() - start) / 1_000_000;
        System.out.println("### [AC-21-2] 自定义部门范围生效耗时 = " + elapsedMs + " ms；after=" + after);

        // 现在只应看到总部（1001）的 u_admin
        assertThat(after).contains("u_admin").doesNotContain("a_dev");
        assertThat(elapsedMs).isLessThan(5000L);
    }

    // ==================== 6. 菜单树 tenantId ====================

    @Test
    @DisplayName("菜单树每个节点返回 tenantId：平台模板=0，租户副本=1（v1.2）")
    void menuTreeReturnsTenantId() throws Exception {
        // 平台上下文（admin，tenant 0）→ 模板节点 tenantId=0
        String adminSid = sessionService.create(SessionInfo.builder()
                .ownerTenantId(0L).currentTenantId(0L).userId(1L).username("admin")
                .tenantCode("platform").tenantName("平台租户").platformAdmin(true).loginIp("127.0.0.1")
                .build(), 1800, 5).getSessionId();

        JsonNode platformTree = tree(adminSid);
        List<Long> platformTenantIds = new ArrayList<>();
        collectTenantIds(platformTree, platformTenantIds);
        assertThat(platformTenantIds).isNotEmpty();
        assertThat(platformTenantIds).allSatisfy(id -> assertThat(id).isZero());

        // 租户上下文（u_admin，tenant 1）→ 副本节点 tenantId=1
        JsonNode tenantTree = tree(sidAdmin);
        List<Long> tenantIds = new ArrayList<>();
        collectTenantIds(tenantTree, tenantIds);
        assertThat(tenantIds).isNotEmpty();
        assertThat(tenantIds).allSatisfy(id -> assertThat(id).isEqualTo(TENANT));
    }

    private void collectTenantIds(JsonNode nodes, List<Long> out) {
        nodes.forEach(node -> {
            out.add(node.path("tenantId").asLong());
            JsonNode children = node.path("children");
            if (children.isArray() && !children.isEmpty()) {
                collectTenantIds(children, out);
            }
        });
    }

    // ==================== 工具 ====================

    private JsonNode tree(String sid) throws Exception {
        MvcResult result = mockMvc.perform(get("/api/system/menu/tree")
                        .header("Authorization", "Session " + sid))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("00000"))
                .andReturn();
        return objectMapper.readTree(result.getResponse()
                .getContentAsString(StandardCharsets.UTF_8)).path("data");
    }

    private List<String> perms(String sid) throws Exception {
        MvcResult result = mockMvc.perform(get("/api/auth/perms")
                        .header("Authorization", "Session " + sid))
                .andExpect(status().isOk()).andReturn();
        List<String> codes = new ArrayList<>();
        objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8))
                .path("data").forEach(n -> codes.add(n.asText()));
        return codes;
    }

    private List<String> usernames(String sid) throws Exception {
        MvcResult result = mockMvc.perform(get("/api/system/user/page?pageSize=50")
                        .header("Authorization", "Session " + sid))
                .andExpect(status().isOk()).andReturn();
        List<String> names = new ArrayList<>();
        objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8))
                .path("data").path("list").forEach(n -> names.add(n.path("username").asText()));
        return names;
    }

    private void clean() {
        jdbcTemplate.update("DELETE FROM sys_user_role WHERE tenant_id = ?", TENANT);
        jdbcTemplate.update("DELETE FROM sys_role_menu WHERE tenant_id = ?", TENANT);
        jdbcTemplate.update("DELETE FROM sys_role_dept WHERE tenant_id = ?", TENANT);
        jdbcTemplate.update("DELETE FROM sys_role WHERE tenant_id = ?", TENANT);
        jdbcTemplate.update("DELETE FROM sys_user WHERE tenant_id = ?", TENANT);
        jdbcTemplate.update("DELETE FROM sys_dept WHERE tenant_id = ?", TENANT);
        jdbcTemplate.update("DELETE FROM sys_menu WHERE tenant_id = ?", TENANT);
        jdbcTemplate.update("DELETE FROM sys_tenant WHERE tenant_id = ?", TENANT);
    }

    private void insertDept(long deptId, String name) {
        jdbcTemplate.update("""
                INSERT INTO sys_dept (dept_id, tenant_id, parent_id, ancestors, dept_name, order_num, status,
                                      create_by, create_time, del_flag)
                VALUES (?, ?, 0, '0', ?, 1, '0', 0, CURRENT_TIMESTAMP, '0')
                """, deptId, TENANT, name);
    }

    private void insertUser(long userId, Long deptId, String username, Long roleId) {
        jdbcTemplate.update("""
                INSERT INTO sys_user (user_id, tenant_id, dept_id, username, nickname, password, gender, status,
                                      create_by, create_time, del_flag)
                VALUES (?, ?, ?, ?, ?, ?, '0', '0', 0, CURRENT_TIMESTAMP, '0')
                """, userId, TENANT, deptId, username, username, PWD_HASH);
        if (roleId != null) {
            bind(userId, roleId);
        }
    }

    private void bind(long userId, long roleId) {
        jdbcTemplate.update("""
                INSERT INTO sys_user_role (tenant_id, user_id, role_id, create_by, create_time, del_flag)
                VALUES (?, ?, ?, 0, CURRENT_TIMESTAMP, '0')
                """, TENANT, userId, roleId);
    }

    private long roleId(String roleKey) {
        return jdbcTemplate.queryForObject(
                "SELECT role_id FROM sys_role WHERE tenant_id = ? AND role_key = ? AND del_flag = '0'",
                Long.class, TENANT, roleKey);
    }

    private long insertRole(String roleKey, String dataScope) {
        jdbcTemplate.update("""
                INSERT INTO sys_role (tenant_id, role_name, role_key, role_sort, data_scope, status,
                                      create_by, create_time, del_flag)
                VALUES (?, ?, ?, 9, ?, '0', 0, CURRENT_TIMESTAMP, '0')
                """, TENANT, roleKey, roleKey, dataScope);
        return roleId(roleKey);
    }

    private long menuIdByPerms(String perms) {
        return jdbcTemplate.queryForObject(
                "SELECT menu_id FROM sys_menu WHERE tenant_id = ? AND perms = ? AND del_flag = '0'",
                Long.class, TENANT, perms);
    }

    private void grant(long roleId, String perms) {
        jdbcTemplate.update("""
                INSERT INTO sys_role_menu (tenant_id, role_id, menu_id, create_by, create_time, del_flag)
                VALUES (?, ?, ?, 0, CURRENT_TIMESTAMP, '0')
                """, TENANT, roleId, menuIdByPerms(perms));
    }

    private String session(long userId, Long deptId) {
        SessionInfo session = SessionInfo.builder()
                .ownerTenantId(TENANT).currentTenantId(TENANT).userId(userId)
                .username("u" + userId).nickname("u" + userId)
                .tenantCode("tenantA").tenantName("租户A").deptId(deptId)
                .loginIp("127.0.0.1").platformAdmin(false).build();
        sessionService.create(session, 1800, 20);
        return session.getSessionId();
    }
}
