package com.mt.framework.core;

import com.fasterxml.jackson.annotation.JsonIgnore;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * 统一响应体。
 *
 * <pre>
 * { "code": "00000", "msg": "success", "data": {}, "traceId": "..." }
 * </pre>
 *
 * @author shang
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class R<T> implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 成功恒 "00000"；失败为 ErrorCode */
    private String code;
    /** 成功 "success"；失败为 PRD §12 原文案 */
    private String msg;
    /** 失败恒 null */
    private T data;
    /** 与响应头 X-Trace-Id 一致 */
    private String traceId;

    public static <T> R<T> ok() {
        return ok(null);
    }

    public static <T> R<T> ok(T data) {
        return new R<>(ErrorCode.SUCCESS.getCode(), ErrorCode.SUCCESS.message(), data, TraceIdHolder.get());
    }

    public static <T> R<T> fail(ErrorCode errorCode) {
        return fail(errorCode, errorCode.message());
    }

    public static <T> R<T> fail(ErrorCode errorCode, String msg) {
        return new R<>(errorCode.getCode(), msg, null, TraceIdHolder.get());
    }

    /**
     * 便捷判定；<b>不参与 JSON 序列化</b>（契约固定 4 个字段：code/msg/data/traceId）。
     */
    @JsonIgnore
    public boolean isSuccess() {
        return ErrorCode.SUCCESS.getCode().equals(code);
    }
}
