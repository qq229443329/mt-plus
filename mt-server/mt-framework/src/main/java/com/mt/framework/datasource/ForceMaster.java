package com.mt.framework.datasource;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 强制走主库。
 * <p>
 * 用于"必须读最新值"的查询（如切换租户后重新加载权限、写后立即回读详情）。
 * 事务内本来就走主库，无需标注。
 *
 * @author shang
 */
@Documented
@Target({ElementType.METHOD, ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
public @interface ForceMaster {
}
