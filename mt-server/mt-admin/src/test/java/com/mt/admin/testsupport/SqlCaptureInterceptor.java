package com.mt.admin.testsupport;

import org.apache.ibatis.executor.statement.StatementHandler;
import org.apache.ibatis.mapping.BoundSql;
import org.apache.ibatis.plugin.Interceptor;
import org.apache.ibatis.plugin.Intercepts;
import org.apache.ibatis.plugin.Invocation;
import org.apache.ibatis.plugin.Signature;
import org.springframework.stereotype.Component;

import java.sql.Connection;

/**
 * 捕获<b>最终</b> SQL（在 {@code StatementHandler.prepare} 处，此时租户/数据权限/分页拦截器
 * 已完成改写）。用于断言"租户条件与数据权限条件的注入顺序与 AND 关系"（AC-F43-1）。
 */
@Component
@Intercepts(@Signature(type = StatementHandler.class, method = "prepare",
        args = {Connection.class, Integer.class}))

/**
 * 类型说明。
 *
 * @author shang
 */

public class SqlCaptureInterceptor implements Interceptor {

    @Override
    public Object intercept(Invocation invocation) throws Throwable {
        if (invocation.getTarget() instanceof StatementHandler handler) {
            BoundSql boundSql = handler.getBoundSql();
            if (boundSql != null) {
                SqlCapture.INSTANCE.set(boundSql.getSql());
            }
        }
        return invocation.proceed();
    }
}
