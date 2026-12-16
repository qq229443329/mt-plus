package com.mt.admin;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.mt.framework.cache.CacheStore;
import com.mt.framework.security.SessionService;
import org.junit.jupiter.api.BeforeEach;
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
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 会话生命周期。
 * <p>
 * 覆盖：登出 → A0230、强制下线 → A0232、并发登录上限淘汰最早会话
 * 未登录/已登出/被下线的错误码区分。
 *
 * @author shang
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("mysql")
class SessionLifecycleIT {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private CacheStore cacheStore;

    @Autowired
    private SessionService sessionService;

    @BeforeEach
    void cleanSessions() {
        // 保证并发淘汰断言不受其它测试遗留会话影响
        sessionService.kickAllOfUser(0L, 1L);
    }

    private JsonNode readJson(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    private String login() throws Exception {
        MvcResult captchaResult = mockMvc.perform(get("/api/auth/captcha")).andExpect(status().isOk()).andReturn();
        JsonNode captchaData = readJson(captchaResult).path("data");
        String key = captchaData.path("captchaKey").asText();
        String code = cacheStore.get("mt:captcha:" + key);
        String body = objectMapper.writeValueAsString(Map.of(
                "tenantCode", "platform", "username", "admin", "password", "admin123",
                "captchaKey", key, "captchaCode", code));
        MvcResult result = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andReturn();
        return readJson(result).path("data").path("sessionId").asText();
    }

    @Test
    @DisplayName("登出后同一 sessionId → 401 A0230（登出幂等，重复调用仍成功）")
    void logoutThenUnauthenticated() throws Exception {
        String sid = login();
        String auth = "Session " + sid;

        mockMvc.perform(get("/api/auth/me").header("Authorization", auth)).andExpect(status().isOk());
        mockMvc.perform(post("/api/auth/logout").header("Authorization", auth))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/auth/me").header("Authorization", auth))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("A0230"));
        // 幂等：再登出一次仍返回成功
        mockMvc.perform(post("/api/auth/logout").header("Authorization", auth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("00000"));
    }

    @Test
    @DisplayName("被强制下线 → 401 A0232（与 A0230 区分）")
    void kickedSessionReturnsA0232() throws Exception {
        String sid = login();
        String auth = "Session " + sid;
        assertThat(sessionService.kick(sid)).isTrue();

        mockMvc.perform(get("/api/auth/me").header("Authorization", auth))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("A0232"))
                .andExpect(jsonPath("$.msg").value("您的账号已在其他位置登录，当前会话已下线"));
    }

    @Test
    @DisplayName("非法 sessionId → 401 A0230")
    void bogusSession() throws Exception {
        mockMvc.perform(get("/api/auth/me").header("Authorization", "Session not-a-real-session"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("A0230"));
    }

    @Test
    @DisplayName("并发登录上限 5：第 6 次登录淘汰最早会话（被淘汰者 A0232）")
    void concurrentLoginEvictsOldest() throws Exception {
        List<String> sessions = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            sessions.add(login());
            Thread.sleep(15);
        }
        assertThat(sessions).hasSize(6);

        // 最早的会话被淘汰
        mockMvc.perform(get("/api/auth/me").header("Authorization", "Session " + sessions.get(0)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("A0232"));

        // 最新的会话仍可用
        mockMvc.perform(get("/api/auth/me").header("Authorization", "Session " + sessions.get(5)))
                .andExpect(status().isOk());

        // 索引中最多保留 5 个活跃会话
        assertThat(sessionService.listOnline(0L, 1L)).hasSizeLessThanOrEqualTo(5);
    }

    @Test
    @DisplayName("滑动续期：请求后 TTL 被重置为配置值（1800s）")
    void slidingRenewal() throws Exception {
        String sid = login();
        long before = sessionService.ttlSeconds(sid);
        assertThat(before).isBetween(1700L, 1800L);
        mockMvc.perform(get("/api/auth/me").header("Authorization", "Session " + sid))
                .andExpect(status().isOk());
        long after = sessionService.ttlSeconds(sid);
        assertThat(after).isBetween(1700L, 1800L);
    }
}
