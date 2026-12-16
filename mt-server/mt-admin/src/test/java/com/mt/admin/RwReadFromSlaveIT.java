package com.mt.admin;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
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
 * 这里用 <b>{@code SELECT CURRENT_CATALOG}</b> 直接读出<b>当前连接所在库名</b>：
 * <ul>
 *   <li>纯读 → 库名必须是 <b>从库</b>（{@code slave_marker}）；</li>
 *   <li>事务内读 → 库名必须是<b>主库</b>（{@code mtrbac}）；</li>
 *   <li>同一请求内写后读 → 库名必须是<b>主库</b>。</li>
 * </ul>
 * 用两个独立 H2 内存库模拟主从，因此<b>CI 无 MySQL 也能跑</b>。
 */
@SpringBootTest(properties = {
        "mt.datasource.rw.enabled=true",
        "spring.datasource.dynamic.datasource.slave.type=com.zaxxer.hikari.HikariDataSource",
        "spring.datasource.dynamic.datasource.slave.url=jdbc:h2:mem:slave_marker;DB_CLOSE_DELAY=-1;DB_CLOSE_ON_EXIT=FALSE",
        "spring.datasource.dynamic.datasource.slave.username=sa",
        "spring.datasource.dynamic.datasource.slave.password=",
        "spring.datasource.dynamic.datasource.slave.driver-class-name=org.h2.Driver",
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
    @DisplayName("纯读请求 → 连接真的落在从库（CURRENT_CATALOG = slave_marker）")
    void readGoesToSlave() throws Exception {
        String catalog = catalog("/test/db-read");
        assertThat(catalog)
                .as("纯读必须走从库；若为 MTRBAC 说明读仍落主库（BUG-006 未修）")
                .containsIgnoringCase("slave_marker");
    }

    @Test
    @DisplayName("事务内读 → 强制主库（CURRENT_CATALOG = mtrbac）")
    void readInTransactionGoesToMaster() throws Exception {
        String catalog = catalog("/test/db-read-in-tx");
        assertThat(catalog)
                .as("事务内必须强制主库（R-04）")
                .containsIgnoringCase("mtrbac")
                .doesNotContainIgnoringCase("slave_marker");
    }

    @Test
    @DisplayName("同一请求内写后读 → 强制主库（写后读一致）")
    void readAfterWriteGoesToMaster() throws Exception {
        String catalog = catalog("/test/db-read-after-write");
        assertThat(catalog)
                .as("写后读必须走主库")
                .containsIgnoringCase("mtrbac")
                .doesNotContainIgnoringCase("slave_marker");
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
