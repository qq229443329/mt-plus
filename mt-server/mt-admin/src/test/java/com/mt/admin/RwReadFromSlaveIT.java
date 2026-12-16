package com.mt.admin;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * <b>BUG-006 回归测试：读写分离必须"真切库"（连接级断言）</b>。
 * <p>
 * 关键设计：不断言 {@code RwContext} 的值、也不看注解是否存在 —— 那些在
 * {@code RwRoutingDataSourceTest}（组件级单测）里全绿，但真实装配下根本没生效（BUG-006）。
 * 这里用 <b>{@code SELECT DATABASE()}</b> 直接读出<b>当前连接所在库名</b>：
 * <ul>
 *   <li>纯读 → 库名必须是 <b>从库</b>（{@code mtrbac_slave}）；</li>
 *   <li>事务内读 → 库名必须是<b>主库</b>（{@code mtrbac}）；</li>
 *   <li>同一请求内写后读 → 库名必须是<b>主库</b>。</li>
 * </ul>
 * 从库用同实例的独立库 {@code mtrbac_slave} 模拟（见 {@code db/init.sql}），不使用 H2。
 */
@SpringBootTest(properties = {
        "mt.datasource.rw.enabled=true",
        "spring.datasource.dynamic.datasource.slave.type=com.zaxxer.hikari.HikariDataSource",
        "spring.datasource.dynamic.datasource.slave.url=jdbc:mysql://127.0.0.1:3306/mtrbac_slave?useUnicode=true&characterEncoding=utf8&serverTimezone=Asia/Shanghai&allowPublicKeyRetrieval=true&useSSL=false",
        "spring.datasource.dynamic.datasource.slave.username=${MT_DB_USER:root}",
        "spring.datasource.dynamic.datasource.slave.password=${MT_MYSQL_PASSWORD:Yxl06@@Mysql}",
        "spring.datasource.dynamic.datasource.slave.driver-class-name=com.mysql.cj.jdbc.Driver",
        "spring.datasource.dynamic.datasource.slave.hikari.maximum-pool-size=2",
        "spring.datasource.dynamic.datasource.slave.hikari.initialization-fail-timeout=-1"
})

/**
 * 类型说明。
 *
 * @author shang
 */

@AutoConfigureMockMvc
@ActiveProfiles("mysql")
class RwReadFromSlaveIT {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    @DisplayName("纯读请求 → 连接真的落在从库（DATABASE() = mtrbac_slave）")
    void readGoesToSlave() throws Exception {
        String catalog = catalog("/test/db-read");
        assertThat(catalog)
                .as("纯读必须走从库；若为 mtrbac 说明读仍落主库（BUG-006 未修）")
                .isEqualToIgnoringCase("mtrbac_slave");
    }

    @Test
    @DisplayName("事务内读 → 强制主库（DATABASE() = mtrbac）")
    void readInTransactionGoesToMaster() throws Exception {
        String catalog = catalog("/test/db-read-in-tx");
        assertThat(catalog)
                .as("事务内必须强制主库（R-04）")
                .isEqualToIgnoringCase("mtrbac");
    }

    @Test
    @DisplayName("同一请求内写后读 → 强制主库（写后读一致）")
    void readAfterWriteGoesToMaster() throws Exception {
        String catalog = catalog("/test/db-read-after-write");
        assertThat(catalog)
                .as("写后读必须走主库")
                .isEqualToIgnoringCase("mtrbac");
    }

    private String catalog(String path) throws Exception {
        MvcResult result = mockMvc.perform(get(path))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode data = objectMapper.readTree(result.getResponse()
                .getContentAsString(StandardCharsets.UTF_8)).path("data");
        return data.path("catalog").asText();
    }
}
