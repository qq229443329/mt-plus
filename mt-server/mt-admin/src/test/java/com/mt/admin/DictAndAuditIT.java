package com.mt.admin;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.mt.framework.cache.CacheStore;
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
import java.time.Duration;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 字典+ 审计日志集成测试。
 *
 * @author shang
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("mysql")
class DictAndAuditIT {

    private static final long TENANT = 1L;
    private static final long U_ADMIN = 601L;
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
    private CacheStore cacheStore;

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
                "SELECT role_id FROM sys_role WHERE tenant_id = ? AND role_key = 'tenant_admin' AND del_flag = '0'",
                Long.class, TENANT);
        jdbcTemplate.update("""
                INSERT INTO sys_user (user_id, tenant_id, dept_id, username, nickname, password, gender, status,
                                      create_by, create_time, del_flag)
                VALUES (?, ?, NULL, 'u_admin', '管理员', ?, '0', '0', 0, CURRENT_TIMESTAMP, '0')
                """, U_ADMIN, TENANT, PWD_HASH);
        jdbcTemplate.update("""
                INSERT INTO sys_user_role (tenant_id, user_id, role_id, create_by, create_time, del_flag)
                VALUES (?, ?, ?, 0, CURRENT_TIMESTAMP, '0')
                """, TENANT, U_ADMIN, roleId);
        sid = session();
    }

    @AfterEach
    void tearDown() {
        clean();
    }

    // ==================== 字典（F-64）====================
    @Test
    @DisplayName("字典类型 + 字典项 CRUD，C5 下拉只返回启用项，C9 分页含停用项")
    void dictCrudAndQueries() throws Exception {
        mockMvc.perform(post("/api/system/dict/type").header("Authorization", "Session " + sid)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"dictType\":\"user_gender\",\"dictName\":\"用户性别\",\"status\":\"0\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.code").value("00000"));

        for (String[] item : new String[][]{{"男", "1"}, {"女", "2"}}) {
            mockMvc.perform(post("/api/system/dict/data").header("Authorization", "Session " + sid)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of(
                                    "dictType", "user_gender", "dictLabel", item[0], "dictValue", item[1],
                                    "sort", Integer.parseInt(item[1]), "status", "0"))))
                    .andExpect(status().isOk());
        }
        // 停用一个项
        long stoppedId = jdbcTemplate.queryForObject(
                "SELECT dict_data_id FROM sys_dict_data WHERE dict_type = 'user_gender' AND dict_value = '2'",
                Long.class);
        jdbcTemplate.update("UPDATE sys_dict_data SET status = '1' WHERE dict_data_id = ?", stoppedId);

        // C5 下拉：只 1 项（启用）
        MvcResult list = mockMvc.perform(get("/api/system/dict/data/list?dictType=user_gender")
                        .header("Authorization", "Session " + sid))
                .andExpect(status().isOk()).andReturn();
        assertThat(objectMapper.readTree(list.getResponse().getContentAsString(StandardCharsets.UTF_8))
                .path("data").size()).isEqualTo(1);

        // C9 分页（不传 status）：2 项（含停用）——v1.3 新增端点
        MvcResult page = mockMvc.perform(get("/api/system/dict/data/page?dictType=user_gender&pageSize=10")
                        .header("Authorization", "Session " + sid))
                .andExpect(status().isOk()).andExpect(jsonPath("$.code").value("00000")).andReturn();
        JsonNode data = objectMapper.readTree(page.getResponse().getContentAsString(StandardCharsets.UTF_8))
                .path("data");
        assertThat(data.path("total").asInt()).isEqualTo(2);
        assertThat(data.path("list").get(0).has("tenantId")).isTrue();
    }

    @Test
    @DisplayName("字典类型删除守卫：仍有字典项 → A0204")
    void deleteTypeWithItemsRejected() throws Exception {
        mockMvc.perform(post("/api/system/dict/type").header("Authorization", "Session " + sid)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"dictType\":\"biz_status\",\"dictName\":\"业务状态\",\"status\":\"0\"}"))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/system/dict/data").header("Authorization", "Session " + sid)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"dictType\":\"biz_status\",\"dictLabel\":\"启用\",\"dictValue\":\"0\",\"sort\":1,\"status\":\"0\"}"))
                .andExpect(status().isOk());
        long typeId = jdbcTemplate.queryForObject(
                "SELECT dict_type_id FROM sys_dict_type WHERE dict_type = 'biz_status'", Long.class);
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .delete("/api/system/dict/type/" + typeId).header("Authorization", "Session " + sid))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("A0204"));
    }

    // ==================== 操作日志（F-51）====================
    @Test
    @DisplayName("新增用户 → 异步落操作日志，密码脱敏为 ***（AC-33-1、AC-33-2）")
    void operLogWrittenAndMasked() throws Exception {
        long before = jdbcTemplate.queryForObject("SELECT COUNT(1) FROM sys_oper_log", Long.class);

        mockMvc.perform(post("/api/system/user").header("Authorization", "Session " + sid)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"a_new01\",\"nickname\":\"新用户\",\"password\":\"Passw0rd9\"}"))
                .andExpect(status().isOk());

        await().atMost(Duration.ofSeconds(5)).untilAsserted(() ->
                assertThat(jdbcTemplate.queryForObject("SELECT COUNT(1) FROM sys_oper_log", Long.class))
                        .isGreaterThan(before));

        Map<String, Object> row = jdbcTemplate.queryForMap(
                "SELECT title, business_type, oper_name, status, cost_time, oper_param, tenant_id "
                        + "FROM sys_oper_log ORDER BY oper_id DESC LIMIT 1");
        assertThat(String.valueOf(row.get("title"))).isEqualTo("用户管理");
        assertThat(String.valueOf(row.get("business_type"))).isEqualTo("1");
        assertThat(String.valueOf(row.get("oper_name"))).isEqualTo("u_admin");
        assertThat(String.valueOf(row.get("status"))).isEqualTo("0");
        assertThat(String.valueOf(row.get("tenant_id"))).isEqualTo(String.valueOf(TENANT));
        String param = String.valueOf(row.get("oper_param"));
        assertThat(param).contains("***");
        assertThat(param).doesNotContain("Passw0rd9");
    }

    // ==================== 登录日志（F-50）====================
    @Test
    @DisplayName("登录成功/失败都写登录日志，失败 msg 含错误码（AC-32-1、AC-32-2）")
    void loginLogWritten() throws Exception {
        long before = jdbcTemplate.queryForObject("SELECT COUNT(1) FROM sys_login_log", Long.class);

        // 成功：从缓存取验证码明文
        MvcResult captcha = mockMvc.perform(get("/api/auth/captcha")).andExpect(status().isOk()).andReturn();
        String key = objectMapper.readTree(captcha.getResponse().getContentAsString(StandardCharsets.UTF_8))
                .path("data").path("captchaKey").asText();
        String code = cacheStore.get("mt:captcha:" + key);
        mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "tenantCode", "tenantA", "username", "u_admin", "password", "admin123",
                                "captchaKey", key, "captchaCode", code))))
                .andExpect(status().isOk());

        // 失败：密码错误
        MvcResult captcha2 = mockMvc.perform(get("/api/auth/captcha")).andExpect(status().isOk()).andReturn();
        String key2 = objectMapper.readTree(captcha2.getResponse().getContentAsString(StandardCharsets.UTF_8))
                .path("data").path("captchaKey").asText();
        String code2 = cacheStore.get("mt:captcha:" + key2);
        mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "tenantCode", "tenantA", "username", "u_admin", "password", "wrongPass1",
                                "captchaKey", key2, "captchaCode", code2))))
                .andExpect(status().isBadRequest());

        await().atMost(Duration.ofSeconds(5)).untilAsserted(() ->
                assertThat(jdbcTemplate.queryForObject("SELECT COUNT(1) FROM sys_login_log", Long.class))
                        .isGreaterThanOrEqualTo(before + 2));

        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT status, msg, ipaddr, browser, os, tenant_id FROM sys_login_log "
                        + "ORDER BY info_id DESC LIMIT 2");
        boolean hasSuccess = rows.stream().anyMatch(r -> "0".equals(String.valueOf(r.get("status"))));
        boolean hasFailure = rows.stream().anyMatch(r -> "1".equals(String.valueOf(r.get("status")))
                && String.valueOf(r.get("msg")).contains("A0233"));
        assertThat(hasSuccess).isTrue();
        assertThat(hasFailure).isTrue();
        assertThat(String.valueOf(rows.get(0).get("ipaddr"))).isNotBlank();
        assertThat(String.valueOf(rows.get(0).get("browser"))).isNotBlank();
    }

    // ==================== 工具 ====================
    private void clean() {
        jdbcTemplate.update("DELETE FROM sys_user_role WHERE tenant_id = ?", TENANT);
        jdbcTemplate.update("DELETE FROM sys_role_menu WHERE tenant_id = ?", TENANT);
        jdbcTemplate.update("DELETE FROM sys_role WHERE tenant_id = ?", TENANT);
        jdbcTemplate.update("DELETE FROM sys_user WHERE tenant_id = ?", TENANT);
        jdbcTemplate.update("DELETE FROM sys_dict_data WHERE tenant_id = ?", TENANT);
        jdbcTemplate.update("DELETE FROM sys_dict_type WHERE tenant_id = ?", TENANT);
        jdbcTemplate.update("DELETE FROM sys_oper_log WHERE tenant_id = ?", TENANT);
        jdbcTemplate.update("DELETE FROM sys_login_log WHERE tenant_id = ?", TENANT);
        jdbcTemplate.update("DELETE FROM sys_menu WHERE tenant_id = ?", TENANT);
        jdbcTemplate.update("DELETE FROM sys_dept WHERE tenant_id = ?", TENANT);
        jdbcTemplate.update("DELETE FROM sys_tenant WHERE tenant_id = ?", TENANT);
    }

    private String session() {
        SessionInfo session = SessionInfo.builder()
                .ownerTenantId(TENANT).currentTenantId(TENANT).userId(U_ADMIN)
                .username("u_admin").nickname("管理员").tenantCode("tenantA").tenantName("租户A")
                .loginIp("127.0.0.1").platformAdmin(false).build();
        sessionService.create(session, 1800, 20);
        return session.getSessionId();
    }
}
