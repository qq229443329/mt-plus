package com.mt.framework.tenant;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 允许请求体携带 {@code tenantId}（豁免 {@link TenantIdGuardAdvice} 的防篡改校验）。
 * <p>
 * <b>唯一合法用途</b>：跨租户切换—— 该接口的 {@code tenantId} 是
 * <b>要切换到的目标租户</b>，天然与"当前租户"不同，若不过滤会被防篡改误判成 {@code A0220}。
 * <p>
 * 使用限制：只允许标在"切换类"接口上；标在普通写接口上等于打开伪造租户的大门。
 *
 * @author shang
 */
@Documented
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface AllowTenantIdInBody {
}
