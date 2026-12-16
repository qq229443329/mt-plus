package com.mt.framework.core;

/**
 * 链路追踪 ID 持有者（N-09：每个响应含 traceId）。
 * <p>
 * 由 {@code TraceIdFilter} 在请求入口写入，响应组装与日志取用；
 * 请求结束由 filter 清理，避免线程复用污染。
 *
 * @author shang
 */
public final class TraceIdHolder {

    private static final ThreadLocal<String> HOLDER = new ThreadLocal<>();

    private TraceIdHolder() {
    }

    public static void set(String traceId) {
        HOLDER.set(traceId);
    }

    public static String get() {
        return HOLDER.get();
    }

    public static String getOrEmpty() {
        String v = HOLDER.get();
        return v == null ? "" : v;
    }

    public static void clear() {
        HOLDER.remove();
    }
}
