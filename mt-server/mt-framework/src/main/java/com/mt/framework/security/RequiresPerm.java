package com.mt.framework.security;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 接口权限码声明。
 * <p>
 * 前端 {@code v-hasPerm} 隐藏按钮只是体验层，<b>不作为安全边界</b>；
 * 后端每个写接口必须声明本注解并由 {@link AuthInterceptor} 独立校验。
 * <p>
 * 多个权限码默认 <b>AND</b> 语义（全部满足才放行）。
 *
 * @author shang
 */
@Documented
@Target({ElementType.METHOD, ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
public @interface RequiresPerm {

    /** 权限码，如 {@code system:user:add} */
    String[] value();
}
