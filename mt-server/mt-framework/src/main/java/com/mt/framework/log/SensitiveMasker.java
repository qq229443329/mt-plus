package com.mt.framework.log;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import lombok.extern.slf4j.Slf4j;

import java.util.List;
import java.util.Locale;

/**
 * 审计入参/出参脱敏与截断。
 * <p>
 * 规则：
 * <ol>
 * <li>字段名<b>包含</b>黑名单任一项（忽略大小写）→ 值替换为 {@code ***}；</li>
 * <li>递归处理嵌套对象与数组；</li>
 * <li>序列化后按<b>字符</b>截断到 2000。</li>
 * </ol>
 *
 * @author shang
 */
@Slf4j
public final class SensitiveMasker {

    /** 最大长度（与 sys_oper_log.oper_param / json_result 的 varchar(2000) 对齐） */
    public static final int MAX_LENGTH = 2000;

    /** 脱敏占位 */
    public static final String MASK = "***";

    private static final ObjectMapper MAPPER = new ObjectMapper();

    /** 全局黑名单：字段名包含即命中（忽略大小写） */
    private static final List<String> BLACKLIST = List.of(
            "password", "oldpassword", "newpassword", "confirmpassword", "pwd", "passwd",
            "token", "secret", "accesstoken", "refreshtoken", "captchacode",
            "phone", "mobile", "email", "idcard"
    );

    private SensitiveMasker() {
    }

    /** 对象 → 脱敏后的 JSON 字符串（截断到 2000） */
    public static String toMaskedJson(Object value) {
        if (value == null) {
            return null;
        }
        try {
            JsonNode node = MAPPER.valueToTree(value);
            mask(node);
            return truncate(MAPPER.writeValueAsString(node));
        } catch (Exception e) {
            log.warn("审计入参序列化失败，降级为类型名：{}", e.getMessage());
            return truncate(value.getClass().getSimpleName());
        }
    }

    /** 已序列化字符串 → 脱敏 + 截断（解析失败时仅截断） */
    public static String maskRaw(String raw) {
        if (raw == null) {
            return null;
        }
        try {
            JsonNode node = MAPPER.readTree(raw);
            mask(node);
            return truncate(MAPPER.writeValueAsString(node));
        } catch (Exception e) {
            return truncate(raw);
        }
    }

    /** 递归脱敏 */
    public static void mask(JsonNode node) {
        if (node == null) {
            return;
        }
        if (node.isObject()) {
            ObjectNode object = (ObjectNode) node;
            List<String> names = new java.util.ArrayList<>();
            object.fieldNames().forEachRemaining(names::add);
            for (String name : names) {
                if (isSensitive(name)) {
                    object.put(name, MASK);
                } else {
                    mask(object.get(name));
                }
            }
        } else if (node.isArray()) {
            node.forEach(SensitiveMasker::mask);
        }
    }

    public static boolean isSensitive(String fieldName) {
        if (fieldName == null) {
            return false;
        }
        String lower = fieldName.toLowerCase(Locale.ROOT);
        return BLACKLIST.stream().anyMatch(lower::contains);
    }

    public static String truncate(String value) {
        if (value == null) {
            return null;
        }
        return value.length() <= MAX_LENGTH ? value : value.substring(0, MAX_LENGTH);
    }
}
