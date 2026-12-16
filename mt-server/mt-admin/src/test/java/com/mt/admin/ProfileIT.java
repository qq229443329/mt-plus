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
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * <b> 回归测试</b>：个人中心 P1/P2/。
 * <p>
 * 9 条用例覆盖：查询、改资料、不可改字段、改密成功（其它会话失效 / 当前会话仍有效）
 * 旧密码错、密码不合规、两次不一致、新旧相同、无权限码。
 *
 * @author shang
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("mysql")
class ProfileIT {

    private static final long TENANT = 1L;
    private static final long U_ME = 1001L;
    private static final long U_NO_PERM = 1002L;
    /** 明文 admin123 的 BCrypt 摘要 */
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
    private String sidOther;
    private String sidNoPerm;

    @BeforeEach
    void prepare() {
        clean();
        jdbcTemplate.update("""
                INSERT INTO sys_tenant (tenant_id, tenant_code, tenant_name, status, create_by, create_time, del_flag)
                VALUES (?, 'tenantA', '租户A', '0', 0, CURRENT_TIMESTAMP, '0')
                """, TENANT);
        tenantProvisioner.provision(TENANT, 1L);
        long tenantAdminRole = jdbcTemplate.queryForObject(
                "SELECT role_id FROM sys_role WHERE tenant_id=? AND role_key='tenant_admin' AND del_flag='0'",
                Long.class, TENANT);
        long deptId = insertDept();
        insertUser(U_ME, deptId, "a_me", tenantAdminRole);
        // 无 profile 权限的角色
        long onlyUserList = insertRole("only_user_list");
        grant(onlyUserList, "system:user:list");
        insertUser(U_NO_PERM, deptId, "a_noperm", onlyUserList);

        sid = session(U_ME, "a_me", deptId);
        sidOther = session(U_ME, "a_me", deptId);
        sidNoPerm = session(U_NO_PERM, "a_noperm", deptId);
        permissionService.invalidate(TENANT, List.of(U_ME, U_NO_PERM));
    }

    @AfterEach
    void tearDown() {
        clean();
    }

    // ==================== 1. P1 查询 ====================

    @Test
    @DisplayName("P1 查询本人资料：200 + username 正确 + roleNames 非空 + deptName 正确")
    void profileQuery() throws Exception {
        MvcResult result = mockMvc.perform(get("/api/profile").header("Authorization", "Session " + sid))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("00000"))
                .andExpect(jsonPath("$.data.userId").value(U_ME))
                .andExpect(jsonPath("$.data.username").value("a_me"))
                .andExpect(jsonPath("$.data.tenantCode").value("tenantA"))
                .andExpect(jsonPath("$.data.deptName").value("总部"))
                .andExpect(jsonPath("$.data.loginIp").isNotEmpty())
                .andReturn();
        JsonNode roleNames = objectMapper.readTree(result.getResponse()
                .getContentAsString(StandardCharsets.UTF_8)).path("data").path("roleNames");
        assertThat(roleNames.isArray()).isTrue();
        assertThat(roleNames.size()).isGreaterThan(0);
    }

    // ==================== 2. P2 改资料 ====================

    @Test
    @DisplayName("P2 修改昵称：200 + DB 已变更")
    void updateNickname() throws Exception {
        mockMvc.perform(put("/api/profile").header("Authorization", "Session " + sid)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "nickname", "新昵称A", "phone", "13800001111", "gender", "1"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("00000"));
        Map<String, Object> row = jdbcTemplate.queryForMap(
                "SELECT nickname, phone, gender FROM sys_user WHERE user_id = ?", U_ME);
        assertThat(String.valueOf(row.get("nickname"))).isEqualTo("新昵称A");
        assertThat(String.valueOf(row.get("phone"))).isEqualTo("13800001111");
    }

    // ==================== 2b. P2 更新语义：null=不改，空串=清空（Lead 裁决）====================

    @Test
    @DisplayName("P2 只传 nickname → 200，且 phone/email/avatar 保持原值（不误清头像）")
    void onlyNicknamePreservesOthers() throws Exception {
        mockMvc.perform(put("/api/profile").header("Authorization", "Session " + sid)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nickname\":\"只改昵称\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("00000"));
        Map<String, Object> row = jdbcTemplate.queryForMap(
                "SELECT nickname, phone, email, avatar FROM sys_user WHERE user_id = ?", U_ME);
        assertThat(String.valueOf(row.get("nickname"))).isEqualTo("只改昵称");
        assertThat(row.get("phone")).isEqualTo("13900000000");
        assertThat(row.get("email")).isEqualTo("orig@example.com");
        assertThat(row.get("avatar")).isEqualTo("/orig.png");
    }

    @Test
    @DisplayName("P2 显式传 avatar=null → 200，avatar 保持原值")
    void explicitNullAvatarPreserved() throws Exception {
        mockMvc.perform(put("/api/profile").header("Authorization", "Session " + sid)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nickname\":\"空头像\",\"avatar\":null}"))
                .andExpect(status().isOk());
        assertThat(jdbcTemplate.queryForObject(
                "SELECT avatar FROM sys_user WHERE user_id = ?", String.class, U_ME))
                .isEqualTo("/orig.png");
    }

    @Test
    @DisplayName("P2 传 phone=\"\" → 200，phone 被清空为 NULL")
    void blankPhoneClears() throws Exception {
        mockMvc.perform(put("/api/profile").header("Authorization", "Session " + sid)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nickname\":\"清手机号\",\"phone\":\"\"}"))
                .andExpect(status().isOk());
        assertThat(jdbcTemplate.queryForObject(
                "SELECT phone FROM sys_user WHERE user_id = ?", String.class, U_ME)).isNull();
        // 其它字段仍未被动过
        assertThat(jdbcTemplate.queryForObject(
                "SELECT avatar FROM sys_user WHERE user_id = ?", String.class, U_ME))
                .isEqualTo("/orig.png");
    }

    @Test
    @DisplayName("P2 gender=\"\" → A0200（性别不允许清空）")
    void blankGenderRejected() throws Exception {
        mockMvc.perform(put("/api/profile").header("Authorization", "Session " + sid)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nickname\":\"清性别\",\"gender\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("A0200"));
    }

    // ==================== 3. P2 不可改字段 ====================

    @Test
    @DisplayName("P2 带 username → A0205；带 roleIds → A0205")
    void updateForbiddenFields() throws Exception {
        mockMvc.perform(put("/api/profile").header("Authorization", "Session " + sid)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "nickname", "改名", "username", "hacker"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("A0205"));

        mockMvc.perform(put("/api/profile").header("Authorization", "Session " + sid)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "nickname", "改名", "roleIds", List.of(1)))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("A0205"));
    }

    // ==================== 4. P3 改密成功 ====================

    @Test
    @DisplayName("P3 改密成功：200 + 其它会话失效 A0230 + 当前会话仍有效")
    void changePasswordKicksOthers() throws Exception {
        // 改密前两个会话都有效
        mockMvc.perform(get("/api/profile").header("Authorization", "Session " + sid))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/profile").header("Authorization", "Session " + sidOther))
                .andExpect(status().isOk());

        mockMvc.perform(put("/api/profile/password").header("Authorization", "Session " + sid)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "oldPassword", "admin123",
                                "newPassword", "NewPass1234",
                                "confirmPassword", "NewPass1234"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("00000"));

        // 其它会话失效（F-16 规则 3）
        mockMvc.perform(get("/api/profile").header("Authorization", "Session " + sidOther))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("A0230"));
        // 当前会话仍有效
        mockMvc.perform(get("/api/profile").header("Authorization", "Session " + sid))
                .andExpect(status().isOk());
        // 新密码可登录（DB 已更新）
        assertThat(passwordChanged()).isTrue();
    }

    // ==================== 5~8. P3 各类校验 ====================

    @Test
    @DisplayName("P3 旧密码错 → A0401")
    void wrongOldPassword() throws Exception {
        mockMvc.perform(put("/api/profile/password").header("Authorization", "Session " + sid)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "oldPassword", "wrongOld1",
                                "newPassword", "NewPass1234",
                                "confirmPassword", "NewPass1234"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("A0401"));
    }

    @Test
    @DisplayName("P3 新密码不合规（纯字母/过短）→ A0400")
    void weakNewPassword() throws Exception {
        mockMvc.perform(put("/api/profile/password").header("Authorization", "Session " + sid)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "oldPassword", "admin123",
                                "newPassword", "abcdefgh",
                                "confirmPassword", "abcdefgh"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("A0400"));
    }

    @Test
    @DisplayName("P3 两次输入不一致 → A0200（msg 含指定文案）")
    void confirmMismatch() throws Exception {
        mockMvc.perform(put("/api/profile/password").header("Authorization", "Session " + sid)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "oldPassword", "admin123",
                                "newPassword", "NewPass1234",
                                "confirmPassword", "NewPass5678"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("A0200"))
                .andExpect(jsonPath("$.msg").value(org.hamcrest.Matchers.containsString("两次输入的密码不一致")));
    }

    @Test
    @DisplayName("P3 新旧密码相同 → A0402")
    void sameAsOld() throws Exception {
        mockMvc.perform(put("/api/profile/password").header("Authorization", "Session " + sid)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "oldPassword", "admin123",
                                "newPassword", "admin123",
                                "confirmPassword", "admin123"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("A0402"));
    }

    // ==================== 9. 权限码 ====================

    @Test
    @DisplayName("P1/P2 无对应权限码 → A0301")
    void noPermissionRejected() throws Exception {
        mockMvc.perform(get("/api/profile").header("Authorization", "Session " + sidNoPerm))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("A0301"));
        mockMvc.perform(put("/api/profile").header("Authorization", "Session " + sidNoPerm)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("nickname", "改名"))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("A0301"));
        // P3 无权限码：任何有效会话可访问（此用户能走到业务校验而不是被权限拦）
        mockMvc.perform(put("/api/profile/password").header("Authorization", "Session " + sidNoPerm)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "oldPassword", "admin123",
                                "newPassword", "NewPass1234",
                                "confirmPassword", "NewPass1234"))))
                .andExpect(status().isOk());
    }

    // ==================== 工具 ====================

    private boolean passwordChanged() {
        String hash = jdbcTemplate.queryForObject(
                "SELECT password FROM sys_user WHERE user_id = ?", String.class, U_ME);
        return hash != null && !hash.equals(PWD_HASH);
    }

    private long insertDept() {
        jdbcTemplate.update("""
                INSERT INTO sys_dept (tenant_id, parent_id, ancestors, dept_name, order_num, status,
                                      create_by, create_time, del_flag)
                VALUES (?, 0, '0', '总部', 1, '0', 0, CURRENT_TIMESTAMP, '0')
                """, TENANT);
        return jdbcTemplate.queryForObject(
                "SELECT dept_id FROM sys_dept WHERE tenant_id=? AND dept_name='总部'", Long.class, TENANT);
    }

    private void insertUser(long userId, long deptId, String username, long roleId) {
        jdbcTemplate.update("""
                INSERT INTO sys_user (user_id, tenant_id, dept_id, username, nickname, password, gender, status,
                                      create_by, create_time, del_flag)
                VALUES (?, ?, ?, ?, ?, ?, '0', '0', 0, CURRENT_TIMESTAMP, '0')
                """, userId, TENANT, deptId, username, username, PWD_HASH);
        jdbcTemplate.update("UPDATE sys_user SET phone = '13900000000', email = 'orig@example.com', avatar = '/orig.png' WHERE user_id = ?", userId);
        jdbcTemplate.update("""
                INSERT INTO sys_user_role (tenant_id, user_id, role_id, create_by, create_time, del_flag)
                VALUES (?, ?, ?, 0, CURRENT_TIMESTAMP, '0')
                """, TENANT, userId, roleId);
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

    private String session(long userId, String username, Long deptId) {
        SessionInfo session = SessionInfo.builder()
                .ownerTenantId(TENANT).currentTenantId(TENANT).userId(userId)
                .username(username).nickname(username).tenantCode("tenantA").tenantName("租户A")
                .deptId(deptId).loginIp("127.0.0.1").platformAdmin(false).build();
        sessionService.create(session, 1800, 20);
        return session.getSessionId();
    }
}
