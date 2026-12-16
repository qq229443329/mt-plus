package com.mt.framework.config;

/**
 * 启动期表结构校验失败：抛出后应用启动失败、进程退出码非 0
 * 容器不会开始接受请求。
 *
 * @author shang
 */
public class TableVerifyException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public TableVerifyException(String message) {
        super(message);
    }
}
