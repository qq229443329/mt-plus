package com.mt.framework.tenant;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.mt.framework.core.BizException;
import com.mt.framework.core.ErrorCode;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.MethodParameter;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpInputMessage;
import org.springframework.http.MediaType;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.util.StreamUtils;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.RequestBodyAdvice;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Type;
import java.util.Map;

/**
 * 请求体租户标识防篡改。
 * <p>
 * <b>为什么在 {@code beforeBodyRead} 里扫原始 JSON，而不是在 {@code afterBodyRead} 里反射对象</b>：
 * 实测发现 —— 请求 DTO 多为 record，<b>没有 {@code tenantId} 组件</b>时 Jackson 会按
 * "忽略未知属性"策略静默丢弃该字段，反射扫描永远看不到它 → 防篡改形同虚设。
 * 因此改为读原始字节 + JSON 解析，只校验**顶层** {@code tenantId}。
 * <p>
 * 规则：
 * <ol>
 * <li>无 {@code tenantId}（或为 null） → 放行；</li>
 * <li>与会话当前租户一致 → 放行（实体填充时仍会被强制覆盖为会话值）；</li>
 * <li>不一致 → 抛 {@code A0220} + WARN 安全审计日志。</li>
 * </ol>
 * 这是"双重保障"的第一层：即使本层被绕过（如非 JSON 请求体），实体填充
 * （{@code MetaObjectHandler}）与 SQL 租户拦截器仍会强制使用会话租户值。
 *
 * @author shang
 */
@Slf4j
@ControllerAdvice
public class TenantIdGuardAdvice implements RequestBodyAdvice {

    private static final String TENANT_ID = "tenantId";

    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Override
    public boolean supports(MethodParameter methodParameter, Type targetType,
                            Class<? extends HttpMessageConverter<?>> converterType) {
        return true;
    }

    @Override
    public HttpInputMessage beforeBodyRead(HttpInputMessage inputMessage, MethodParameter parameter,
                                          Type targetType,
                                          Class<? extends HttpMessageConverter<?>> converterType)
            throws IOException {
        byte[] body = StreamUtils.copyToByteArray(inputMessage.getBody());
        // F-07/A7 跨租户切换：请求体里的 tenantId 是"目标租户"，不是伪造，必须豁免
        if (parameter != null && parameter.hasMethodAnnotation(AllowTenantIdInBody.class)) {
            return new BufferedHttpInputMessage(inputMessage.getHeaders(), body);
        }
        checkJsonBody(body, parameter);
        return new BufferedHttpInputMessage(inputMessage.getHeaders(), body);
    }

    @Override
    public Object afterBodyRead(Object body, HttpInputMessage inputMessage, MethodParameter parameter,
                                Type targetType,
                                Class<? extends HttpMessageConverter<?>> converterType) {
        return body;
    }

    @Override
    public Object handleEmptyBody(Object body, HttpInputMessage inputMessage, MethodParameter parameter,
                                  Type targetType,
                                  Class<? extends HttpMessageConverter<?>> converterType) {
        return body;
    }

    private void checkJsonBody(byte[] body, MethodParameter parameter) {
        if (body == null || body.length == 0) {
            return;
        }
        JsonNode root;
        try {
            root = MAPPER.readTree(body);
        } catch (Exception e) {
            // 非 JSON（如表单/文件）→ 交由后续校验；不在此处拦截
            return;
        }
        if (root == null || !root.isObject() || !root.has(TENANT_ID)) {
            return;
        }
        JsonNode submitted = root.get(TENANT_ID);
        if (submitted == null || submitted.isNull()) {
            return;
        }
        TenantInfo info = TenantContext.get();
        if (info == null) {
            log.warn("安全事件 A0220：无租户上下文的请求体携带 tenantId={}，path={}",
                    submitted.asText(), parameter);
            throw new BizException(ErrorCode.ILLEGAL_TENANT_ID);
        }
        long current = info.getCurrentTenantId();
        if (submitted.isNumber() && submitted.asLong() == current) {
            return;
        }
        if (submitted.isTextual() && String.valueOf(current).equals(submitted.asText().trim())) {
            return;
        }
        log.warn("安全事件 A0220：请求体 tenantId={} 与会话当前租户 {} 不一致，username={}",
                submitted.asText(), current, info.getUsername());
        throw new BizException(ErrorCode.ILLEGAL_TENANT_ID);
    }

    /** 缓存请求体，保证下游消息转换器仍能读取 */
    private static final class BufferedHttpInputMessage implements HttpInputMessage {

        private final HttpHeaders headers;
        private final byte[] body;

        private BufferedHttpInputMessage(HttpHeaders headers, byte[] body) {
            this.headers = headers;
            this.body = body;
        }

        @Override
        public InputStream getBody() {
            return new ByteArrayInputStream(body);
        }

        @Override
        public HttpHeaders getHeaders() {
            return headers;
        }
    }

    /** 测试辅助：构造 JSON 输入消息 */
    static HttpInputMessage jsonMessage(String json) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        byte[] bytes = json.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        return new HttpInputMessage() {
            @Override
            public InputStream getBody() {
                return new ByteArrayInputStream(bytes);
            }

            @Override
            public HttpHeaders getHeaders() {
                return headers;
            }
        };
    }

    /** 保留：Map 入参的兜底校验（与 JSON 扫描等价，双保险） */
    Object checkMapBody(Object body) {
        if (body instanceof Map<?, ?> map) {
            Object submitted = map.get(TENANT_ID);
            if (submitted != null) {
                TenantInfo info = TenantContext.get();
                long current = info == null ? Long.MIN_VALUE : info.getCurrentTenantId();
                boolean same = (submitted instanceof Number n && n.longValue() == current)
                        || String.valueOf(current).equals(String.valueOf(submitted).trim());
                if (!same) {
                    throw new BizException(ErrorCode.ILLEGAL_TENANT_ID);
                }
            }
        }
        return body;
    }
}
