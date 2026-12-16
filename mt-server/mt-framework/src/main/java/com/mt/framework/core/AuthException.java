package com.mt.framework.core;

/**
 * 鉴权链异常：必须保留 {@link ErrorCode} 自带的 HTTP 状态
 * 不得被通用异常兜底成 500。
 * <p>
 * 鉴权链抛出点：{@code AuthInterceptor}（A0230/A0232/A0236/A0301/A0303）
 * {@code OwnershipChecker}（A0302/，G3-B 阶段）。
 *
 * @author shang
 */
public class AuthException extends BizException {

    private static final long serialVersionUID = 1L;

    public AuthException(ErrorCode errorCode, Object... args) {
        super(errorCode, args);
    }
}
