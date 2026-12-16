package com.mt.admin;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * HTTP 错误语义（ 准备期间发现并修复）：
 * <ul>
 * <li>未知路径必须返回 <b>404</b>，不能是 500 —— 否则"端点漏实现"会被误判为系统故障
 * 且关闭 swagger 后探测文档地址会得到 500；</li>
 * <li>已知但未实现的历史路径（如 曾漏实现）同样落 404，可据此快速定位缺口。</li>
 * </ul>
 *
 * @author shang
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("mysql")
class HttpErrorSemanticsIT {

    @Autowired
    private MockMvc mockMvc;

    @Test
    @DisplayName("未知路径 → 404 A0203（不再是 500 A0100）")
    void unknownPathReturns404() throws Exception {
        mockMvc.perform(get("/api/not-exists/whatever"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("A0203"));
    }

    @Test
    @DisplayName("关闭文档时的探测路径（/v3/api-docs 若被关）也走 404 语义")
    void apiDocsPathSemantics() throws Exception {
        // h2 profile 下 springdoc 默认开启，此处只验证"非 500"这一契约：
        // 开启时 200，关闭时 404 —— 两者都不是 500
        int status = mockMvc.perform(get("/v3/api-docs")).andReturn().getResponse().getStatus();
        org.assertj.core.api.Assertions.assertThat(status)
                .as("文档路径要么 200（开启）要么 404（关闭），不得为 500")
                .isIn(200, 404);
    }

    @Test
    @DisplayName("已实现端点的错误方法 → 4xx（不被误判为 500）")
    void wrongMethodReturns4xx() throws Exception {
        // 实现约定：方法不支持统一按 400 A0200 返回（契约 §1 错误码表），关键是"不得为 500"
        mockMvc.perform(post("/api/auth/captcha"))
                .andExpect(status().is4xxClientError());
    }
}
