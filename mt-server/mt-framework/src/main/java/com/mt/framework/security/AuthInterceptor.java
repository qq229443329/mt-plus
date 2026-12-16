package com.mt.framework.security;

import com.mt.framework.core.AuthException;
import com.mt.framework.core.ErrorCode;
import com.mt.framework.core.MtConstants;
import com.mt.framework.datasource.RwContext;
import com.mt.framework.spi.AccountStatus;
import com.mt.framework.spi.UserAccountProvider;
import com.mt.framework.tenant.TenantContext;
import com.mt.framework.tenant.TenantInfo;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

import java.util.Set;

/**
 * 鉴权链。
 * <p>
 * 步骤：1 会话存在且未过期 → 2 租户识别 → 3 租户状态 → 4 账号状态 → 5 权限码。
 * 步骤 6/7（数据归属/数据范围）在业务层由 {@code OwnershipChecker} 完成。
 * <p>
 * <b>上下文清理</b>：preHandle 抛异常时 Spring 不会调用 afterCompletion
 * 因此这里在 catch 中显式清理；正常路径由 afterCompletion 清理。
 *
 * @author shang
 */
@Slf4j
@Component
public class AuthInterceptor implements HandlerInterceptor {

    private final SessionService sessionService;
    private final UserAccountProvider userAccountProvider;
    private final PermissionService permissionService;
    private final TenantRuntimeConfig tenantRuntimeConfig;

    public AuthInterceptor(SessionService sessionService,
                           UserAccountProvider userAccountProvider,
                           PermissionService permissionService,
                           TenantRuntimeConfig tenantRuntimeConfig) {
        this.sessionService = sessionService;
        this.userAccountProvider = userAccountProvider;
        this.permissionService = permissionService;
        this.tenantRuntimeConfig = tenantRuntimeConfig;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if (!(handler instanceof HandlerMethod handlerMethod)) {
            return true;
        }
        try {
            // 防御性清理：避免线程复用残留上一请求的读写意图。
            // 注意（BUG-008）：清理后**必须重新按 HTTP 方法置写意图** ——
            // 否则会把 TraceIdFilter 在入口置好的 WRITE 抹掉，导致写请求的预读（权限/数据范围/
            // 归属/唯一性校验）打到从库，从库一故障所有写操作全部 503。
            RwContext.clear();
            if (isWriteMethod(request.getMethod())) {
                RwContext.markWrite();
            }

            // ---- 步骤 1：会话 ----
            String sessionId = sessionService.resolveSessionId(request);
            SessionInfo session = sessionService.require(sessionId);

            // ---- 步骤 2：租户识别（Session 为权威，请求头仅审计）----
            checkTenantHeader(request, session);

            TenantInfo info = TenantInfo.builder()
                    .ownerTenantId(session.getOwnerTenantId())
                    .currentTenantId(session.getCurrentTenantId())
                    .userId(session.getUserId())
                    .username(session.getUsername())
                    .deptId(session.getDeptId())
                    .sessionId(session.getSessionId())
                    .platformAdmin(session.isPlatformAdmin())
                    .ignoreTenant(false)
                    .build();
            TenantContext.set(info);

            // ---- 步骤 3：租户状态（平台租户跳过）----
            if (info.getCurrentTenantId() != MtConstants.PLATFORM_TENANT_ID) {
                String status = tenantRuntimeConfig.tenantStatus(info.getCurrentTenantId());
                if (status == null || !MtConstants.STATUS_NORMAL.equals(status)) {
                    throw new AuthException(ErrorCode.TENANT_DISABLED);
                }
            }

            // ---- 步骤 4：账号状态 ----
            AccountStatus account = userAccountProvider.loadStatus(info.getOwnerTenantId(), info.getUserId());
            if (account == null || !account.isUsable()) {
                throw new AuthException(ErrorCode.ACCOUNT_DISABLED);
            }

            // ---- 步骤 5：权限码 ----
            RequiresPerm requiresPerm = resolveRequiresPerm(handlerMethod);
            if (requiresPerm != null) {
                Set<String> codes = permissionService.codes(info);
                for (String perm : requiresPerm.value()) {
                    if (!codes.contains(perm)) {
                        log.debug("权限码校验失败：user={}, tenant={}, need={}", info.getUsername(),
                                info.getCurrentTenantId(), perm);
                        throw new AuthException(ErrorCode.NO_PERMISSION);
                    }
                }
            }

            // ---- 滑动续期（F-11）----
            sessionService.touch(session, tenantRuntimeConfig.sessionTimeoutSeconds(info.getCurrentTenantId()));
            return true;
        } catch (RuntimeException e) {
            TenantContext.clear();
            RwContext.clear();
            throw e;
        }
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response,
                               Object handler, Exception ex) {
        TenantContext.clear();
        RwContext.clear();
    }

    /** 写方法判定（RESTful 语义）：写请求全程强制走主库（BUG-008） */
    private static boolean isWriteMethod(String method) {
        return "POST".equalsIgnoreCase(method) || "PUT".equalsIgnoreCase(method)
                || "DELETE".equalsIgnoreCase(method) || "PATCH".equalsIgnoreCase(method);
    }

    private void checkTenantHeader(HttpServletRequest request, SessionInfo session) {
        String headerTenant = request.getHeader(MtConstants.HEADER_TENANT_ID);
        if (headerTenant == null || headerTenant.isBlank()) {
            return;
        }
        String expected = String.valueOf(session.getCurrentTenantId());
        if (expected.equals(headerTenant.trim())) {
            return;
        }
        // R-05 / AC-27-4：请求头被忽略，以 Session 为准；记 WARN 安全审计
        log.warn("安全事件：租户头不一致，已忽略。path={}, sessionTenant={}, headerTenant={}, username={}",
                request.getRequestURI(), expected, headerTenant.trim(), session.getUsername());
    }

    private RequiresPerm resolveRequiresPerm(HandlerMethod handlerMethod) {
        RequiresPerm onMethod = AnnotatedElementUtils.findMergedAnnotation(
                handlerMethod.getMethod(), RequiresPerm.class);
        if (onMethod != null) {
            return onMethod;
        }
        return AnnotatedElementUtils.findMergedAnnotation(handlerMethod.getBeanType(), RequiresPerm.class);
    }
}
