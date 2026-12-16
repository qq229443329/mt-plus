package com.mt.framework.mybatis;

/**
 * 数据范围注解元数据（启动期由 {@link DataScopeRegistry} 建立）。
 *
 * @param msId MyBatis MappedStatement ID（{@code 接口全名.方法名}）
 * @param targetTable 目标表名（注解显式声明，或由 Mapper 实体泛型推导）
 * @param deptColumn 部门判定列；空串表示本表不支持部门维度
 * @param userColumn 本人判定列
 * @param tableAlias 固定别名；空串表示自动取 SQL 中的别名
 * @param ignoreWhenNoRole 无角色时是否不加条件
 *
 * @author shang
 */
public record DataScopeMeta(
        String msId,
        String targetTable,
        String deptColumn,
        String userColumn,
        String tableAlias,
        boolean ignoreWhenNoRole
) {

    public boolean supportsDeptDimension() {
        return deptColumn != null && !deptColumn.isBlank();
    }

    /**
     * 该表是否需要注入数据范围条件。
     * <p>
     * 规则：显式指定别名 → 只匹配别名；否则按表名（忽略大小写、去反引号）匹配目标表。
     * 这样 JOIN 中的字典表（如 {@code sys_dept}）不会被误注入。
     */
    public boolean matches(net.sf.jsqlparser.schema.Table table) {
        if (table == null) {
            return false;
        }
        if (tableAlias != null && !tableAlias.isBlank()) {
            String alias = table.getAlias() == null ? null : table.getAlias().getName();
            return tableAlias.equalsIgnoreCase(alias);
        }
        if (targetTable == null || targetTable.isBlank()) {
            return false;
        }
        String name = table.getName();
        if (name == null) {
            return false;
        }
        return targetTable.equalsIgnoreCase(name.replace("`", "").trim());
    }

    /** 取用于拼 SQL 的表限定符：固定别名 &gt; SQL 中的别名 &gt; 表名 */
    public String aliasOf(net.sf.jsqlparser.schema.Table table) {
        if (tableAlias != null && !tableAlias.isBlank()) {
            return tableAlias;
        }
        if (table.getAlias() != null && table.getAlias().getName() != null) {
            return table.getAlias().getName();
        }
        return table.getName();
    }
}
