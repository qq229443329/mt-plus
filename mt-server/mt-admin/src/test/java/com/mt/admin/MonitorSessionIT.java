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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 在线会话脱敏与强制下线。
 * <p>
 * 两条关键断言：
 * <ol>
 * <li>持有 {@code monitor:session:forceLogout} → {@code sessionKey} <b>非空</b>；</li>
 * <li>不持有 → {@code sessionKey} <b>为 null</b>；两条路径下 {@code sessionId} 都必须脱敏（前 8 位 + ****）。</li>
 * </ol>
 *
 * @author shang
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("mysql")
class MonitorSessionIT {

    private static final long TENANT = 1L;
    private static final long U_VIEWER = 501L;
    private static final long U_FORCER = 502L;
    private static final long U_TARGET = 503L;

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

    private String sidViewer;
    private String sidForcer;
    private String sidTarget;

    @BeforeEach
    void prepare() {
        clean();
        // 清掉上一条用例遗留的会话，保证每个用户在本用例内只有一个活跃会话
        for (long uid : new long[]{U_VIEWER, U_FORCER, U_TARGET}) {
            sessionService.kickAllOfUser(TENANT, uid);
        }
        jdbcTemplate.update("""
                INSERT INTO sys_tenant (tenant_id, tenant_code, tenant_name, status, create_by, create_time, del_flag)
                VALUES (?, 'tenantA', '租户A', '0', 0, CURRENT_TIMESTAMP, '0')
                """, TENANT);
        tenantProvisioner.provision(TENANT, 1L);

        // 只读：monitor:session:list
        long viewerRole = insertRole("mon_viewer");
        grant(viewerRole, "monitor:session:list");
        insertUser(U_VIEWER, "u_viewer", viewerRole);

        // 可下线：monitor:session:list + monitor:session:forceLogout
        long forcerRole = insertRole("mon_forcer");
        grant(forcerRole, "monitor:session:list");
        grant(forcerRole, "monitor:session:forceLogout");
        insertUser(U_FORCER, "u_forcer", forcerRole);

        insertUser(U_TARGET, "u_target", null);

        sidViewer = session(U_VIEWER, "u_viewer");
        sidForcer = session(U_FORCER, "u_forcer");
        sidTarget = session(U_TARGET, "u_target");
    }

    @AfterEach
    void tearDown() {
        clean();
    }

    @Test
    @DisplayName("持 forceLogout 权限 → sessionKey 非空；不持 → sessionKey 为 null；两者 sessionId 均脱敏（D-15）")
    void sessionKeyDependsOnPermission() throws Exception {
        JsonNode withPerm = sessionList(sidForcer);
        JsonNode withoutPerm = sessionList(sidViewer);

        List<String> keysWithPerm = new ArrayList<>();
        withPerm.forEach(n -> keysWithPerm.add(n.path("sessionKey").isNull() ? null : n.path("sessionKey").asText()));
        assertThat(keysWithPerm).isNotEmpty();
        assertThat(keysWithPerm).allSatisfy(k -> assertThat(k).isNotNull());

        List<String> keysWithoutPerm = new ArrayList<>();
        withoutPerm.forEach(n -> keysWithoutPerm.add(n.path("sessionKey").isNull() ? null : n.path("sessionKey").asText()));
        assertThat(keysWithoutPerm).isNotEmpty();
        assertThat(keysWithoutPerm).allSatisfy(k -> assertThat(k).isNull());

        // 两条路径的 sessionId 都必须脱敏
        withPerm.forEach(n -> assertMasked(n.path("sessionId").asText()));
        withoutPerm.forEach(n -> assertMasked(n.path("sessionId").asText()));
    }

    @Test
    @DisplayName("会话列表含 username/loginIp/expireSeconds，且标记当前会话")
    void sessionListFields() throws Exception {
        JsonNode list = sessionList(sidForcer);
        assertThat(list.size()).isGreaterThanOrEqualTo(3);

        JsonNode self = null;
        for (JsonNode node : list) {
            if (node.path("current").asBoolean()) {
                self = node;
                break;
            }
        }
        assertThat(self).as("必须能识别出当前会话").isNotNull();
        assertThat(self.path("username").asText()).isEqualTo("u_forcer");
        assertThat(self.path("loginIp").asText()).isNotBlank();
        assertThat(self.path("expireSeconds").asLong()).isGreaterThan(0L);
    }

    @Test
    @DisplayName("强制下线他人会话 → 200，被下线会话立即 A0232")
    void forceLogoutOthers() throws Exception {
        String targetKey = findSessionKey(sidForcer, "u_target");
        assertThat(targetKey).isNotNull();

        mockMvc.perform(delete("/api/monitor/session/" + targetKey)
                        .header("Authorization", "Session " + sidForcer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("00000"))
                .andExpect(jsonPath("$.data.username").value("u_target"));

        mockMvc.perform(get("/api/auth/me").header("Authorization", "Session " + sidTarget))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("A0232"));
    }

    @Test
    @DisplayName("强制下线自己 → 409 A0202")
    void forceLogoutSelfRejected() throws Exception {
        String selfKey = findSessionKey(sidForcer, "u_forcer");
        assertThat(selfKey).isNotNull();
        mockMvc.perform(delete("/api/monitor/session/" + selfKey)
                        .header("Authorization", "Session " + sidForcer))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("A0202"));
    }

    @Test
    @DisplayName("跨租户强制下线 → 403 A0302")
    void forceLogoutCrossTenant() throws Exception {
        // 构造一个属于租户 2 的会话
        long tenantB = 2L;
        jdbcTemplate.update("""
                INSERT INTO sys_tenant (tenant_id, tenant_code, tenant_name, status, create_by, create_time, del_flag)
                VALUES (?, 'tenantB', '租户B', '0', 0, CURRENT_TIMESTAMP, '0')
                """, tenantB);
        SessionInfo other = SessionInfo.builder()
                .ownerTenantId(tenantB).currentTenantId(tenantB).userId(901L)
                .username("b_user").nickname("b_user").tenantCode("tenantB").tenantName("租户B")
                .loginIp("127.0.0.1").platformAdmin(false).build();
        sessionService.create(other, 1800, 5);

        mockMvc.perform(delete("/api/monitor/session/" + other.getSessionId())
                        .header("Authorization", "Session " + sidForcer))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("A0302"));

        jdbcTemplate.update("DELETE FROM sys_tenant WHERE tenant_id = ?", tenantB);
    }

    // ==================== 工具 ====================

    private void assertMasked(String sessionId) {
        assertThat(sessionId).as("sessionId 必须脱敏为 前8位+****").endsWith("****");
        assertThat(sessionId).hasSize(12);
        assertThat(sessionId).doesNotContain("-");
    }

    private JsonNode sessionList(String sid) throws Exception {
        MvcResult result = mockMvc.perform(get("/api/monitor/session/page?pageSize=50")
                        .header("Authorization", "Session " + sid))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("00000"))
                .andReturn();
        return objectMapper.readTree(result.getResponse()
                .getContentAsString(StandardCharsets.UTF_8)).path("data").path("list");
    }

    private String findSessionKey(String sid, String username) throws Exception {
        for (JsonNode node : sessionList(sid)) {
            if (username.equals(node.path("username").asText())) {
                return node.path("sessionKey").asText();
            }
        }
        return null;
    }

    private void clean() {
        jdbcTemplate.update("DELETE FROM sys_user_role WHERE tenant_id = ?", TENANT);
        jdbcTemplate.update("DELETE FROM sys_role_menu WHERE tenant_id = ?", TENANT);
        jdbcTemplate.update("DELETE FROM sys_role WHERE tenant_id = ?", TENANT);
        jdbcTemplate.update("DELETE FROM sys_user WHERE tenant_id = ?", TENANT);
        jdbcTemplate.update("DELETE FROM sys_menu WHERE tenant_id = ?", TENANT);
        jdbcTemplate.update("DELETE FROM sys_dept WHERE tenant_id = ?", TENANT);
        jdbcTemplate.update("DELETE FROM sys_tenant WHERE tenant_id = ?", TENANT);
        jdbcTemplate.update("DELETE FROM sys_tenant WHERE tenant_id = 2");
    }

    private void insertUser(long userId, String username, Long roleId) {
        jdbcTemplate.update("""
                INSERT INTO sys_user (user_id, tenant_id, dept_id, username, nickname, password, gender, status,
                                      create_by, create_time, del_flag)
                VALUES (?, ?, NULL, ?, ?, ?, '0', '0', 0, CURRENT_TIMESTAMP, '0')
                """, userId, TENANT, username, username, PWD_HASH);
        if (roleId != null) {
            jdbcTemplate.update("""
                    INSERT INTO sys_user_role (tenant_id, user_id, role_id, create_by, create_time, del_flag)
                    VALUES (?, ?, ?, 0, CURRENT_TIMESTAMP, '0')
                    """, TENANT, userId, roleId);
        }
    }

    private long insertRole(String roleKey) {
        jdbcTemplate.update("""
                INSERT INTO sys_role (tenant_id, role_name, role_key, role_sort, data_scope, status,
                                      create_by, create_time, del_flag)
                VALUES (?, ?, ?, 9, '5', '0', 0, CURRENT_TIMESTAMP, '0')
                """, TENANT, roleKey, roleKey);
        return jdbcTemplate.queryForObject(
                "SELECT role_id FROM sys_role WHERE tenant_id = ? AND role_key = ? AND del_flag = '0'",
                Long.class, TENANT, roleKey);
    }

    private void grant(long roleId, String perms) {
        Long menuId = jdbcTemplate.queryForObject(
                "SELECT menu_id FROM sys_menu WHERE tenant_id = ? AND perms = ? AND del_flag = '0'",
                Long.class, TENANT, perms);
        jdbcTemplate.update("""
                INSERT INTO sys_role_menu (tenant_id, role_id, menu_id, create_by, create_time, del_flag)
                VALUES (?, ?, ?, 0, CURRENT_TIMESTAMP, '0')
                """, TENANT, roleId, menuId);
    }

    private String session(long userId, String username) {
        SessionInfo session = SessionInfo.builder()
                .ownerTenantId(TENANT).currentTenantId(TENANT).userId(userId)
                .username(username).nickname(username).tenantCode("tenantA").tenantName("租户A")
                .loginIp("127.0.0.1").platformAdmin(false).build();
        sessionService.create(session, 1800, 20);
        return session.getSessionId();
    }
}
