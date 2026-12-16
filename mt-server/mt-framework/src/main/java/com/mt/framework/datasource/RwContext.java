package com.mt.framework.datasource;

/**
 * 读写路由上下文。
 * <p>
 * 生命周期：{@code AuthInterceptor} 入口 clear → 业务执行期间标记读写意图 → afterCompletion clear。
 * 跨线程由 {@code TenantAwareTaskDecorator} 一并快照/恢复。
 * <p>
 * <b>同一请求内一旦发生过写，后续读全部走主库</b>（满足"同一请求链路内写后读一致"）。
 *
 * @author shang
 */
public final class RwContext {

    /** 可快照状态 */
    public record Snapshot(RwIntent intent, boolean forceMaster, boolean written) {
    }

    private static final Snapshot EMPTY = new Snapshot(RwIntent.READ, false, false);

    private static final ThreadLocal<Snapshot> HOLDER = new ThreadLocal<>();

    private RwContext() {
    }

    private static Snapshot current() {
        Snapshot snapshot = HOLDER.get();
        return snapshot == null ? EMPTY : snapshot;
    }

    public static void markWrite() {
        HOLDER.set(new Snapshot(RwIntent.WRITE, current().forceMaster(), true));
    }

    public static void markRead() {
        Snapshot s = current();
        // 已写过则保持 WRITE（写后读走主库）
        HOLDER.set(new Snapshot(s.written() ? RwIntent.WRITE : RwIntent.READ, s.forceMaster(), s.written()));
    }

    public static void forceMaster(boolean force) {
        Snapshot s = current();
        HOLDER.set(new Snapshot(s.intent(), force, s.written()));
    }

    public static RwIntent intent() {
        return current().intent();
    }

    /**
     * 本次请求是否已经由 {@code RwRouteInterceptor} 标记过读写意图。
     * <p>
     * <b>关键</b>：未经 MyBatis 的<b>裸 JDBC</b>访问（如启动期表结构校验、元数据读取）
     * 不会被打标，此时必须<b>默认走主库</b>——否则会被误判成读请求而路由到从库，
     * 导致"启动期校验连到从库"这种诡异故障（BUG-006 修复过程中实际踩到）。
     */
    public static boolean hasIntent() {
        return HOLDER.get() != null;
    }

    public static boolean isForceMaster() {
        return current().forceMaster();
    }

    public static boolean hasWritten() {
        return current().written();
    }

    public static Snapshot snapshot() {
        return current();
    }

    public static void restore(Snapshot snapshot) {
        if (snapshot == null) {
            HOLDER.remove();
        } else {
            HOLDER.set(snapshot);
        }
    }

    public static void clear() {
        HOLDER.remove();
    }
}
