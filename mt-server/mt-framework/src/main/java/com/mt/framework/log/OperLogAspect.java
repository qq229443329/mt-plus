package com.mt.framework.log;

import com.mt.framework.core.TraceIdHolder;
import com.mt.framework.spi.AuditSink;
import com.mt.framework.spi.OperLogRecord;
import com.mt.framework.tenant.TenantContext;
import com.mt.framework.tenant.TenantInfo;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDateTime;

/**
 * 操作日志 AOP。
 * <p>
 * 采集点在 {@code finally}：<b>成功与失败都记</b>。
 * 落库走 {@link AuditSink} 的异步方法；本类内部再包一层 try/catch
 * 保证"采集失败绝不影响主流程"。
 *
 * @author shang
 */
@Slf4j
@Aspect
@Component
public class OperLogAspect {

    private final AuditSink auditSink;

    public OperLogAspect(AuditSink auditSink) {
        this.auditSink = auditSink;
    }

    @Around("@annotation(operLog)")
    public Object around(ProceedingJoinPoint joinPoint, OperLog operLog) throws Throwable {
        long start = System.nanoTime();
        Throwable error = null;
        Object result = null;
        try {
            result = joinPoint.proceed();
            return result;
        } catch (Throwable t) {
            error = t;
            throw t;
        } finally {
            try {
                long cost = (System.nanoTime() - start) / 1_000_000;
                auditSink.saveOperLogAsync(build(joinPoint, operLog, result, error, cost));
            } catch (Throwable t) {
                log.error("操作日志采集失败（不影响业务）：traceId={}", TraceIdHolder.get(), t);
            }
        }
    }

    private OperLogRecord build(ProceedingJoinPoint joinPoint, OperLog operLog,
                                Object result, Throwable error, long cost) {
        TenantInfo info = TenantContext.get();
        HttpServletRequest request = currentRequest();
        String method = joinPoint.getSignature().getDeclaringTypeName()
                + "#" + joinPoint.getSignature().getName();
        String operName = info == null ? null : info.getUsername();
        long tenantId = info == null ? 0L : info.getCurrentTenantId();

        String operParam = null;
        if (operLog.saveParam() && joinPoint.getArgs() != null && joinPoint.getArgs().length > 0) {
            operParam = SensitiveMasker.toMaskedJson(safeArgs(joinPoint.getArgs()));
        }
        String jsonResult = operLog.saveResult() ? SensitiveMasker.toMaskedJson(result) : null;

        return new OperLogRecord(
                tenantId,
                operLog.title(),
                operLog.businessType().code(),
                SensitiveMasker.truncate(method),
                request == null ? "-" : request.getMethod(),
                operName,
                info == null || info.getDeptId() == null ? null : String.valueOf(info.getDeptId()),
                request == null ? "-" : SensitiveMasker.truncate(request.getRequestURI()),
                request == null ? "-" : clientIp(request),
                operParam,
                jsonResult,
                error == null ? "0" : "1",
                error == null ? null : SensitiveMasker.truncate(error.getClass().getSimpleName()
                        + ": " + error.getMessage()),
                cost,
                LocalDateTime.now());
    }

    /** 过滤不可序列化的参数（请求/响应/流），避免序列化炸掉整个审计 */
    private Object[] safeArgs(Object[] args) {
        Object[] filtered = new Object[args.length];
        for (int i = 0; i < args.length; i++) {
            Object arg = args[i];
            if (arg instanceof MultipartFile mf) {
                filtered[i] = java.util.Map.of(
                        "type", "MultipartFile",
                        "name", mf.getOriginalFilename() == null ? "" : mf.getOriginalFilename(),
                        "size", mf.getSize(),
                        "contentType", mf.getContentType() == null ? "" : mf.getContentType());
            } else if (arg instanceof jakarta.servlet.ServletRequest
                    || arg instanceof jakarta.servlet.ServletResponse
                    || arg instanceof java.io.InputStream
                    || arg instanceof java.io.OutputStream) {
                filtered[i] = "<" + arg.getClass().getSimpleName() + ">";
            } else {
                filtered[i] = arg;
            }
        }
        return filtered;
    }

    private HttpServletRequest currentRequest() {
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes) {
            return attributes.getRequest();
        }
        return null;
    }

    private String clientIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            int idx = forwarded.indexOf(',');
            return (idx > 0 ? forwarded.substring(0, idx) : forwarded).trim();
        }
        return request.getRemoteAddr();
    }
}
