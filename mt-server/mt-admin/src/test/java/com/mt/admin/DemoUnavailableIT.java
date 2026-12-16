package com.mt.admin;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.mt.framework.cache.CacheStore;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.charset.StandardCharsets;
import java.util.Map;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 模块库未配置的降级语义。
 * <p>
 * 断言：
 * <ol>
 * <li>{@code @DS("demo")} 但 demo 库未配置 → <b>503</b> 且 {@code code=A0110}（不是 500 A0100）；</li>
 * <li>同一应用内其它数据源（master）的接口<b>不受影响</b>，仍返回 200。</li>
 * </ol>
 *
 * @author shang
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("mysql")
class DemoUnavailableIT {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private CacheStore cacheStore;

    @Test
    @DisplayName("@DS(\"demo\") 未配置 → 503 A0110，而不是 500 A0100")
    void missingModuleDataSourceReturns503() throws Exception {
        mockMvc.perform(get("/test/demo-probe"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("A0110"))
                .andExpect(jsonPath("$.msg").value("服务暂不可用，请稍后重试"))
                .andExpect(jsonPath("$.data").doesNotExist());
    }

    @Test
    @DisplayName("模块库不可用不影响其它数据源：master 上的接口仍 200")
    void otherDataSourcesUnaffected() throws Exception {
        // 先让 demo 探针失败一次
        mockMvc.perform(get("/test/demo-probe")).andExpect(status().isServiceUnavailable());

        // 同一应用内，走 master 的接口正常
        MvcResult captchaResult = mockMvc.perform(get("/api/auth/captcha"))
                .andExpect(status().isOk()).andReturn();
        String key = objectMapper.readTree(captchaResult.getResponse()
                        .getContentAsString(StandardCharsets.UTF_8))
                .path("data").path("captchaKey").asText();
        String code = cacheStore.get("mt:captcha:" + key);

        String body = objectMapper.writeValueAsString(Map.of(
                "tenantCode", "platform", "username", "admin", "password", "admin123",
                "captchaKey", key, "captchaCode", code));
        MvcResult loginResult = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andReturn();
        String sid = objectMapper.readTree(loginResult.getResponse()
                        .getContentAsString(StandardCharsets.UTF_8))
                .path("data").path("sessionId").asText();

        mockMvc.perform(get("/api/auth/perms").header("Authorization", "Session " + sid))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("00000"));
    }
}
