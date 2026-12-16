package com.mt.framework.datasource;

/**
 * SQL 读写意图（由 {@link RwRouteInterceptor} 按 SQL 类型标记）。
 *
 * @author shang
 */
public enum RwIntent {

    /** 读（可能走从库） */
    READ,

    /** 写（必须走主库） */
    WRITE
}
