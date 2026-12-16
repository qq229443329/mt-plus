package com.mt.framework.security;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 认证与会话配置。
 * <p>
 * 这里的值是<b>平台默认值</b>；租户级参数存在 {@code sys_tenant.ext_json.config}
 * 未配置时回落到本类默认值。
 *
 * @author shang
 */
@Data
@Component
@ConfigurationProperties(prefix = "mt.auth")
public class AuthProperties {

    /** 会话传递：请求头名 */
    private String headerName = "Authorization";

    /** 会话传递：请求头前缀（注意末尾空格） */
    private String headerPrefix = "Session ";

    /** 会话传递：Cookie 名（HttpOnly 兜底） */
    private String cookieName = "MT_SID";

    /**
     * Cookie 是否加 {@code Secure}（HTTPS 部署应置 true）。
     * <p>
     * 生产通过 {@code MT_COOKIE_SECURE=true} 打开；HTTP 环境必须为 false，否则浏览器不会回传 Cookie。
     */
    private boolean cookieSecure = false;

    /** Cookie 的 SameSite 策略（tech-spec §7.3 定稿为 Lax） */
    private String cookieSameSite = "Lax";

    /** 默认会话滑动过期秒数（对应参数 session.timeout.seconds） */
    private int defaultTimeoutSeconds = 1800;

    /** 默认同账号最大活跃会话数（对应参数 session.max.concurrent） */
    private int defaultMaxConcurrent = 5;

    /** 默认登录失败锁定阈值（对应参数 login.fail.max） */
    private int defaultLoginFailMax = 5;

    /** 默认锁定时长（分钟，对应参数 login.lock.minutes） */
    private int defaultLockMinutes = 10;

    /** 验证码有效期秒数（F-09：120 秒） */
    private int captchaTtlSeconds = 120;

    /**
     * 会话墓碑 TTL 秒数（D-QA-02）。
     * <p>
     * 默认 = 会话最大存活时长 1800s；<b>必须有限</b>，禁止永久键。
     * 墓碑用于让"停用即删会话"（AC-15-1）与"旧 sessionId 返回 A0236"（AC-15-2）同时成立。
     */
    private int tombstoneSeconds = 1800;

    /** 是否启用图形验证码（对应参数 captcha.enabled） */
    private boolean captchaEnabled = true;

    /** lastAccessTime 回写节流间隔（秒）：避免每请求一次 SET */
    private int lastAccessWriteIntervalSeconds = 60;
}
