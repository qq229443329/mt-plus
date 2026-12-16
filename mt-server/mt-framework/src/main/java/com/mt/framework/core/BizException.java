package com.mt.framework.core;

/**
 * 业务异常：携带 {@link ErrorCode}，由 {@code GlobalExceptionHandler} 转换为
 * 对应 HTTP 状态 + 统一响应体。
 *
 * @author shang
 */
public class BizException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    private final ErrorCode errorCode;
    private final transient Object[] args;

    public BizException(ErrorCode errorCode, Object... args) {
        super(errorCode.message(args));
        this.errorCode = errorCode;
        this.args = args;
    }

    public BizException(ErrorCode errorCode, Throwable cause, Object... args) {
        super(errorCode.message(args), cause);
        this.errorCode = errorCode;
        this.args = args;
    }

    public ErrorCode getErrorCode() {
        return errorCode;
    }

    public Object[] getArgs() {
        return args;
    }
}
