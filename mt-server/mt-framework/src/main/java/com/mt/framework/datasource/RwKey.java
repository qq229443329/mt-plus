package com.mt.framework.datasource;

/**
 * 物理数据源路由键（仅 {@link RwRoutingDataSource} 内部使用，不暴露给 {@code @DS}）。
 *
 * @author shang
 */
public enum RwKey {

    /** 主库 */
    MASTER,

    /** 从库 */
    SLAVE
}
