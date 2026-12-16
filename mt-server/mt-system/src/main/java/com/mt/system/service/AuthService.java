package com.mt.system.service;

import com.mt.framework.core.BizException;
import com.mt.framework.core.ErrorCode;
import com.mt.framework.core.MtConstants;
import com.mt.framework.security.AuthProperties;
import com.mt.framework.security.CaptchaService;
import com.mt.framework.security.LoginFailGuard;
import com.mt.framework.security.SessionInfo;
import com.mt.framework.security.SessionService;
import com.mt.framework.security.TenantRuntimeConfig;
import com.mt.framework.spi.LoginAccount;
import com.mt.framework.spi.UserAccountProvider;
import com.mt.framework.tenant.TenantContext;
import com.mt.system.dto.LoginReq;
import com.mt.system.dto.LoginResp;
import com.mt.system.entity.SysUser;
import com.mt.system.mapper.SysUserMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;

/**
 * 登录服务。
 * <p>
 * 校验顺序：
 * 验证码 → 锁定检查 → 用户查询 → 密码 → 租户状态 → 账号状态 → 建会话。
 * <p>
 * 安全要点：
 * <ul>
 * <li>租户不存在 / 账号不存在 / 密码错误 → <b>同一</b> {@code A0233} 与同一文案（不暴露租户是否存在）；</li>
 * <li>锁定期间<b>不校验密码</b>（防通过响应差异探测）；</li>
 * <li>租户编码不存在<b>不计数</b>。</li>
 * </ul>
 *
 * @author shang
 */
@Slf4j
@Service
public class AuthService {

    private final UserAccountProvider userAccountProvider;
    private final CaptchaService captchaService;
    private final LoginFailGuard loginFailGuard;
    private final SessionService sessionService;
    private final TenantRuntimeConfig tenantRuntimeConfig;
    private final PasswordEncoder passwordEncoder;
    private final SysUserMapper userMapper;
    private final AuthProperties authProperties;
    private final com.mt.framework.spi.AuditSink auditSink;

    public AuthService(UserAccountProvider userAccountProvider,
                       CaptchaService captchaService,
                       LoginFailGuard loginFailGuard,
                       SessionService sessionService,
                       TenantRuntimeConfig tenantRuntimeConfig,
                       PasswordEncoder passwordEncoder,
                       SysUserMapper userMapper,
                       AuthProperties authProperties,
                       com.mt.framework.spi.AuditSink auditSink) {
        this.userAccountProvider = userAccountProvider;
        this.captchaService = captchaService;
        this.loginFailGuard = loginFailGuard;
        this.sessionService = sessionService;
        this.tenantRuntimeConfig = tenantRuntimeConfig;
        this.passwordEncoder = passwordEncoder;
        this.userMapper = userMapper;
        this.authProperties = authProperties;
        this.auditSink = auditSink;
    }

    /**
     * 登录入口：包一层登录日志（F-50）——成功与失败都记，且失败日志不影响主流程。
     */
    public LoginResp login(LoginReq req, String loginIp, String userAgent) {
        long[] tenantRef = {0L};
        try {
            LoginResp resp = doLogin(req, loginIp, userAgent, tenantRef);
            writeLoginLog(tenantRef[0], resp.getUsername(), loginIp, userAgent, "0", "登录成功");
            return resp;
        } catch (BizException e) {
            String msg = e.getErrorCode().getCode() + " " + e.getMessage();
            // 租户无法识别时 tenant_id=0 且标注（F-50 规则 2）
            String finalMsg = tenantRef[0] == 0L ? msg + "（租户未识别）" : msg;
            writeLoginLog(tenantRef[0], req.getUsername(), loginIp, userAgent, "1", finalMsg);
            throw e;
        }
    }

    private LoginResp doLogin(LoginReq req, String loginIp, String userAgent, long[] tenantRef) {
        String tenantCode = req.getTenantCode().trim();
        String username = req.getUsername().trim();

        // ① 租户解析（sys_tenant 为租户拦截器忽略表，无需上下文）
        LoginAccount account = userAccountProvider.loadForLogin(tenantCode, username);
        if (account.tenantFound()) {
            tenantRef[0] = account.tenantId();
        }

        // ② 验证码（租户已识别时用租户配置，否则用平台默认）
        boolean captchaEnabled = account.tenantFound()
                ? tenantRuntimeConfig.captchaEnabled(account.tenantId())
                : authProperties.isCaptchaEnabled();
        if (captchaEnabled && !captchaService.validate(req.getCaptchaKey(), req.getCaptchaCode())) {
            throw new BizException(ErrorCode.CAPTCHA_INVALID);
        }

        // ③ 锁定检查（仅当租户已识别）
        if (account.tenantFound()) {
            long remainMinutes = loginFailGuard.lockedRemainMinutes(account.tenantId(), username);
            if (remainMinutes > 0) {
                throw new BizException(ErrorCode.ACCOUNT_LOCKED, remainMinutes);
            }
        }

        // ④ 租户不存在：与密码错误同码同文案，且不计数
        if (!account.tenantFound() || !account.userFound()) {
            log.info("登录失败（租户或账号不存在）：tenantCode={}, username={}, ip={}", tenantCode, username, loginIp);
            throw new BizException(ErrorCode.BAD_CREDENTIALS);
        }

        // ⑤ 密码校验
        if (!passwordEncoder.matches(req.getPassword(), account.password())) {
            loginFailGuard.onFailure(account.tenantId(), username,
                    tenantRuntimeConfig.loginFailMax(account.tenantId()),
                    tenantRuntimeConfig.lockMinutes(account.tenantId()));
            log.info("登录失败（密码错误）：tenantId={}, username={}, ip={}", account.tenantId(), username, loginIp);
            throw new BizException(ErrorCode.BAD_CREDENTIALS);
        }

        // ⑥ 租户状态
        if (account.tenantDisabled()) {
            throw new BizException(ErrorCode.TENANT_DISABLED);
        }

        // ⑦ 账号状态
        if (account.userDisabled()) {
            throw new BizException(ErrorCode.ACCOUNT_DISABLED);
        }

        // ⑧ 建会话
        long tenantId = account.tenantId();
        boolean platformAdmin = tenantId == MtConstants.PLATFORM_TENANT_ID
                && userAccountProvider.isPlatformSuperAdmin(tenantId, account.userId());

        SessionInfo session = SessionInfo.builder()
                .ownerTenantId(tenantId)
                .currentTenantId(tenantId)
                .userId(account.userId())
                .username(account.username())
                .nickname(account.nickname())
                .tenantCode(account.tenantCode())
                .tenantName(account.tenantName())
                .deptId(account.deptId())
                .deptName(account.deptName())
                .loginIp(loginIp)
                .userAgent(userAgent)
                .platformAdmin(platformAdmin)
                .build();

        int timeout = tenantRuntimeConfig.sessionTimeoutSeconds(tenantId);
        int maxConcurrent = tenantRuntimeConfig.maxConcurrentSessions(tenantId);
        sessionService.create(session, timeout, maxConcurrent);

        // ⑨ 清零失败计数 + 回写登录信息
        loginFailGuard.onSuccess(tenantId, username);
        TenantContext.runAs(tenantId, account.userId(),
                () -> userMapper.updateLoginInfo(account.userId(), loginIp, LocalDateTime.now()));

        log.info("登录成功：tenantId={}, userId={}, username={}, sessionId={}",
                tenantId, account.userId(), username, session.getSessionId());

        return LoginResp.builder()
                .sessionId(session.getSessionId())
                .userId(account.userId())
                .username(account.username())
                .nickname(account.nickname())
                .avatar(account.avatar())
                .tenantId(tenantId)
                .tenantCode(account.tenantCode())
                .tenantName(account.tenantName())
                .currentTenantId(session.getCurrentTenantId())
                .isPlatformAdmin(platformAdmin)
                .expireSeconds(timeout)
                .build();
    }

    /**
     * 读取当前租户上下文内用户头像（/auth/me 顶栏展示用）。
     */
    public String loadAvatar(long userId) {
        SysUser user = userMapper.selectById(userId);
        return user == null ? null : user.getAvatar();
    }

    /** 异步写登录日志（F-50）：失败只记 ERROR，不阻塞登录 */
    private void writeLoginLog(long tenantId, String username, String ip, String userAgent,
                               String status, String msg) {
        try {
            auditSink.saveLoginLogAsync(new com.mt.framework.spi.LoginLogRecord(
                    tenantId,
                    username == null ? "-" : username,
                    ip == null ? "-" : ip,
                    "未知",
                    resolveBrowser(userAgent),
                    resolveOs(userAgent),
                    status,
                    msg,
                    LocalDateTime.now()));
        } catch (Throwable t) {
            log.error("登录日志写入失败（已降级，不影响登录）：username={}", username, t);
        }
    }

    private static String resolveBrowser(String userAgent) {
        if (userAgent == null || userAgent.isBlank()) {
            return "未知";
        }
        String ua = userAgent.toLowerCase();
        if (ua.contains("edg")) {
            return "Edge";
        }
        if (ua.contains("chrome")) {
            return "Chrome";
        }
        if (ua.contains("firefox")) {
            return "Firefox";
        }
        if (ua.contains("safari")) {
            return "Safari";
        }
        return "未知";
    }

    private static String resolveOs(String userAgent) {
        if (userAgent == null || userAgent.isBlank()) {
            return "未知";
        }
        String ua = userAgent.toLowerCase();
        if (ua.contains("windows")) {
            return "Windows";
        }
        if (ua.contains("mac os")) {
            return "macOS";
        }
        if (ua.contains("linux")) {
            return "Linux";
        }
        if (ua.contains("android")) {
            return "Android";
        }
        if (ua.contains("iphone") || ua.contains("ipad")) {
            return "iOS";
        }
        return "未知";
    }
}
