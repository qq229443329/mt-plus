package com.mt.admin;

import com.fasterxml.jackson.databind.JsonNode;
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
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 认证闭环集成测试（核心流程）。
 * <p>
 * 覆盖：验证码 → 登录 → /auth/me → /auth/routers → /auth/perms → 登出，
 * 以及验证码一次性、错误码与未登录、权限码集合与路由树结构等场景。
 * <p>
 * 验证码从 CacheStore 读取（与生产同接口），走真实验证码链路，无需在测试中关闭验证码。
 *
 * @author shang
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("mysql")
class AuthFlowIT {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private CacheStore cacheStore;

    /** 申请验证码并取回其明文（仅测试可见；生产实现中只有 Redis 里存在） */
    private String[] captcha() throws Exception {
        MvcResult result = mockMvc.perform(get("/api/auth/captcha"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("00000"))
                .andReturn();
        JsonNode data = readJson(result).path("data");
        String key = data.path("captchaKey").asText();
        assertThat(data.path("enabled").asBoolean()).isTrue();
        assertThat(data.path("captchaImage").asText()).startsWith("data:image/png;base64,");
        String code = cacheStore.get("mt:captcha:" + key);
        return new String[]{key, code};
    }

    private JsonNode readJson(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    private JsonNode login(String tenantCode, String username, String password) throws Exception {
        String[] captcha = captcha();
        String body = objectMapper.writeValueAsString(Map.of(
                "tenantCode", tenantCode,
                "username", username,
                "password", password,
                "captchaKey", captcha[0],
                "captchaCode", captcha[1]));
        MvcResult result = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andReturn();
        return readJson(result).path("data");
    }

    @Test
    @DisplayName("登录成功：返回会话与用户基础信息，响应头含 X-Session-Id，且不含密码")
    void loginSuccess() throws Exception {
        String[] captcha = captcha();
        String body = objectMapper.writeValueAsString(Map.of(
                "tenantCode", "platform",
                "username", "admin",
                "password", "admin123",
                "captchaKey", captcha[0],
                "captchaCode", captcha[1]));

        MvcResult result = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("00000"))
                .andExpect(jsonPath("$.traceId").isNotEmpty())
                .andExpect(jsonPath("$.data.sessionId").isNotEmpty())
                .andExpect(jsonPath("$.data.userId").value(1))
                .andExpect(jsonPath("$.data.username").value("admin"))
                .andExpect(jsonPath("$.data.tenantId").value(0))
                .andExpect(jsonPath("$.data.tenantCode").value("platform"))
                .andExpect(jsonPath("$.data.currentTenantId").value(0))
                .andExpect(jsonPath("$.data.isPlatformAdmin").value(true))
                .andExpect(jsonPath("$.data.expireSeconds").value(1800))
                .andExpect(jsonPath("$.data.password").doesNotExist())
                .andReturn();

        assertThat(result.getResponse().getHeader("X-Session-Id")).isNotBlank();
        assertThat(result.getResponse().getHeader("X-Trace-Id")).isNotBlank();
        // 响应体固定 4 个字段
        JsonNode root = readJson(result);
        List<String> fields = new ArrayList<>();
        root.fieldNames().forEachRemaining(fields::add);
        assertThat(fields).containsExactlyInAnyOrder("code", "msg", "data", "traceId");
    }

    @Test
    @DisplayName("验证码错误 → 400 A0234")
    void wrongCaptcha() throws Exception {
        String[] captcha = captcha();
        String body = objectMapper.writeValueAsString(Map.of(
                "tenantCode", "platform", "username", "admin", "password", "admin123",
                "captchaKey", captcha[0], "captchaCode", "ZZZZ"));
        mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("A0234"))
                .andExpect(jsonPath("$.msg").value("验证码错误或已过期，请重新获取"))
                .andExpect(jsonPath("$.data").doesNotExist());
    }

    @Test
    @DisplayName("验证码一次性：同一 key 第二次使用 → A0234")
    void captchaIsOneTime() throws Exception {
        String[] captcha = captcha();
        String body = objectMapper.writeValueAsString(Map.of(
                "tenantCode", "platform", "username", "admin", "password", "admin123",
                "captchaKey", captcha[0], "captchaCode", captcha[1]));

        mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("A0234"));
    }

    @Test
    @DisplayName("密码错误 / 租户不存在 → 同一 A0233（不暴露租户是否存在）")
    void badCredentialsAreIndistinguishable() throws Exception {
        String[] c1 = captcha();
        mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "tenantCode", "platform", "username", "admin", "password", "wrongPass1",
                                "captchaKey", c1[0], "captchaCode", c1[1]))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("A0233"))
                .andExpect(jsonPath("$.msg").value("账号或密码错误"));

        String[] c2 = captcha();
        mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "tenantCode", "noSuchTenant", "username", "admin", "password", "admin123",
                                "captchaKey", c2[0], "captchaCode", c2[1]))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("A0233"))
                .andExpect(jsonPath("$.msg").value("账号或密码错误"));
    }

    @Test
    @DisplayName("未登录访问受保护接口 → 401 A0230")
    void unauthenticated() throws Exception {
        mockMvc.perform(get("/api/auth/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("A0230"))
                .andExpect(jsonPath("$.msg").value("登录状态已失效，请重新登录"));
    }

    @Test
    @DisplayName("完整链路：登录 → me → routers → perms → 登出 → 会话失效")
    void fullChain() throws Exception {
        JsonNode loginData = login("platform", "admin", "admin123");
        String sessionId = loginData.path("sessionId").asText();
        String auth = "Session " + sessionId;

        // /auth/me
        MvcResult me = mockMvc.perform(get("/api/auth/me").header("Authorization", auth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.username").value("admin"))
                .andExpect(jsonPath("$.data.isPlatformAdmin").value(true))
                .andExpect(jsonPath("$.data.loginTime").isNotEmpty())
                .andReturn();
        assertThat(readJson(me).path("data").path("expireSeconds").asLong()).isGreaterThan(0L);

        // /auth/routers：只含 M/C，根节点 1000/1700/1800/1900，1800 为 hidden
        MvcResult routers = mockMvc.perform(get("/api/auth/routers").header("Authorization", auth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("00000"))
                .andReturn();
        JsonNode tree = readJson(routers).path("data");
        assertThat(tree.isArray()).isTrue();
        assertThat(tree.size()).isEqualTo(4);
        List<Long> rootIds = new ArrayList<>();
        tree.forEach(node -> rootIds.add(node.path("menuId").asLong()));
        assertThat(rootIds).containsExactly(1000L, 1700L, 1800L, 1900L);

        // 递归断言：不存在 F 节点；1800 的 meta.hidden=true
        List<JsonNode> all = new ArrayList<>();
        collect(tree, all);
        assertThat(all).isNotEmpty();
        assertThat(all).allSatisfy(node -> assertThat(node.has("component")).isTrue());
        JsonNode profile = all.stream().filter(n -> n.path("menuId").asLong() == 1800L).findFirst().orElseThrow();
        assertThat(profile.path("meta").path("hidden").asBoolean()).isTrue();
        assertThat(profile.path("meta").path("title").asText()).isEqualTo("个人中心");

        // /auth/perms：super_admin 短路为 47 个
        MvcResult perms = mockMvc.perform(get("/api/auth/perms").header("Authorization", auth))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode codes = readJson(perms).path("data");
        assertThat(codes.size()).isEqualTo(47);
        List<String> codeList = new ArrayList<>();
        codes.forEach(c -> codeList.add(c.asText()));
        assertThat(codeList).contains("system:user:add", "system:tenant:list", "demo:product:list",
                "monitor:session:forceLogout", "system:dict:remove");

        // 登出 → 会话失效
        mockMvc.perform(post("/api/auth/logout").header("Authorization", auth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("00000"));
        mockMvc.perform(get("/api/auth/me").header("Authorization", auth))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("A0230"));
    }

    @Test
    @DisplayName("Cookie 也能携带会话（请求头优先，Cookie 兜底）")
    void sessionViaCookie() throws Exception {
        JsonNode loginData = login("platform", "admin", "admin123");
        String sessionId = loginData.path("sessionId").asText();
        mockMvc.perform(get("/api/auth/me").cookie(new jakarta.servlet.http.Cookie("MT_SID", sessionId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.username").value("admin"));
    }

    @Test
    @DisplayName("参数校验失败 → 400 A0200，msg 只含首个字段提示")
    void validationFailure() throws Exception {
        mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tenantCode\":\"ab\",\"username\":\"admin\",\"password\":\"admin123\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("A0200"))
                .andExpect(jsonPath("$.msg").value("请求参数校验失败：租户编码需为 4–20 位字母、数字或下划线"));
    }

    private void collect(JsonNode nodes, List<JsonNode> out) {
        nodes.forEach(node -> {
            out.add(node);
            JsonNode children = node.path("children");
            if (children.isArray() && !children.isEmpty()) {
                collect(children, out);
            }
        });
    }
}
