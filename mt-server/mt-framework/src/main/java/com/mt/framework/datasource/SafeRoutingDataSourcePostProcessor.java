package com.mt.framework.datasource;

import com.baomidou.dynamic.datasource.DynamicRoutingDataSource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.BeansException;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.context.EnvironmentAware;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;
import java.util.Map;

/**
 * 把 dynamic-datasource 自动装配出的 {@code DynamicRoutingDataSource} 包装为
 * {@link SafeRoutingDataSource}，并<b>装配读写分离</b>。
 * <p>
 * 用 {@code BeanPostProcessor} 而非自定义 {@code @Bean}：不接管 dynamic-datasource 的
 * yml 装配逻辑（主库/从库/模块库仍由配置驱动），只在最外层加一层"键不存在 → 503"的语义。
 * <p>
 * <b> 修复要点（P-39）</b>：{@link RwRoutingDataSource} 此前<b>只存在于单测里</b>
 * 从未装配进运行时链路 —— {@code slave} 数据源被 dynamic-datasource 注册成功
 * （日志 {@code add a datasource named [slave] success}），但没有任何代码选它
 * 于是 {@code @DS} 恒取 {@code master} 逻辑库、读写全落主库。
 * 现在在这里把逻辑库 {@code master} 的底层替换为
 * {@code RwRoutingDataSource(masterPool, slavePool)}，并移除独立的 {@code slave} 键
 * 使"主/从"成为 {@code master} 逻辑库内部的物理路由，而不是一个平级逻辑库。
 *
 * @author shang
 */
@Slf4j
@Component
public class SafeRoutingDataSourcePostProcessor implements BeanPostProcessor, EnvironmentAware {

    private Environment environment;

    @Override
    public void setEnvironment(Environment environment) {
        this.environment = environment;
    }

    @Override
    public Object postProcessAfterInitialization(Object bean, String beanName) {
        if (bean instanceof DynamicRoutingDataSource routing && !(bean instanceof SafeRoutingDataSource)) {
            RwProperties rwProperties = bindRwProperties();
            boolean wired = wireReadWriteSplitting(routing, rwProperties);
            log.info("包装数据源为 SafeRoutingDataSource（逻辑库未配置时返回 503 A0110）：beanName={}，读写分离={}",
                    beanName, wired ? "已装配" : "未启用");
            return new SafeRoutingDataSource(routing);
        }
        return bean;
    }

    /**
     * 把 {@code master} 逻辑库替换为"主从路由"，并移除平级的 {@code slave} 逻辑库。
     *
     * @return 是否真的装配了读写分离
     */
    private boolean wireReadWriteSplitting(DynamicRoutingDataSource routing, RwProperties properties) {
        if (!properties.isEnabled()) {
            return false;
        }
        Map<String, DataSource> dataSources = routing.getDataSources();
        DataSource masterPool = dataSources.get("master");
        DataSource slavePool = dataSources.get("slave");
        if (slavePool == null) {
            log.warn("读写分离开关已打开（mt.datasource.rw.enabled=true）但未配置 slave 数据源，将恒走主库");
            return false;
        }
        if (masterPool == null) {
            log.warn("已配置 slave 数据源但缺少 master，跳过读写分离装配");
            return false;
        }
        if (masterPool instanceof RwRoutingDataSource) {
            return true;
        }
        RwRoutingDataSource rw = new RwRoutingDataSource(masterPool, slavePool, properties);
        // 直接改内部映射，**不能用** routing.addDataSource(...)：该 API 会 close 掉被替换的旧池
        // （即我们刚包进去的 master 池）→ 主库立刻不可用（BUG-006 修复中实际踩到）。
        Map<String, DataSource> live = routing.getDataSources();
        live.put("master", rw);
        if (live.get("master") != rw) {
            log.error("读写分离装配失败：无法替换逻辑库 master（返回的映射不可写）");
            return false;
        }
        // 同理**不要** removeDataSource("slave")：会 close 从库池，而 RwRoutingDataSource 正持有它。
        // 保留 slave 键无副作用：@DS 从不使用该逻辑库，主/从是 master 内部的物理路由。
        log.info("读写分离已装配：逻辑库 master → RwRoutingDataSource(master + slave)；"
                + "事务内/写后读/@ForceMaster/裸JDBC 强制主库，从库不可用抛 503 A0110 不降级");
        return true;
    }

    /** 用 Binder 直接读配置，避免 BeanPostProcessor 注入普通 Bean 造成过早初始化告警 */
    private RwProperties bindRwProperties() {
        if (environment == null) {
            return new RwProperties();
        }
        return Binder.get(environment)
                .bind("mt.datasource.rw", RwProperties.class)
                .orElseGet(RwProperties::new);
    }
}
