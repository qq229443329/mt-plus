package com.mt.admin;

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

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 平台菜单模板同步到租户副本（存量租户补齐新菜单）。
 *
 * @author shang
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("mysql")
class TenantMenuSyncIT {

    private static final long TENANT_A = 1L;

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private SessionService sessionService;
    @Autowired
    private TenantProvisioner tenantProvisioner;

    private String platformSid;

    @BeforeEach
    void prepare() {
        clean();
        jdbcTemplate.update("""
                INSERT INTO sys_tenant (tenant_id, tenant_code, tenant_name, status, create_by, create_time, del_flag)
                VALUES (?, 'tenantA', '租户A', '0', 0, CURRENT_TIMESTAMP, '0')
                """, TENANT_A);
        tenantProvisioner.provision(TENANT_A, 1L);
        platformSid = session(0L, 1L, "admin", true);
    }

    @AfterEach
    void tearDown() {
        clean();
    }

    @Test
    @DisplayName("删除租户副本中的「系统设置」菜单后，同步可补齐且菜单总数恢复为 50")
    void syncRestoresMissingTemplateMenus() throws Exception {
        Integer before = menuCount(TENANT_A);
        assertThat(before).isEqualTo(50);

        java.util.List<Long> settingsIds = jdbcTemplate.queryForList(
                "SELECT menu_id FROM sys_menu WHERE tenant_id=? AND perms IN ('system:settings:list', 'system:settings:edit') AND del_flag='0'",
                Long.class, TENANT_A);
        for (Long menuId : settingsIds) {
            jdbcTemplate.update("DELETE FROM sys_role_menu WHERE tenant_id=? AND menu_id=?", TENANT_A, menuId);
            jdbcTemplate.update("DELETE FROM sys_menu WHERE tenant_id=? AND menu_id=?", TENANT_A, menuId);
        }
        assertThat(menuCount(TENANT_A)).isEqualTo(48);

        mockMvc.perform(get("/api/system/tenant/" + TENANT_A + "/menu-sync/preview")
                        .header("Authorization", "Session " + platformSid))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("00000"))
                .andExpect(jsonPath("$.data.summary.missingCount").value(2));

        String body = """
                {"templateMenuIds":[1640,1641],"applyTemplateUpdates":false,"syncRoleGrants":true}
                """;
        mockMvc.perform(post("/api/system/tenant/" + TENANT_A + "/menu-sync")
                        .header("Authorization", "Session " + platformSid)
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("00000"))
                .andExpect(jsonPath("$.data.menusInserted").value(2))
                .andExpect(jsonPath("$.data.grantsAdded").value(2));

        assertThat(menuCount(TENANT_A)).isEqualTo(50);
    }

    @Test
    @DisplayName("平台租户不可同步 → 403 A0305")
    void platformTenantRejected() throws Exception {
        mockMvc.perform(get("/api/system/tenant/0/menu-sync/preview")
                        .header("Authorization", "Session " + platformSid))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("A0305"));
    }

    private Integer menuCount(long tenantId) {
        return jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM sys_menu WHERE tenant_id=? AND del_flag='0'", Integer.class, tenantId);
    }

    private void clean() {
        jdbcTemplate.update("DELETE FROM sys_role_menu WHERE tenant_id = ?", TENANT_A);
        jdbcTemplate.update("DELETE FROM sys_role WHERE tenant_id = ?", TENANT_A);
        jdbcTemplate.update("DELETE FROM sys_menu WHERE tenant_id = ?", TENANT_A);
        jdbcTemplate.update("DELETE FROM sys_dept WHERE tenant_id = ?", TENANT_A);
        jdbcTemplate.update("DELETE FROM sys_tenant WHERE tenant_id = ?", TENANT_A);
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