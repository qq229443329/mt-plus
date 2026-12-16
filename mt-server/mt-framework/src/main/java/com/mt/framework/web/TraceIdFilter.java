package com.mt.framework.web;

import com.mt.framework.core.MtConstants;
import com.mt.framework.core.TraceIdHolder;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.UUID;

/**
 * 链路追踪过滤器（N-09）：生成/透传 traceId，写入 MDC 与响应头，请求结束清理。
 *
 * @author shang
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class TraceIdFilter extends OncePerRequestFilter {

    private static final String MDC_KEY = "traceId";

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        String traceId = request.getHeader(MtConstants.HEADER_TRACE_ID);
        if (traceId == null || traceId.isBlank()) {
            traceId = UUID.randomUUID().toString();
        }
        TraceIdHolder.set(traceId);
        MDC.put(MDC_KEY, traceId);
        response.setHeader(MtConstants.HEADER_TRACE_ID, traceId);
        // BUG-006 修复：读写意图必须"每请求清零"。
        // 此前只在 AuthInterceptor 里清，而 /actuator、/test、静态资源等路径不过鉴权链，
        // 线程复用时会残留上一次请求的 written=true → 后续读请求被永久强制走主库
        // （表现为"读写分离看起来没生效"，且极难排查）。
        com.mt.framework.datasource.RwContext.clear();
        // BUG-008：写请求（POST/PUT/DELETE/PATCH）**入口即置 WRITE**，不能等业务代码里的
        // 第一条 UPDATE 才置位 —— 写操作前的权限校验、数据范围解析、归属校验、唯一性校验
        // 都是 READ，会在置位之前先走从库，导致"从库故障时写操作全不可用"。
        if (isWriteMethod(request.getMethod())) {
            com.mt.framework.datasource.RwContext.markWrite();
        }
        try {
            filterChain.doFilter(request, response);
        } finally {
            com.mt.framework.datasource.RwContext.clear();
            TraceIdHolder.clear();
            MDC.remove(MDC_KEY);
        }
    }

    /** 写方法判定（RESTful 语义）：写请求全程强制走主库 */
    private static boolean isWriteMethod(String method) {
        return "POST".equalsIgnoreCase(method) || "PUT".equalsIgnoreCase(method)
                || "DELETE".equalsIgnoreCase(method) || "PATCH".equalsIgnoreCase(method);
    }
}
