package com.mt.framework.mybatis;

import com.baomidou.mybatisplus.extension.plugins.handler.TenantLineHandler;
import com.mt.framework.core.MtConstants;
import com.mt.framework.tenant.TenantContext;
import com.mt.framework.tenant.TenantContextMissingException;
import net.sf.jsqlparser.expression.Expression;
import net.sf.jsqlparser.expression.LongValue;
import org.springframework.stereotype.Component;

/**
 * 租户拦截处理器。
 * <p>
 * 职责边界：<b>只</b>加 {@code tenant_id} 条件、INSERT 补 {@code tenant_id} 列；
 * <b>不加</b>任何 {@code dept_id}/{@code create_by} 条件（那是数据权限拦截器的职责）。
 * <p>
 * 忽略表清单（定死）：
 * <ul>
 * <li>{@code sys_tenant} —— 恒忽略（它是租户主表，无 tenant_id 列）；</li>
 * <li>平台上下文的 {@code @IgnoreTenant} 方法 —— 动态忽略；</li>
 * <li><b>日志表不忽略</b>：{@code sys_login_log}/{@code sys_oper_log} 必须注入租户条件
 * 否则租户管理员会看到其它租户日志。</li>
 * </ul>
 *
 * @author shang
 */
@Component
public class MtTenantLineHandler implements TenantLineHandler {

    @Override
    public Expression getTenantId() {
        if (!TenantContext.isPresent()) {
            throw new TenantContextMissingException(
                    "租户上下文缺失：禁止在无租户上下文时执行带租户隔离的 SQL（F-49 规则 2）");
        }
        return new LongValue(TenantContext.requireTenantId());
    }

    @Override
    public String getTenantIdColumn() {
        return MtConstants.TENANT_ID_COLUMN;
    }

    @Override
    public boolean ignoreTable(String tableName) {
        if (tableName == null) {
            return false;
        }
        String normalized = tableName.replace("`", "").trim().toLowerCase();
        if (MtConstants.TABLE_SYS_TENANT.equals(normalized)) {
            return true;
        }
        return TenantContext.isIgnoreTenant();
    }
}
