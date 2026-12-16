package com.mt.admin;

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

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * <b> 回归测试</b>：`@AllowTenantIdInBody` 语义清单。
 * <p>
 * 目标：证明"目标型 tenantId"放行（T5/T6）、"归属型 tenantId"仍被拒（U3/U4/X3/X4）
 * 且嵌套结构不受影响 —— 防止"为了修 把防篡改整体放开"。
 *
 * @author shang
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("mysql")
class TenantManageIT {

    private static final long TENANT_A = 1L;
    private static final long U_ADMIN_A = 801L;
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

    private String platformSid;
    private String tenantAdminSid;

    @BeforeEach
    void prepare() {
        clean();
        jdbcTemplate.update("""
                INSERT INTO sys_tenant (tenant_id, tenant_code, tenant_name, status, create_by, create_time, del_flag)
                VALUES (?, 'tenantA', '租户A', '0', 0, CURRENT_TIMESTAMP, '0')
                """, TENANT_A);
        tenantProvisioner.provision(TENANT_A, 1L);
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

        platformSid = session(0L, 1L, "admin", true);
        tenantAdminSid = session(TENANT_A, U_ADMIN_A, "u_admin", false);
    }

    @AfterEach
    void tearDown() {
        clean();
    }

    // ==================== 1. T6 启停（体含 tenantId = 目标资源）====================

    @Test
    @DisplayName("T6 停用租户：体含 tenantId 放行，DB status 已变更（AC-03-1）")
    void tenantStatusAccepted() throws Exception {
        mockMvc.perform(put("/api/system/tenant/status")
                        .header("Authorization", "Session " + platformSid)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("tenantId", TENANT_A, "status", "1"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("00000"));
        assertThat(tenantStatus(TENANT_A)).isEqualTo("1");

        // 再次停用 → A0202（幂等边界，AC-03-2）
        mockMvc.perform(put("/api/system/tenant/status")
                        .header("Authorization", "Session " + platformSid)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("tenantId", TENANT_A, "status", "1"))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("A0202"));

        // 平台租户不可停用 → A0305（AC-03-3）
        mockMvc.perform(put("/api/system/tenant/status")
                        .header("Authorization", "Session " + platformSid)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("tenantId", 0, "status", "1"))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("A0305"));
    }

    // ==================== 2. T5 编辑（体含 tenantId = 目标资源）====================

    @Test
    @DisplayName("T5 编辑租户：体含 tenantId 放行，DB 字段已变更（AC-F03-1）")
    void tenantUpdateAccepted() throws Exception {
        mockMvc.perform(put("/api/system/tenant")
                        .header("Authorization", "Session " + platformSid)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "tenantId", TENANT_A, "tenantName", "租户A2",
                                "contactPhone", "13800000001"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("00000"));
        assertThat(jdbcTemplate.queryForObject(
                "SELECT tenant_name FROM sys_tenant WHERE tenant_id = ?", String.class, TENANT_A))
                .isEqualTo("租户A2");

        // tenantCode 不可改 → A0205（AC-F03-2）
        mockMvc.perform(put("/api/system/tenant")
                        .header("Authorization", "Session " + platformSid)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "tenantId", TENANT_A, "tenantName", "租户A2", "tenantCode", "tenantZ"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("A0205"));
    }

    // ==================== 3. 启用→停用→删除 全链路 ====================

    @Test
    @DisplayName("启用→停用→删除 全链路：删除成功且 del_flag=2（AC-04-1）")
    void tenantLifecycleToDelete() throws Exception {
        // 先停用
        mockMvc.perform(put("/api/system/tenant/status")
                        .header("Authorization", "Session " + platformSid)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("tenantId", TENANT_A, "status", "1"))))
                .andExpect(status().isOk());
        // 清掉该租户用户（删除前置条件）
        jdbcTemplate.update("DELETE FROM sys_user_role WHERE tenant_id = ?", TENANT_A);
        jdbcTemplate.update("DELETE FROM sys_user WHERE tenant_id = ?", TENANT_A);
        // 删除
        mockMvc.perform(delete("/api/system/tenant/" + TENANT_A)
                        .header("Authorization", "Session " + platformSid))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("00000"));
        assertThat(jdbcTemplate.queryForObject(
                "SELECT del_flag FROM sys_tenant WHERE tenant_id = ?", String.class, TENANT_A))
                .isEqualTo("2");
    }

    @Test
    @DisplayName("未停用即删除 → 409 A0202（AC-04-2）")
    void deleteWithoutDisableRejected() throws Exception {
        mockMvc.perform(delete("/api/system/tenant/" + TENANT_A)
                        .header("Authorization", "Session " + platformSid))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("A0202"));
        assertThat(jdbcTemplate.queryForObject(
                "SELECT del_flag FROM sys_tenant WHERE tenant_id = ?", String.class, TENANT_A))
                .isEqualTo("0");
    }

    // ==================== 4. 归属型 tenantId 仍必须被拒 ====================

    @Test
    @DisplayName("U3 新增用户体含 tenantId → 400 A0220（防篡改未被整体放开）")
    void createUserWithTenantIdRejected() throws Exception {
        long before = jdbcTemplate.queryForObject(
                "SELECT COUNT(1) FROM sys_user WHERE tenant_id = ?", Long.class, TENANT_A);
        mockMvc.perform(post("/api/system/user")
                        .header("Authorization", "Session " + tenantAdminSid)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "username", "bug004_a", "nickname", "越权新增", "password", "Passw0rd1",
                                "tenantId", 2))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("A0220"));
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(1) FROM sys_user WHERE tenant_id = ?", Long.class, TENANT_A))
                .isEqualTo(before);
    }

    @Test
    @DisplayName("U4 编辑用户体含 tenantId → 400 A0220")
    void updateUserWithTenantIdRejected() throws Exception {
        mockMvc.perform(put("/api/system/user")
                        .header("Authorization", "Session " + tenantAdminSid)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "userId", U_ADMIN_A, "nickname", "改名", "tenantId", 2))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("A0220"));
    }

    @Test
    @DisplayName("X3 新增商品体含 tenantId → 400 A0220（demo 库未配置也先被拦）")
    void createProductWithTenantIdRejected() throws Exception {
        mockMvc.perform(post("/api/demo/product")
                        .header("Authorization", "Session " + tenantAdminSid)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "productCode", "BUG004", "productName", "越权商品",
                                "price", 1.0, "stock", 1, "tenantId", 2))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("A0220"));
    }

    @Test
    @DisplayName("嵌套结构 {a:{tenantId:9}} 不参与判定（只校验顶层）")
    void nestedTenantIdIgnored() throws Exception {
        // 顶层无 tenantId → 放行到业务层（因字段不存在被忽略，最终 200 或业务校验码，但不是 A0220）
        mockMvc.perform(put("/api/system/tenant/status")
                        .header("Authorization", "Session " + platformSid)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tenantId\":1,\"status\":\"1\",\"ext\":{\"tenantId\":9}}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("00000"));
        assertThat(tenantStatus(TENANT_A)).isEqualTo("1");
    }

    // ==================== 工具 ====================

    private String tenantStatus(long tenantId) {
        return jdbcTemplate.queryForObject(
                "SELECT status FROM sys_tenant WHERE tenant_id = ?", String.class, tenantId);
    }

    private void clean() {
        jdbcTemplate.update("DELETE FROM sys_user_role WHERE tenant_id = ?", TENANT_A);
        jdbcTemplate.update("DELETE FROM sys_role_menu WHERE tenant_id = ?", TENANT_A);
        jdbcTemplate.update("DELETE FROM sys_role WHERE tenant_id = ?", TENANT_A);
        jdbcTemplate.update("DELETE FROM sys_user WHERE tenant_id = ?", TENANT_A);
        jdbcTemplate.update("DELETE FROM sys_menu WHERE tenant_id = ?", TENANT_A);
        jdbcTemplate.update("DELETE FROM sys_dept WHERE tenant_id = ?", TENANT_A);
        jdbcTemplate.update("DELETE FROM sys_tenant WHERE tenant_id = ?", TENANT_A);
        jdbcTemplate.update("DELETE FROM sys_tenant WHERE tenant_id = 2");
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
