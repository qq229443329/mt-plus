package com.mt.admin;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.fail;

/**
 * API 端点覆盖校验：解析设计文档中的端点清单，与 Spring 实际注册的映射比对；遗漏或未登记的接口会导致构建失败。
 *
 * @author shang
 */
@SpringBootTest
@ActiveProfiles("mysql")
class ContractEndpointCoverageTest {

    /** 契约文档相对仓库根的路径 */
    private static final String CONTRACT_RELATIVE = "docs/02-design/api-contract.md";

    /** 非业务端点：不参与契约比对（框架/运维/测试探针） */
    private static final Set<String> IGNORED_PREFIXES = Set.of(
            "/error", "/actuator", "/test", "/removed-h2-console", "/swagger-ui", "/v3/api-docs");

    /** 契约之外、刻意多出的端点（须在此显式登记并写明理由） */
    private static final Set<String> EXTRA_ALLOWED = Set.of(
            // B4 诊断端点：用于验证 @DS("demo") 真的切到模块库（连接级取证），非业务契约
            "GET /api/demo/product/db-name");

    /** 契约表格行：| P1 | GET | `/api/profile` | ... |；G3 扩展含 SS1/OS1/OK1 等双字母前缀 */
    private static final Pattern ROW = Pattern.compile(
            "^\\|\\s*([A-Z]{1,2}\\d+)\\s*\\|\\s*(GET|POST|PUT|DELETE|PATCH)\\s*\\|\\s*`([^`]+)`");

    @Autowired
    private ApplicationContext applicationContext;

    @Test
    @DisplayName("契约里的每个端点都必须在 Spring 容器中真实注册（缺失即失败并列出清单）")
    void everyContractEndpointIsImplemented() throws IOException {
        Set<String> contract = parseContract();
        Set<String> actual = actualEndpoints();

        List<String> missing = new ArrayList<>();
        for (String endpoint : contract) {
            if (!actual.contains(endpoint)) {
                missing.add(endpoint);
            }
        }

        if (!missing.isEmpty()) {
            fail(String.format("""
                    契约端点未实现：共 %d 个缺失（契约 %d 个 / 实际 %d 个）
                    %s
                    修复：按 api-contract.md 补齐上述端点，或（若契约已变更）同步更新契约文档。
                    """,
                    missing.size(), contract.size(), actual.size(),
                    String.join("\n", missing.stream().map(m -> "  ✗ " + m).toList())));
        }
        assertThat(missing).isEmpty();
    }

    @Test
    @DisplayName("实际实现的业务端点都应登记在契约里（多出的须显式豁免）")
    void everyImplementedEndpointIsInContract() throws IOException {
        Set<String> contract = parseContract();
        Set<String> actual = actualEndpoints();

        List<String> undocumented = new ArrayList<>();
        for (String endpoint : actual) {
            if (!contract.contains(endpoint) && !EXTRA_ALLOWED.contains(endpoint)) {
                undocumented.add(endpoint);
            }
        }
        assertThat(undocumented)
                .as("以下端点已实现但未在契约中登记（如属诊断/内部端点，请加入 EXTRA_ALLOWED 并写明理由）：%s",
                        undocumented)
                .isEmpty();
    }

    @Test
    @DisplayName("契约解析自检：能解析出全部契约端点（防止解析器静默失效导致测试永远通过）")
    void contractParsedSanity() throws IOException {
        Set<String> contract = parseContract();
        // 解析器若因文档格式变化而失效，这里会立刻暴露（而不是"永远绿"）
        assertThat(contract.size())
                .as("契约端点解析数量异常，可能文档格式变了导致解析失败")
                .isGreaterThanOrEqualTo(80);
        assertThat(contract).contains("GET /api/auth/captcha", "POST /api/auth/login",
                "GET /api/profile", "PUT /api/profile", "PUT /api/profile/password");
    }

    // ==================== 解析与采集 ====================

    private Set<String> parseContract() throws IOException {
        Path file = locateContract();
        Set<String> endpoints = new TreeSet<>();
        for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
            Matcher matcher = ROW.matcher(line.trim());
            if (matcher.find()) {
                endpoints.add(matcher.group(2).toUpperCase(Locale.ROOT) + " " + normalize(matcher.group(3)));
            }
        }
        return endpoints;
    }

    /** 从 user.dir 向上查找契约文档，避免硬编码相对层级 */
    private Path locateContract() {
        Path dir = Path.of(System.getProperty("user.dir")).toAbsolutePath();
        for (int i = 0; i < 6 && dir != null; i++) {
            Path candidate = dir.resolve(CONTRACT_RELATIVE);
            if (Files.isRegularFile(candidate)) {
                return candidate;
            }
            dir = dir.getParent();
        }
        throw new IllegalStateException("未找到契约文档 " + CONTRACT_RELATIVE
                + "（从 " + System.getProperty("user.dir") + " 向上查找 6 层）；"
                + "端点覆盖校验无法进行，请确认 docs/ 目录随代码一起提供");
    }

    private Set<String> actualEndpoints() {
        Set<String> result = new LinkedHashSet<>();
        for (RequestMappingHandlerMapping mapping
                : applicationContext.getBeansOfType(RequestMappingHandlerMapping.class).values()) {
            for (Map.Entry<RequestMappingInfo, ?> entry : mapping.getHandlerMethods().entrySet()) {
                RequestMappingInfo info = entry.getKey();
                Set<RequestMethod> methods = info.getMethodsCondition().getMethods();
                for (String pattern : info.getPatternValues()) {
                    if (!isBusinessPath(pattern)) {
                        continue;
                    }
                    if (methods.isEmpty()) {
                        result.add("ANY " + normalize(pattern));
                    } else {
                        for (RequestMethod method : methods) {
                            result.add(method.name() + " " + normalize(pattern));
                        }
                    }
                }
            }
        }
        return result;
    }

    private boolean isBusinessPath(String path) {
        if (path == null || !path.startsWith("/api/")) {
            return false;
        }
        for (String ignored : IGNORED_PREFIXES) {
            if (path.startsWith(ignored)) {
                return false;
            }
        }
        return true;
    }

    /** 统一路径变量写法：{id} 与 {roleId} 视为同一形状，便于契约与实现对齐 */
    private String normalize(String path) {
        return path.replaceAll("\\{[^}]+}", "{var}");
    }

}

