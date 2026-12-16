package com.mt.framework.security;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 声明式数据范围注解。
 * <p>
 * 标注位置（优先级：Service 方法 &gt; Mapper 方法）：
 * <ul>
 * <li><b>Mapper 接口方法（主用法）</b>：启动期扫描建立 {@code msId → meta} 映射，handler O(1) 查表；</li>
 * <li>Service 方法：由 {@code DataScopeAspect} 放入 ThreadLocal，handler 优先读 ThreadLocal。</li>
 * </ul>
 * <p>
 * <b>未标注的方法不做数据范围过滤</b>（只做租户隔离）；写操作由业务层"先查后写"保证
 * （{@code OwnershipChecker}），不在 SQL 上注入条件。
 * <p>
 * 声明的列在目标表中不存在 → <b>启动期 fail-fast</b>，运行期兜底 {@code A0100}
 * 绝不静默忽略过滤（否则等于"看起来过滤了其实没过滤"）。
 *
 * @author shang
 */
@Documented
@Target({ElementType.METHOD, ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
public @interface DataScope {

    /** 目标表名；空 = 由 Mapper 的实体泛型推导（{@code BaseMapper<T>} 的 {@code @TableName}） */
    String table() default "";

    /** 部门判定列（默认 dept_id）；空字符串表示"本表不支持部门维度"（2/3/4 退化为空集 1=2） */
    String deptColumn() default "dept_id";

    /** 本人判定列（默认 create_by）；C-03：可配置 */
    String userColumn() default "create_by";

    /** 表别名；空 = 自动取 SQL 中该表的别名，无别名则用表名 */
    String tableAlias() default "";

    /** 无任何启用角色时的行为：false（默认）= 空集 1=2；true = 不加条件（仅平台内部查询可用） */
    boolean ignoreWhenNoRole() default false;
}
