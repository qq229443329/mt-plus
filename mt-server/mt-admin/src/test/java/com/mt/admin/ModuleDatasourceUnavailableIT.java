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
 * <b>OBS-004 回归测试</b>：模块库"<b>配置了但不可达</b>"时，应用仍必须启动成功。
 * <p>
 * 修复前：demo 数据源指向不可达端口 → Hikari 在**启动期**校验连接 → 整个应用启动失败，
 * 一个可选模块库配错就拖垮主库，违反 F-47 / D-25「模块库不可用只影响该模块」的语义。
 * <p>
 * 修复：模块库（及从库）配 {@code hikari.initialization-fail-timeout: -1}（懒初始化），
 * 启动期不校验连接，只在真正访问该模块时失败 → {@code 503 A0110}。
 * <p>
 * 本用例把 demo 数据源指向 <b>127.0.0.1:3399（不可达）</b>，断言：
 * ① 应用启动成功且 master 接口 200；② 模块接口 503 {@code A0110}。
 */
@SpringBootTest(properties = {
        "mt.datasource.demo.enabled=true",
        "spring.datasource.dynamic.datasource.demo.type=com.zaxxer.hikari.HikariDataSource",
        "spring.datasource.dynamic.datasource.demo.url=jdbc:mysql://127.0.0.1:3399/mtrbac_demo?connectTimeout=1000&socketTimeout=1000&useSSL=false",
        "spring.datasource.dynamic.datasource.demo.username=root",
        "spring.datasource.dynamic.datasource.demo.password=dead",
        "spring.datasource.dynamic.datasource.demo.driver-class-name=com.mysql.cj.jdbc.Driver",
        "spring.datasource.dynamic.datasource.demo.hikari.maximum-pool-size=2",
        "spring.datasource.dynamic.datasource.demo.hikari.minimum-idle=0",
        "spring.datasource.dynamic.datasource.demo.hikari.connection-timeout=1500",
        "spring.datasource.dynamic.datasource.demo.hikari.initialization-fail-timeout=-1"
})

/**
 * 类型说明。
 *
 * @author shang
 */

@AutoConfigureMockMvc
@ActiveProfiles("mysql")
class ModuleDatasourceUnavailableIT {

    @Autowired
    private MockMvc mockMvc;

    @Test
    @DisplayName("模块库配置了但不可达：应用照常启动，master 接口 200（启动期不校验模块库）")
    void appStartsWhenModuleDbUnreachable() throws Exception {
        // 能跑到这里就说明上下文已成功加载（修复前会在此前直接启动失败）
        mockMvc.perform(get("/api/auth/captcha"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("00000"));
    }

    @Test
    @DisplayName("访问不可达模块 → 503 A0110（不是 500 A0100，也不影响其它数据源）")
    void unreachableModuleReturns503() throws Exception {
        mockMvc.perform(get("/test/demo-probe"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("A0110"));
        // 再确认 master 仍可用（未被模块故障污染）
        mockMvc.perform(get("/api/auth/captcha")).andExpect(status().isOk());
    }
}
