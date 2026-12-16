package com.mt.framework.tenant;

import com.mt.framework.core.ErrorCode;

import java.util.function.Supplier;

/**
 * 租户上下文持有者。
 * <p>
 * <b>为什么不用 InheritableThreadLocal</b>：线程池复用下它只在创建线程时继承一次
 * 子线程会长期驻留"创建那一刻"的租户，导致串租户。
 * 跨线程必须走 {@link TenantAwareTaskDecorator}。
 * <p>
 * <b>清理时机</b>（三处都必须做，缺一即跨租户泄漏）：
 * <ol>
 * <li>{@code AuthInterceptor#afterCompletion}（finally 语义）；</li>
 * <li>{@code TenantAwareTaskDecorator} 包裹体的 finally；</li>
 * <li>{@link #runAs} 的 finally。</li>
 * </ol>
 *
 * @author shang
 */
public final class TenantContext {

    private static final ThreadLocal<TenantInfo> HOLDER = new ThreadLocal<>();

    private TenantContext() {
    }

    public static void set(TenantInfo info) {
        HOLDER.set(info);
    }

    public static TenantInfo get() {
        return HOLDER.get();
    }

    public static boolean isPresent() {
        return HOLDER.get() != null;
    }

    public static void clear() {
        HOLDER.remove();
    }

    /**
     * 取当前租户 ID（数据过滤维度）。上下文为空时抛 {@link TenantContextMissingException}，
     * 由全局异常处理映射为 {@code A0100}——<b>禁止</b>以 tenantId=0 兜底执行（F-49 规则 2）。
     */
    public static long requireTenantId() {
        TenantInfo info = HOLDER.get();
        if (info == null) {
            throw new TenantContextMissingException("租户上下文缺失：当前线程未设置 TenantContext");
        }
        return info.getCurrentTenantId();
    }

    public static long requireOwnerTenantId() {
        TenantInfo info = HOLDER.get();
        if (info == null) {
            throw new TenantContextMissingException("租户上下文缺失：当前线程未设置 TenantContext");
        }
        return info.getOwnerTenantId();
    }

    public static long requireUserId() {
        TenantInfo info = HOLDER.get();
        if (info == null) {
            throw new TenantContextMissingException("租户上下文缺失：当前线程未设置 TenantContext");
        }
        return info.getUserId();
    }

    public static Long currentDeptId() {
        TenantInfo info = HOLDER.get();
        return info == null ? null : info.getDeptId();
    }

    public static boolean isPlatformAdmin() {
        TenantInfo info = HOLDER.get();
        return info != null && info.isPlatformAdmin();
    }

    public static String currentUsername() {
        TenantInfo info = HOLDER.get();
        return info == null ? null : info.getUsername();
    }

    public static String currentSessionId() {
        TenantInfo info = HOLDER.get();
        return info == null ? null : info.getSessionId();
    }

    /** 是否处于"绕过租户隔离"的调用（仅 @IgnoreTenant + 平台管理员） */
    public static boolean isIgnoreTenant() {
        TenantInfo info = HOLDER.get();
        return info != null && info.isIgnoreTenant();
    }

    public static void setIgnoreTenant(boolean ignore) {
        TenantInfo info = HOLDER.get();
        if (info != null) {
            info.setIgnoreTenant(ignore);
        }
    }

    /**
     * 以指定租户身份执行（登录流程、模板复制等无会话场景）。
     * 执行结束恢复原上下文（而不是简单清空），支持嵌套。
     */
    public static <T> T runAs(TenantInfo info, Supplier<T> action) {
        TenantInfo previous = HOLDER.get();
        HOLDER.set(info);
        try {
            return action.get();
        } finally {
            if (previous == null) {
                HOLDER.remove();
            } else {
                HOLDER.set(previous);
            }
        }
    }

    public static void runAs(TenantInfo info, Runnable action) {
        runAs(info, () -> {
            action.run();
            return null;
        });
    }

    /**
     * 以 (tenantId, userId) 身份执行，platformAdmin=false。
     */
    public static <T> T runAs(long tenantId, long userId, Supplier<T> action) {
        return runAs(TenantInfo.builder()
                .ownerTenantId(tenantId)
                .currentTenantId(tenantId)
                .userId(userId)
                .username("system")
                .build(), action);
    }

    public static void runAs(long tenantId, long userId, Runnable action) {
        runAs(tenantId, userId, () -> {
            action.run();
            return null;
        });
    }

    /** 便捷：构造 {@code A0100} 的异常码（供上层包装时使用） */
    public static ErrorCode missingContextErrorCode() {
        return ErrorCode.SYSTEM_ERROR;
    }
}
