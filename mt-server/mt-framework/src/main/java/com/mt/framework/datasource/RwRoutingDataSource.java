package com.mt.framework.datasource;

import com.mt.framework.core.DependencyUnavailableException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.datasource.AbstractDataSource;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;

/**
 * 读写分离路由数据源。
 * <p>
 * 它是 {@code @DS} 所选<b>逻辑库</b>背后的<b>物理库</b>路由器：
 * <pre>
 * 逻辑库（@DS：master / demo） ← 选"哪个库"
 * └─ RwRoutingDataSource ← 选"主还是从"（本类）
 * ├─ masterDataSource
 * └─ slaveDataSource（可空）
 * </pre>
 * <p>
 * 决策优先级：
 * <ol>
 * <li><b>事务内强制主库</b>（R-04）：{@code isActualTransactionActive} → MASTER，覆盖一切；</li>
 * <li>显式 {@code @ForceMaster} → MASTER；</li>
 * <li>无从库 → MASTER（未装配 {@link RwRoutingDataSource} 时不会进入本类）；</li>
 * <li>否则按 {@link RwContext} 的读写意图：WRITE → MASTER，READ → SLAVE。</li>
 * </ol>
 * 从库连接失败 → {@link DependencyUnavailableException}（→ 503 A0110）
 * <b>不降级到主库</b>。
 *
 * @author shang
 */
@Slf4j
public class RwRoutingDataSource extends AbstractDataSource {

    private final DataSource masterDataSource;
    private final DataSource slaveDataSource;
    private final RwProperties properties;

    public RwRoutingDataSource(DataSource masterDataSource, DataSource slaveDataSource, RwProperties properties) {
        this.masterDataSource = masterDataSource;
        this.slaveDataSource = slaveDataSource;
        this.properties = properties;
    }

    /**
     * 当前应使用的物理数据源键（public 便于单测直接断言路由决策）。
     */
    public RwKey determineCurrentLookupKey() {
        // ① 事务内强制主库（最高优先级，覆盖一切）
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            return RwKey.MASTER;
        }
        // ② 显式强制主库（@ForceMaster）
        if (RwContext.isForceMaster()) {
            return RwKey.MASTER;
        }
        // ③ 未启用读写分离或无可用从库
        if (!properties.isEnabled() || slaveDataSource == null) {
            return RwKey.MASTER;
        }
        // ④ 未经 MyBatis 打标（裸 JDBC / 元数据读取 / 启动期校验）→ 保守走主库
        if (!RwContext.hasIntent()) {
            return RwKey.MASTER;
        }
        // ⑤ SQL 类型驱动
        return RwContext.intent() == RwIntent.WRITE ? RwKey.MASTER : RwKey.SLAVE;
    }

    @Override
    public Connection getConnection() throws SQLException {
        RwKey key = determineCurrentLookupKey();
        DataSource target = RwKey.SLAVE.equals(key) ? slaveDataSource : masterDataSource;
        if (target == null) {
            target = masterDataSource;
            key = RwKey.MASTER;
        }
        try {
            return target.getConnection();
        } catch (SQLException e) {
            if (RwKey.SLAVE.equals(key)) {
                log.error("从库不可用，按 F-46 规则不降级到主库：{}", e.getMessage());
                throw new DependencyUnavailableException("数据库从库不可用", e);
            }
            log.error("主库不可用：{}", e.getMessage());
            throw new DependencyUnavailableException("数据库主库不可用", e);
        }
    }

    @Override
    public Connection getConnection(String username, String password) throws SQLException {
        return getConnection();
    }

    public DataSource masterDataSource() {
        return masterDataSource;
    }

    public DataSource slaveDataSource() {
        return slaveDataSource;
    }

    /** 是否真的启用了从库 */
    public boolean slaveAvailable() {
        return properties.isEnabled() && slaveDataSource != null;
    }
}
