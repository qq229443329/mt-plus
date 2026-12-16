package com.mt.admin;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * <b>BUG-006 / F-46 规则 3 回归</b>：从库不可达时读请求必须 <b>503 A0110</b>，<b>不得降级到主库</b>。
 * <p>
 * 证明方式（连接级）：从库指向死端口 3398。若读"偷偷回落主库"，本用例会返回 200 → 测试失败。
 * 同时断言写请求（主库）不受影响 → 说明路由是按意图分流的，不是整体不可用。
 */
@SpringBootTest(properties = {
        "mt.datasource.rw.enabled=true",
        "spring.datasource.dynamic.datasource.slave.type=com.zaxxer.hikari.HikariDataSource",
        "spring.datasource.dynamic.datasource.slave.url=jdbc:mysql://127.0.0.1:3398/mtrbac?connectTimeout=800&socketTimeout=800&useSSL=false",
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
class RwSlaveUnavailableIT {

    @Autowired
    private MockMvc mockMvc;

    @Test
    @DisplayName("从库不可达 → 读请求 503 A0110（不降级到主库）")
    void readFailsWhenSlaveDown() throws Exception {
        mockMvc.perform(get("/test/db-read"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("A0110"));
    }

    @Test
    @DisplayName("从库不可达不影响主库：事务内读（强制主库）仍 200")
    void masterStillWorksWhenSlaveDown() throws Exception {
        mockMvc.perform(get("/test/db-read-in-tx"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("00000"));
    }

    @Test
    @DisplayName("从库不可达不影响应用启动：业务接口（captcha）200")
    void appStartsAndServesWhenSlaveDown() throws Exception {
        mockMvc.perform(get("/api/auth/captcha"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("00000"));
    }
}
