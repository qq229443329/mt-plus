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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 跨租户切换—— <b> 回归测试</b>。
 * <p>
 * 覆盖 Lead 要求的 6 条 + 2 条补充：
 * ① 切换成功且 <b>/auth/routers 返回新租户菜单副本</b>；② 切回成功；③ 租户管理员 →；
 * ④ 目标不存在 →；⑤ 目标停用 →；⑥ 切换后写操作不被 误拦（且旧租户值会被拦）；
 * ⑦ 切回平台后跨租户聚合列表恢复；⑧ 授权在租户上下文下正确补齐祖先链。
 *
 * @author shang
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("mysql")
class TenantSwitchIT {

    private static final long TENANT_A = 1L;
    private static final long TENANT_B = 2L;
    private static final long U_ADMIN_A = 701L;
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

    private String adminSid;
    private String tenantAdminSid;

    @BeforeEach
    void prepare() {
        clean();
        insertTenant(TENANT_A, "tenantA", "租户A", "0");
        insertTenant(TENANT_B, "tenantB", "租户B", "0");
        tenantProvisioner.provision(TENANT_A, 1L);
        tenantProvisioner.provision(TENANT_B, 1L);

        long tenantAdminRole = jdbcTemplate.queryForObject(
                "SELECT role_id FROM sys_role WHERE tenant_id = ? AND role_key = 'tenant_admin' AND del_flag='0'",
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

        adminSid = session(0L, 1L, "admin", true);
        tenantAdminSid = session(TENANT_A, U_ADMIN_A, "u_admin", false);
        // P-25 同类：权限缓存按 (tenantId,userId) 命中，用例间重建角色后必须失效
        permissionService.invalidate(TENANT_A, List.of(U_ADMIN_A));
    }

    @AfterEach
    void tearDown() {
        clean();
    }

    // ==================== ① 切换成功 + 路由返回新租户菜单副本 ====================

    @Test
    @DisplayName("A7 切换成功：currentTenantId 变更、存储键不变、/auth/routers 返回新租户菜单副本")
    void switchSuccessAndRouterReloaded() throws Exception {
        // 平台上下文：根节点是模板 ID（1000/1700/1800/1900）
        List<Long> platformRoots = rootMenuIds(adminSid);
        assertThat(platformRoots).containsExactly(1000L, 1700L, 1800L, 1900L);

        MvcResult result = mockMvc.perform(post("/api/auth/tenant/switch")
                        .header("Authorization", "Session " + adminSid)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("tenantId", TENANT_A))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("00000"))
                .andExpect(jsonPath("$.data.currentTenantId").value(1))
                .andExpect(jsonPath("$.data.ownerTenantId").value(0))
                .andExpect(jsonPath("$.data.tenantCode").value("tenantA"))
                .andExpect(jsonPath("$.data.needReloadRouter").value(true))
                .andReturn();
        assertThat(result.getResponse().getContentAsString(StandardCharsets.UTF_8)).contains("租户A");

        // 存储键不变（仍按 ownerTenantId=0 定位）
        SessionInfo session = sessionService.find(adminSid);
        assertThat(session).isNotNull();
        assertThat(session.getOwnerTenantId()).isZero();
        assertThat(session.getCurrentTenantId()).isEqualTo(TENANT_A);

        // ★ /auth/routers 必须是"租户A 的菜单副本"（AUTO_INCREMENT 新 ID，不等于平台模板 ID），
        //   期望值从库里查，避免假设 ID 偏移
        List<Long> expectedRoots = tenantRootMenuIds(TENANT_A);
        assertThat(expectedRoots).hasSize(4);
        List<Long> tenantRoots = rootMenuIds(adminSid);
        assertThat(tenantRoots).containsExactlyElementsOf(expectedRoots);
        assertThat(tenantRoots).allSatisfy(id -> assertThat(id).isGreaterThan(1913L));

        // 平台管理员进入租户后拥有该租户全部菜单权限（permission-model §2）
        assertThat(perms(adminSid)).hasSize(45);
    }

    // ==================== ② 切回成功 ====================

    @Test
    @DisplayName("A8 切回平台：currentTenantId=0，路由回到平台模板树")
    void exitSuccess() throws Exception {
        List<Long> tenantRoots = tenantRootMenuIds(TENANT_A);
        switchTo(TENANT_A);
        assertThat(rootMenuIds(adminSid)).containsExactlyElementsOf(tenantRoots);

        mockMvc.perform(post("/api/auth/tenant/switch/exit")
                        .header("Authorization", "Session " + adminSid))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("00000"))
                .andExpect(jsonPath("$.data.currentTenantId").value(0))
                .andExpect(jsonPath("$.data.ownerTenantId").value(0));

        assertThat(rootMenuIds(adminSid)).containsExactly(1000L, 1700L, 1800L, 1900L);
    }

    @Test
    @DisplayName("A8 已在平台上下文再退出 → 409 A0202")
    void exitWhenAlreadyPlatform() throws Exception {
        mockMvc.perform(post("/api/auth/tenant/switch/exit")
                        .header("Authorization", "Session " + adminSid))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("A0202"));
    }

    // ==================== ③ 租户管理员 → A0301 ====================

    @Test
    @DisplayName("租户管理员调用切换 → 403 A0301")
    void tenantAdminForbidden() throws Exception {
        mockMvc.perform(post("/api/auth/tenant/switch")
                        .header("Authorization", "Session " + tenantAdminSid)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("tenantId", TENANT_B))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("A0301"))
                .andExpect(jsonPath("$.msg").value("您没有该操作的权限"));
        // 上下文未变
        assertThat(sessionService.find(tenantAdminSid).getCurrentTenantId()).isEqualTo(TENANT_A);
    }

    // ==================== ④ 目标不存在 → A0203 ====================

    @Test
    @DisplayName("目标租户不存在 → 404 A0203")
    void targetNotFound() throws Exception {
        mockMvc.perform(post("/api/auth/tenant/switch")
                        .header("Authorization", "Session " + adminSid)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tenantId\":999}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("A0203"));
    }

    // ==================== ⑤ 目标停用 → A0202 ====================

    @Test
    @DisplayName("目标租户已停用 → 409 A0202")
    void targetDisabled() throws Exception {
        jdbcTemplate.update("UPDATE sys_tenant SET status = '1' WHERE tenant_id = ?", TENANT_B);
        mockMvc.perform(post("/api/auth/tenant/switch")
                        .header("Authorization", "Session " + adminSid)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("tenantId", TENANT_B))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("A0202"));
    }

    // ==================== ⑥ 切换后写操作不被 A0220 误拦 ====================

    @Test
    @DisplayName("切换后写操作：tenantId=新租户放行，tenantId=旧租户被 A0220 拦（防篡改随之更新）")
    void tenantIdGuardFollowsSwitch() throws Exception {
        switchTo(TENANT_A);

        // 携带"新租户"值 → 放行（与当前租户一致）
        mockMvc.perform(post("/api/system/user")
                        .header("Authorization", "Session " + adminSid)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "username", "sw_ok01", "nickname", "切换后新增", "password", "Passw0rd1",
                                "tenantId", TENANT_A))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("00000"));

        // 携带"旧租户(0)"值 → A0220（证明校验基准已随切换更新）
        mockMvc.perform(post("/api/system/user")
                        .header("Authorization", "Session " + adminSid)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "username", "sw_bad01", "nickname", "伪造旧租户", "password", "Passw0rd1",
                                "tenantId", 0))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("A0220"));
    }

    // ==================== ⑦ 切回平台后聚合列表恢复 ====================

    @Test
    @DisplayName("切回平台后跨租户聚合列表恢复（tenantCode 列存在）")
    void platformAggregateRestored() throws Exception {
        switchTo(TENANT_A);
        // 租户上下文：用户列表只含本租户，且无 tenantCode
        MvcResult inTenant = mockMvc.perform(get("/api/system/user/page?pageSize=50")
                        .header("Authorization", "Session " + adminSid))
                .andExpect(status().isOk()).andReturn();
        JsonNode tenantList = objectMapper.readTree(inTenant.getResponse()
                .getContentAsString(StandardCharsets.UTF_8)).path("data").path("list");
        tenantList.forEach(n -> assertThat(n.path("tenantCode").isNull()).isTrue());

        mockMvc.perform(post("/api/auth/tenant/switch/exit")
                        .header("Authorization", "Session " + adminSid)).andExpect(status().isOk());

        MvcResult inPlatform = mockMvc.perform(get("/api/system/user/page?pageSize=50")
                        .header("Authorization", "Session " + adminSid))
                .andExpect(status().isOk()).andReturn();
        JsonNode platformList = objectMapper.readTree(inPlatform.getResponse()
                .getContentAsString(StandardCharsets.UTF_8)).path("data").path("list");
        assertThat(platformList.size()).isGreaterThanOrEqualTo(2);
        boolean hasTenantCode = false;
        for (JsonNode node : platformList) {
            if (!node.path("tenantCode").isNull()) {
                hasTenantCode = true;
            }
        }
        assertThat(hasTenantCode).as("平台上下文必须返回 tenantCode 列").isTrue();
    }

    // ==================== ⑧ BUG-002 核查：租户上下文下的 R9 授权 ====================

    @Test
    @DisplayName("BUG-002 核查：租户上下文下 R9 授权提交子节点 → 自动补齐祖先链、条数正确")
    void assignMenusFillsAncestorsInTenantContext() throws Exception {
        // 先确认租户管理员的权限码齐全（否则后面的 403 会是"缺权限"而非"授权逻辑错"）
        assertThat(perms(tenantAdminSid))
                .as("tenant_admin 模板角色应含角色新增/菜单授权权限")
                .contains("system:role:add", "system:role:assignMenu");

        // 用租户管理员会话（上下文 = 租户A），新建一个角色
        MvcResult created = mockMvc.perform(post("/api/system/role")
                        .header("Authorization", "Session " + tenantAdminSid)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"roleName\":\"授权测试角色\",\"roleKey\":\"assign_probe\",\"roleSort\":9,\"status\":\"0\"}"))
                .andExpect(status().isOk()).andReturn();
        long roleId = objectMapper.readTree(created.getResponse().getContentAsString(StandardCharsets.UTF_8))
                .path("data").path("roleId").asLong();

        // 取租户A 副本里的三个子节点（用户管理/用户查询/部门管理），父节点应为同一个目录
        long userMenu = tenantMenuIdByPerms(TENANT_A, "system:user:list");
        long userQuery = tenantMenuIdByPerms(TENANT_A, "system:user:query");
        long deptMenu = tenantMenuIdByPerms(TENANT_A, "system:dept:list");
        long parentId = jdbcTemplate.queryForObject(
                "SELECT parent_id FROM sys_menu WHERE menu_id = ?", Long.class, userMenu);
        assertThat(parentId).isPositive();

        MvcResult result = mockMvc.perform(put("/api/system/role/" + roleId + "/menus")
                        .header("Authorization", "Session " + tenantAdminSid)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"menuIds\":[" + userMenu + "," + userQuery + "," + deptMenu + "]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("00000"))
                .andReturn();
        JsonNode saved = objectMapper.readTree(result.getResponse()
                .getContentAsString(StandardCharsets.UTF_8)).path("data").path("savedMenuIds");
        List<Long> savedIds = new ArrayList<>();
        saved.forEach(n -> savedIds.add(n.asLong()));

        assertThat(savedIds).as("必须补齐祖先 parentId=%s，实际 saved=%s", parentId, savedIds).contains(parentId);
        assertThat(savedIds).contains(userMenu, userQuery, deptMenu);
        assertThat(savedIds).as("3 个子节点 + 1 个祖先 = 4").hasSize(4);

        long rows = jdbcTemplate.queryForObject(
                "SELECT COUNT(1) FROM sys_role_menu WHERE tenant_id = ? AND role_id = ? AND del_flag = '0'",
                Long.class, TENANT_A, roleId);
        assertThat(rows).isEqualTo(4);
    }

    private List<Long> tenantRootMenuIds(long tenantId) {
        return jdbcTemplate.queryForList(
                "SELECT menu_id FROM sys_menu WHERE tenant_id = ? AND parent_id = 0 AND del_flag = '0' "
                        + "AND menu_type IN ('M','C') ORDER BY order_num, menu_id", Long.class, tenantId);
    }

    private long tenantMenuIdByPerms(long tenantId, String perms) {
        return jdbcTemplate.queryForObject(
                "SELECT menu_id FROM sys_menu WHERE tenant_id = ? AND perms = ? AND del_flag = '0'",
                Long.class, tenantId, perms);
    }

    // ==================== 工具 ====================

    private void switchTo(long tenantId) throws Exception {
        mockMvc.perform(post("/api/auth/tenant/switch")
                        .header("Authorization", "Session " + adminSid)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("tenantId", tenantId))))
                .andExpect(status().isOk());
    }

    private List<Long> rootMenuIds(String sid) throws Exception {
        MvcResult result = mockMvc.perform(get("/api/auth/routers")
                        .header("Authorization", "Session " + sid))
                .andExpect(status().isOk()).andReturn();
        JsonNode tree = objectMapper.readTree(result.getResponse()
                .getContentAsString(StandardCharsets.UTF_8)).path("data");
        List<Long> ids = new ArrayList<>();
        tree.forEach(n -> ids.add(n.path("menuId").asLong()));
        return ids;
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

    private void insertTenant(long tenantId, String code, String name, String status) {
        jdbcTemplate.update("""
                INSERT INTO sys_tenant (tenant_id, tenant_code, tenant_name, status, create_by, create_time, del_flag)
                VALUES (?, ?, ?, ?, 0, CURRENT_TIMESTAMP, '0')
                """, tenantId, code, name, status);
    }

    private String session(long tenantId, long userId, String username, boolean platformAdmin) {
        SessionInfo session = SessionInfo.builder()
                .ownerTenantId(tenantId).currentTenantId(tenantId).userId(userId)
                .username(username).nickname(username)
                .tenantCode(tenantId == 0 ? "platform" : "tenantA")
                .tenantName(tenantId == 0 ? "平台租户" : "租户A")
                .loginIp("127.0.0.1").platformAdmin(platformAdmin).build();
        sessionService.create(session, 1800, 20);
        return session.getSessionId();
    }
}
