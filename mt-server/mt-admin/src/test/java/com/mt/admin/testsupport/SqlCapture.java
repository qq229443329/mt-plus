package com.mt.admin.testsupport;

/**
 * 最终 SQL 捕获（测试用，线程隔离）。
 *
 * @author shang
 */
public final class SqlCapture {

    public static final SqlCapture INSTANCE = new SqlCapture();

    private final ThreadLocal<String> holder = new ThreadLocal<>();

    private SqlCapture() {
    }

    public void set(String sql) {
        holder.set(sql);
    }

    public String last() {
        return holder.get();
    }

    public String lastNormalized() {
        String sql = holder.get();
        return sql == null ? null : sql.replaceAll("\\s+", " ").trim();
    }

    public void clear() {
        holder.remove();
    }
}
