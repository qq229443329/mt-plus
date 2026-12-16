package com.mt.framework.tenant;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 绕过租户隔离。
 * <p>
 * 两种使用模式，权限门槛不同：
 * <table border="1">
 * <caption>使用模式</caption>
 * <tr><th>模式</th><th>用途</th><th>门槛</th></tr>
 * <tr>
 * <td>{@code internalProbe = false}（默认）</td>
 * <td>平台视角：租户列表/详情、跨租户查看日志与会话、租户开通读模板</td>
 * <td><b>必须</b> {@code platformAdmin == true}，否则 {@code A0301}</td>
 * </tr>
 * <tr>
 * <td>{@code internalProbe = true}</td>
 * <td>框架内部的<b>跨租户存在性探测</b>，只用于把"跨租户访问"判定成 {@code A0302}</td>
 * <td>任意已登录用户；<b>返回值绝不可直接回给客户端</b>（只用于抛 {@code A0302}）</td>
 * </tr>
 * </table>
 * <p>
 * <b>为什么需要 internalProbe</b>：{@code A0302}（无权访问其他租户的数据）的判定必须先确认
 * "这条记录存在但不在你的租户"，这个探测本身必须能跨租户读取；若门槛要求平台管理员
 * 普通租户管理员越权时就会错报成 {@code A0301}（ 实测发现的缺陷）。
 * <p>
 * <b>必须标在 Spring Bean 的方法上</b>（Service/专用组件），不得标在 Mapper 接口上——
 * 与 {@code @DS} 同理：MyBatis Mapper 是 MyBatis 生成的代理 Bean，AOP 织入不可靠。
 *
 * @author shang
 */
@Documented
@Target({ElementType.METHOD, ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
public @interface IgnoreTenant {

    /**
     * 是否为框架内部的跨租户存在性探测（跳过 platformAdmin 门槛）。
     * <p>
     * <b>仅供 {@code OwnershipChecker} 的探测链路使用</b>；标在业务查询上会造成越权读取。
     */
    boolean internalProbe() default false;
}
