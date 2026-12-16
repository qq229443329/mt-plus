package com.mt.framework.datasource;

import lombok.extern.slf4j.Slf4j;
import org.apache.ibatis.cache.CacheKey;
import org.apache.ibatis.executor.Executor;
import org.apache.ibatis.mapping.BoundSql;
import org.apache.ibatis.mapping.MappedStatement;
import org.apache.ibatis.plugin.Interceptor;
import org.apache.ibatis.plugin.Intercepts;
import org.apache.ibatis.plugin.Invocation;
import org.apache.ibatis.plugin.Signature;
import org.apache.ibatis.session.ResultHandler;
import org.apache.ibatis.session.RowBounds;
import org.springframework.stereotype.Component;

/**
 * 读写意图标记（tech-spec §4.4）。
 * <p>
 * 在 {@code Executor} 入口按 SQL 类型设置 {@link RwContext}：
 * {@code update} → WRITE；{@code query} → READ（但若本请求已发生过写，保持 WRITE → 写后读走主库）。
 * <p>
 * 为什么放在 Executor 而不是 Service/AOP：此处**一定早于** {@code Connection} 获取，
 * 且不依赖业务代码标注，对用户完全透明（F-46"用户感知不到读走从库"）。
 */
@Slf4j
@Component
@Intercepts({
        @Signature(type = Executor.class, method = "update",
                args = {MappedStatement.class, Object.class}),
        @Signature(type = Executor.class, method = "query",
                args = {MappedStatement.class, Object.class, RowBounds.class, ResultHandler.class}),
        @Signature(type = Executor.class, method = "query",
                args = {MappedStatement.class, Object.class, RowBounds.class, ResultHandler.class,
                        CacheKey.class, BoundSql.class})
})

/**
 * 类型说明。
 *
 * @author shang
 */

public class RwRouteInterceptor implements Interceptor {

    @Override
    public Object intercept(Invocation invocation) throws Throwable {
        String methodName = invocation.getMethod().getName();
        if ("update".equals(methodName)) {
            RwContext.markWrite();
        } else {
            RwContext.markRead();
        }
        return invocation.proceed();
    }
}
