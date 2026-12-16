package com.mt.framework.datasource;

import com.baomidou.dynamic.datasource.DynamicRoutingDataSource;
import com.baomidou.dynamic.datasource.exception.CannotFindDataSourceException;
import com.baomidou.dynamic.datasource.toolkit.DynamicDataSourceContextHolder;
import com.mt.framework.core.DependencyUnavailableException;
import lombok.extern.slf4j.Slf4j;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;

/**
 * 安全路由数据源。
 * <p>
 * 包装 {@code DynamicRoutingDataSource}，把"逻辑库键不存在"（{@code @DS("demo")} 但 demo 库未配置）
 * 从 {@code CannotFindDataSourceException}（会被兜底成 500 A0100）转换为
 * {@link DependencyUnavailableException}（503 A0110）。
 * <p>
 * <b>降级语义</b>：只影响"该次请求 + 该逻辑库"，其它数据源的路由完全不受影响
 * （例如 demo 库未配置时，访问用户列表仍 200）。
 * <p>
 * 为什么用"继承 + 委托"而不是"独立包装类"：保持 {@code instanceof DynamicRoutingDataSource}
 * 成立，避免破坏 dynamic-datasource 自身与 actuator 健康检查按类型注入的假设。
 *
 * @author shang
 */
@Slf4j
public class SafeRoutingDataSource extends DynamicRoutingDataSource {

    private final DynamicRoutingDataSource delegate;

    public SafeRoutingDataSource(DynamicRoutingDataSource delegate) {
        super(List.of());
        this.delegate = delegate;
    }

    @Override
    public DataSource determineDataSource() {
        try {
            return delegate.determineDataSource();
        } catch (CannotFindDataSourceException e) {
            throw unavailable(e);
        }
    }

    /**
     * <b>关键</b>：{@code AbstractRoutingDataSource.getConnection()} 在非 Seata 场景下走的是
     * {@code ConnectionFactory.getConnection(xid, key)}，<b>并不调用</b> {@code determineDataSource()}，
     * 因此必须在这里也包一层，否则"键不存在"仍会以 {@code CannotFindDataSourceException} 冒泡，
     * 被兜底成 500 A0100（而不是 503 A0110）。
     */
    @Override
    public Connection getConnection() throws SQLException {
        try {
            return super.getConnection();
        } catch (CannotFindDataSourceException e) {
            throw unavailable(e);
        }
    }

    @Override
    public Connection getConnection(String username, String password) throws SQLException {
        try {
            return super.getConnection(username, password);
        } catch (CannotFindDataSourceException e) {
            throw unavailable(e);
        }
    }

    private DependencyUnavailableException unavailable(CannotFindDataSourceException e) {
        String key = DynamicDataSourceContextHolder.peek();
        log.error("逻辑库未配置：key={}，按 F-47 返回 503 A0110（不影响其它数据源）", key, e);
        return new DependencyUnavailableException("数据源未配置：key=" + key, e);
    }

    // ---------------- 以下全部委托，保证行为与原始实例一致 ----------------

    @Override
    public Map<String, DataSource> getDataSources() {
        return delegate.getDataSources();
    }

    @Override
    public Map<String, com.baomidou.dynamic.datasource.ds.GroupDataSource> getGroupDataSources() {
        return delegate.getGroupDataSources();
    }

    @Override
    public DataSource getDataSource(String ds) {
        return delegate.getDataSource(ds);
    }

    @Override
    public synchronized void addDataSource(String ds, DataSource dataSource) {
        delegate.addDataSource(ds, dataSource);
    }

    @Override
    public synchronized void removeDataSource(String ds) {
        delegate.removeDataSource(ds);
    }

    @Override
    public void afterPropertiesSet() {
        // 原实例已完成初始化，包装器不重复初始化
    }

    @Override
    public void destroy() {
        delegate.destroy();
    }

    @Override
    public void setStrategy(Class<? extends com.baomidou.dynamic.datasource.strategy.DynamicDataSourceStrategy> strategy) {
        delegate.setStrategy(strategy);
    }

    @Override
    public void setPrimary(String primary) {
        delegate.setPrimary(primary);
    }

    @Override
    public void setStrict(Boolean strict) {
        delegate.setStrict(strict);
    }

    @Override
    public void setP6spy(Boolean p6spy) {
        delegate.setP6spy(p6spy);
    }

    @Override
    public void setSeata(Boolean seata) {
        delegate.setSeata(seata);
    }

    @Override
    public void setGraceDestroy(Boolean graceDestroy) {
        delegate.setGraceDestroy(graceDestroy);
    }

    /** 原始被包装实例（测试/诊断用） */
    public DynamicRoutingDataSource delegate() {
        return delegate;
    }
}
