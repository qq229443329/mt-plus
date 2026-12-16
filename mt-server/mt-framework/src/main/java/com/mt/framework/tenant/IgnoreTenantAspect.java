package com.mt.framework.tenant;

import com.mt.framework.core.AuthException;
import com.mt.framework.core.ErrorCode;
import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.springframework.stereotype.Component;

/**
 * {@link IgnoreTenant} 切面。
 * <p>
 * 两种模式（见注解文档）：
 * <ul>
 * <li>平台视角（默认）：必须 {@code platformAdmin}，否则 {@code A0301}；</li>
 * <li>{@code internalProbe = true}：框架内部跨租户存在性探测，允许任意已登录用户
 * 但只用于判定 {@code A0302}，返回值不得回给客户端。</li>
 * </ul>
 * 语义：进入时置 {@code ignoreTenant=true}，退出（finally）恢复原值。
 *
 * @author shang
 */
@Slf4j
@Aspect
@Component
public class IgnoreTenantAspect {

    @Around(value = "@annotation(ignoreTenant)", argNames = "joinPoint,ignoreTenant")
    public Object around(ProceedingJoinPoint joinPoint, IgnoreTenant ignoreTenant) throws Throwable {
        TenantInfo info = TenantContext.get();
        if (info == null) {
            throw new AuthException(ErrorCode.UNAUTHENTICATED);
        }
        if (!ignoreTenant.internalProbe() && !info.isPlatformAdmin()) {
            log.warn("安全事件：非平台管理员尝试绕过租户隔离，已拒绝。username={}, tenant={}, method={}",
                    info.getUsername(), info.getCurrentTenantId(), joinPoint.getSignature().toShortString());
            throw new AuthException(ErrorCode.NO_PERMISSION);
        }
        boolean previous = TenantContext.isIgnoreTenant();
        TenantContext.setIgnoreTenant(true);
        if (ignoreTenant.internalProbe()) {
            log.debug("跨租户存在性探测（internalProbe）：tenant={}, user={}, method={}",
                    info.getCurrentTenantId(), info.getUsername(), joinPoint.getSignature().toShortString());
        } else {
            log.debug("绕过租户隔离（平台视角）：tenant={}, user={}, method={}",
                    info.getCurrentTenantId(), info.getUsername(), joinPoint.getSignature().toShortString());
        }
        try {
            return joinPoint.proceed();
        } finally {
            TenantContext.setIgnoreTenant(previous);
        }
    }
}
