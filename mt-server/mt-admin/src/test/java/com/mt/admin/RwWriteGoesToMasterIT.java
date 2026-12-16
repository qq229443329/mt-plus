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
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.Map;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * <b>BUG-008 回归测试：能力矩阵「故障态双向验证」（P-41）</b>。
 * <p>
 * 教训：BUG-006 只修了"读走从库"，随即把"写走主库"弄坏了 —— 写操作前的
 * 权限校验/数据范围解析/归属校验/唯一性校验都是 READ，会在置 WRITE 之前先打到从库，
 * 于是<b>从库一故障，所有写操作全部 503</b>。
 * <p>
 * 因此本类把<b>故障态下的读写双向</b>固化在<b>同一次运行</b>里验证：
 * <ul>
 *   <li>从库指向死端口（不可达）；</li>
 *   <li><b>读</b>接口 → {@code 503 A0110}（读确实走从库）；</li>
 *   <li><b>写</b>接口（POST/PUT/DELETE 各一）→ {@code 200}（写确实走主库，含写前预读）。</li>
 * </ul>
 * 只验一个方向，修好一个就会弄坏另一个。
 */
@SpringBootTest(properties = {
        "mt.datasource.rw.enabled=true",
        "spring.datasource.dynamic.datasource.slave.type=com.zaxxer.hikari.HikariDataSource",
        "spring.datasource.dynamic.datasource.slave.url=jdbc:mysql://127.0.0.1:3397/mtrbac?connectTimeout=800&socketTimeout=800&useSSL=false",
        "spring.datasource.dynamic.datasource.slave.username=root",
        "spring.datasource.dynamic.datasource.slave.password=dead",
        "spring.datasource.dynamic.datasource.slave.driver-class-name=com.mysql.cj.jdbc.Driver",
        "spring.datasource.dynamic.datasource.slave.hikari.maximum-pool-size=2",
        "spring.datasource.dynamic.datasource.slave.hikari.minimum-idle=0",
        "spring.datasource.dynamic.datasource.slave.hikari.connection-timeout=1200",
        "spring.datasource.dynamic.datasource.slave.hikari.initialization-fail-timeout=-1"
})

/**
 * 类型说明。
 *
 * @author shang
 */

@AutoConfigureMockMvc
@ActiveProfiles("mysql")
class RwWriteGoesToMasterIT {

    private static final long TENANT = 1L;
    private static final long U_ADMIN = 1101L;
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
        sid = session();
        permissionService.invalidate(TENANT, List.of(U_ADMIN));
    }

    @AfterEach
    void tearDown() {
        clean();
    }

    // ==================== 故障态：读 503 + 写 200（同一次运行）====================

    @Test
    @DisplayName("从库不可达：读接口 503 A0110（读确实走从库）")
    void readGoesToSlaveAndFails() throws Exception {
        mockMvc.perform(get("/api/system/user/page").header("Authorization", "Session " + sid))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("A0110"));
    }

    @Test
    @DisplayName("从库不可达：POST 写 → 200（含写前唯一性预读，全部走主库）")
    void postWriteGoesToMaster() throws Exception {
        mockMvc.perform(post("/api/system/user")
                        .header("Authorization", "Session " + sid)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "username", "rw_new01", "nickname", "写路径用户",
                                "password", "Passw0rd1"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("00000"));
        // 写确实落库（主库）
        long count = jdbcTemplate.queryForObject(
                "SELECT COUNT(1) FROM sys_user WHERE tenant_id=? AND username='rw_new01'",
                Long.class, TENANT);
        org.assertj.core.api.Assertions.assertThat(count).isEqualTo(1L);
    }

    @Test
    @DisplayName("从库不可达：PUT 写 → 200（启停用户，含启停前的存在性预读）")
    void putWriteGoesToMaster() throws Exception {
        insertUser(1103L, "rw_put01");
        mockMvc.perform(put("/api/system/user/status")
                        .header("Authorization", "Session " + sid)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("userId", 1103L, "status", "1"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("00000"));
        org.assertj.core.api.Assertions.assertThat(jdbcTemplate.queryForObject(
                "SELECT status FROM sys_user WHERE user_id = 1103", String.class)).isEqualTo("1");
    }

    @Test
    @DisplayName("从库不可达：DELETE 写 → 200（先查后删的预读也走主库）")
    void deleteWriteGoesToMaster() throws Exception {
        insertUser(1104L, "rw_del01");
        // 删除前置条件：必须先停用（否则 A0202"请先停用该用户"）
        jdbcTemplate.update("UPDATE sys_user SET status = '1' WHERE user_id = 1104");
        mockMvc.perform(delete("/api/system/user/1104")
                        .header("Authorization", "Session " + sid))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("00000"));
        String delFlag = jdbcTemplate.queryForObject(
                "SELECT del_flag FROM sys_user WHERE user_id = 1104", String.class);
        org.assertj.core.api.Assertions.assertThat(delFlag).isEqualTo("2");
    }

    @Test
    @DisplayName("从库不可达：应用仍正常启动，无需登录的接口 200")
    void appStillServes() throws Exception {
        mockMvc.perform(get("/api/auth/captcha"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("00000"));
    }

    // ==================== 工具 ====================

    private void clean() {
        jdbcTemplate.update("DELETE FROM sys_user_role WHERE tenant_id = ?", TENANT);
        jdbcTemplate.update("DELETE FROM sys_role_menu WHERE tenant_id = ?", TENANT);
        jdbcTemplate.update("DELETE FROM sys_role WHERE tenant_id = ?", TENANT);
        jdbcTemplate.update("DELETE FROM sys_user WHERE tenant_id = ?", TENANT);
        jdbcTemplate.update("DELETE FROM sys_menu WHERE tenant_id = ?", TENANT);
        jdbcTemplate.update("DELETE FROM sys_dept WHERE tenant_id = ?", TENANT);
        jdbcTemplate.update("DELETE FROM sys_tenant WHERE tenant_id = ?", TENANT);
    }

    private void insertUser(long userId, String username) {
        jdbcTemplate.update("""
                INSERT INTO sys_user (user_id, tenant_id, dept_id, username, nickname, password, gender, status,
                                      create_by, create_time, del_flag)
                VALUES (?, ?, NULL, ?, ?, ?, '0', '0', 0, CURRENT_TIMESTAMP, '0')
                """, userId, TENANT, username, username, PWD_HASH);
    }

    private String session() {        SessionInfo session = SessionInfo.builder()
                .ownerTenantId(TENANT).currentTenantId(TENANT).userId(U_ADMIN)
                .username("a_admin").nickname("租户A管理员").tenantCode("tenantA").tenantName("租户A")
                .loginIp("127.0.0.1").platformAdmin(false).build();
        sessionService.create(session, 1800, 20);
        return session.getSessionId();
    }
}
