package com.mt.framework.mybatis;

import com.baomidou.mybatisplus.annotation.DbType;
import com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.DataPermissionInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.PaginationInnerInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.TenantLineInnerInterceptor;
import com.mt.framework.security.DataScopeService;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * MyBatis-Plus 拦截器注册。
 * <p>
 * <b>顺序：租户 → 数据权限 → 分页</b>
 * <ul>
 * <li><b>租户在前</b>：数据权限 handler 收到的 where 已含 {@code tenant_id = ?}
 * 其返回的表达式以 {@code AND} 追加，语义为 {@code tenant_id = ? AND (dept/user 条件)}；</li>
 * <li><b>数据权限只做 AND 追加</b>，永不删除/覆盖已有条件 → 不可能越权到别的租户；</li>
 * <li><b>分页必须最后</b>：需基于最终 WHERE 生成 COUNT，否则 {@code total} 偏大（MP 官方要求）。</li>
 * </ul>
 * <p>
 * 注意：这四个 InnerInterceptor 与两个数据权限 handler 全部来自
 * {@code mybatis-plus-jsqlparser:3.5.12}（ 实测），缺失即 {@code NoClassDefFoundError}。
 *
 * @author shang
 */
@Configuration
public class MybatisPlusConfig {

    /**
     * <b>注意</b>：{@code DataScopeService} 必须用 {@link ObjectProvider} 延迟解析。
     * 它依赖 {@code PermissionDataProvider} → Mapper → {@code sqlSessionFactory} →
     * 本拦截器，直接注入会形成启动期循环依赖。
     */
    @Bean
    public MybatisPlusInterceptor mybatisPlusInterceptor(MtTenantLineHandler tenantLineHandler,
                                                        DataScopeRegistry dataScopeRegistry,
                                                        ObjectProvider<DataScopeService> dataScopeService) {
        MybatisPlusInterceptor interceptor = new MybatisPlusInterceptor();

        // ① 租户隔离（只加 tenant_id，不加 dept/user 条件）
        interceptor.addInnerInterceptor(new TenantLineInnerInterceptor(tenantLineHandler));

        // ② 数据权限（只加 dept_id/create_by，不加 tenant_id）
        interceptor.addInnerInterceptor(new DataPermissionInterceptor(
                new MtDataPermissionHandler(dataScopeRegistry, dataScopeService)));

        // ③ 分页（必须最后）
        interceptor.addInnerInterceptor(new PaginationInnerInterceptor(DbType.MYSQL));
        return interceptor;
    }
}
