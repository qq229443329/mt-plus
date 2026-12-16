package com.mt.framework.mybatis;

import com.baomidou.mybatisplus.extension.plugins.handler.MultiDataPermissionHandler;
import com.mt.framework.core.BizException;
import com.mt.framework.core.ErrorCode;
import com.mt.framework.security.DataScopeRule;
import com.mt.framework.security.DataScopeService;
import com.mt.framework.tenant.TenantContext;
import lombok.extern.slf4j.Slf4j;
import net.sf.jsqlparser.expression.Expression;
import net.sf.jsqlparser.parser.CCJSqlParserUtil;
import net.sf.jsqlparser.schema.Table;

import java.util.stream.Collectors;

/**
 * 数据权限 SQL 条件注入。
 * <p>
 * 实现 <b>{@link MultiDataPermissionHandler}</b>（三参，可拿到 {@code Table} 的别名与表名）：
 * <b> 实测修正</b> —— MP 3.5.12 的 {@code DataPermissionHandler} 只有两参、无 {@code Table}。
 * <p>
 * 职责边界：<b>只</b>追加 {@code dept_id}/{@code create_by} 条件；<b>永不</b>追加或删除
 * {@code tenant_id} 条件（那是租户拦截器的职责，两者是 AND 关系）。
 * <p>
 * 安全性：拼进 SQL 的只有 {@code Long} 字面量（部门 ID、用户 ID，均来自数据库）
 * 不存在字符串拼接，因此无 SQL 注入面。
 *
 * @author shang
 */
@Slf4j
public class MtDataPermissionHandler implements MultiDataPermissionHandler {

    private final DataScopeRegistry registry;
    private final org.springframework.beans.factory.ObjectProvider<DataScopeService> dataScopeServiceProvider;

    public MtDataPermissionHandler(DataScopeRegistry registry,
                                       org.springframework.beans.factory.ObjectProvider<DataScopeService> dataScopeServiceProvider) {
        this.registry = registry;
        this.dataScopeServiceProvider = dataScopeServiceProvider;
    }

    /** 延迟获取（避免 MybatisPlusInterceptor ↔ sqlSessionFactory 启动期循环依赖） */
    private DataScopeService dataScopeService() {
        return dataScopeServiceProvider.getObject();
    }

    @Override
    public Expression getSqlSegment(Table table, Expression where, String mappedStatementId) {
        DataScopeMeta meta = registry.resolve(mappedStatementId);
        if (meta == null) {
            // 该方法未声明 @DataScope → 不做数据范围过滤（仅租户隔离）
            return null;
        }
        if (!meta.matches(table)) {
            // 非目标表（如 JOIN 进来的 sys_dept）→ 不注入
            return null;
        }
        if (!TenantContext.isPresent()) {
            // 无租户上下文时租户拦截器会先抛异常，这里不重复处理
            return null;
        }
        DataScopeRule rule = dataScopeService().resolveCurrent();
        if (rule.all()) {
            return null;
        }
        String alias = meta.aliasOf(table);
        String condition = buildCondition(meta, rule, alias, mappedStatementId);
        try {
            return CCJSqlParserUtil.parseCondExpression(condition);
        } catch (Exception e) {
            // 绝不静默放行（否则等于"看起来过滤了其实没过滤"）
            log.error("数据权限条件生成失败：msId={}, condition={}", mappedStatementId, condition, e);
            throw new BizException(ErrorCode.SYSTEM_ERROR,
                    "数据权限条件生成失败：" + mappedStatementId);
        }
    }

    private String buildCondition(DataScopeMeta meta, DataScopeRule rule, String alias, String msId) {
        boolean deptSupported = meta.supportsDeptDimension();
        String deptExpr = deptSupported ? alias + "." + meta.deptColumn() : null;
        String userExpr = alias + "." + meta.userColumn();

        if (!deptSupported) {
            // 本表无部门维度：只能按本人过滤；若连本人维度都没有 → 空集
            if (rule.includeSelf()) {
                log.debug("表不支持部门维度，仅按本人过滤：msId={}, alias={}", msId, alias);
                return userExpr + " = " + rule.userId();
            }
            log.warn("表不支持部门维度且用户无『仅本人』维度，退化为空集：msId={}, alias={}", msId, alias);
            return "1 = 2";
        }

        if (rule.isEmpty()) {
            return "1 = 2";
        }
        String inList = rule.deptIds().stream().map(String::valueOf).collect(Collectors.joining(","));
        if (!rule.deptIds().isEmpty() && rule.includeSelf()) {
            return "(" + deptExpr + " IN (" + inList + ") OR " + userExpr + " = " + rule.userId() + ")";
        }
        if (!rule.deptIds().isEmpty()) {
            return deptExpr + " IN (" + inList + ")";
        }
        return userExpr + " = " + rule.userId();
    }
}
