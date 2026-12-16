package com.mt.framework.mybatis;

/**
 * 逻辑删除辅助。
 * <p>
 * 唯一索引参与 {@code del_flag} 后仍会遇到"删除 → 重建同名 → 再删除"的冲突
 * 因此统一约定：<b>逻辑删除时把该表的"唯一业务列"改写为</b>
 * {@code LEFT(原值, N) + "_d" + LPAD(主键,7,'0')}。
 * <p>
 * 为什么"始终改写"而不是"第二次删除才改写"：确定性、无竞态、无重试、代码路径唯一（易测）。
 * 代价是已删除行的业务列不可读——审计信息保留在 {@code sys_oper_log}。
 *
 * @author shang
 */
public final class LogicalDeleteHelper {

    private static final String SUFFIX_PREFIX = "_d";

    private LogicalDeleteHelper() {
    }

    /**
     * 生成删除后的唯一列值。
     *
     * @param original 原值（如 username / role_key / dept_name / menu_name / tenant_code）
     * @param pk       该行主键（全局唯一 → 后缀唯一 → 永不冲突）
     * @param maxLen   列宽（字符数，MySQL utf8mb4 的 varchar(n) 即 n 个字符）
     */
    public static String deletedValue(String original, long pk, int maxLen) {
        String suffix = SUFFIX_PREFIX + String.format("%07d", pk);
        if (maxLen <= suffix.length()) {
            // 列宽过小（不应出现）：退化为纯后缀的尾部
            return suffix.substring(suffix.length() - Math.max(1, maxLen));
        }
        String head = original == null ? "" : original;
        int keep = maxLen - suffix.length();
        if (head.length() > keep) {
            head = head.substring(0, keep);
        }
        return head + suffix;
    }

    /** 常见列宽常量，避免调用方散落魔法数字 */
    public static final class MaxLen {
        public static final int USERNAME = 30;
        public static final int ROLE_KEY = 100;
        public static final int ROLE_NAME = 30;
        public static final int DEPT_NAME = 30;
        public static final int MENU_NAME = 50;
        public static final int TENANT_CODE = 20;
        public static final int TENANT_NAME = 60;
        public static final int PRODUCT_CODE = 30;
        public static final int DICT_TYPE = 100;
        public static final int DICT_VALUE = 100;

        private MaxLen() {
        }
    }
}
