package com.mt.framework.tenant;

import com.mt.framework.core.BizException;
import com.mt.framework.core.ErrorCode;

/**
 * 租户上下文缺失：未传递租户上下文的执行必须被拒绝
 * 不得按"无租户"（tenantId=0）继续执行。对外映射为 {@code A0100}。
 * <p>
 * 注意分工：
 * <ul>
 * <li>对外响应文案恒为 {@code A0100} 的固定文案（"系统繁忙，请稍后重试"）
 * 由 {@code GlobalExceptionHandler} 对 5xx 统一取 {@code ErrorCode.message}，<b>不回显细节</b>；</li>
 * <li>{@link #getMessage} 返回诊断细节，只进服务端日志（便于定位"哪条 SQL 缺上下文"）。</li>
 * </ul>
 *
 * @author shang
 */
public class TenantContextMissingException extends BizException {

    private static final long serialVersionUID = 1L;

    private final String detail;

    public TenantContextMissingException(String detail) {
        super(ErrorCode.SYSTEM_ERROR);
        this.detail = detail;
    }

    /** 诊断细节（仅日志使用，不进入响应体） */
    @Override
    public String getMessage() {
        return detail;
    }

    public String getDetail() {
        return detail;
    }
}
