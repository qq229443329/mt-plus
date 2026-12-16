package com.mt.framework.core;

/**
 * 依赖不可用。
 * <p>
 * 统一映射为 {@code 503 A0110}：<b>不得</b>被兜底成 {@code 500 A0100}
 * （前者是"服务暂不可用，请稍后重试"，后者是"系统繁忙"——语义不同，前端处理也不同）。
 * <p>
 * 注意分工：对外文案恒为 {@code A0110} 的固定文案（由 {@code GlobalExceptionHandler} 对 5xx
 * 统一取 {@code ErrorCode.message}），{@link #getMessage} 返回诊断细节（缺失的库键、连接串等）
 * <b>只进服务端日志</b>。
 *
 * @author shang
 */
public class DependencyUnavailableException extends BizException {

    private static final long serialVersionUID = 1L;

    private final String detail;

    public DependencyUnavailableException(String detail) {
        super(ErrorCode.DEPENDENCY_UNAVAILABLE);
        this.detail = detail;
    }

    public DependencyUnavailableException(String detail, Throwable cause) {
        super(ErrorCode.DEPENDENCY_UNAVAILABLE, cause);
        this.detail = detail;
    }

    @Override
    public String getMessage() {
        return detail;
    }

    public String getDetail() {
        return detail;
    }
}
