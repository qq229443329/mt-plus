package com.mt.system.controller;

import com.mt.framework.core.ErrorCode;
import com.mt.framework.core.MtConstants;
import com.mt.framework.core.R;
import com.mt.framework.log.BusinessType;
import com.mt.framework.log.OperLog;
import com.mt.framework.security.AuthProperties;
import com.mt.framework.security.CaptchaService;
import com.mt.framework.security.DataScopeMerger;
import com.mt.framework.security.PermissionService;
import com.mt.framework.security.RequiresPerm;
import com.mt.framework.security.SessionInfo;
import com.mt.framework.security.SessionService;
import com.mt.framework.spi.MenuItem;
import com.mt.framework.spi.PermissionDataProvider;
import com.mt.framework.spi.RoleScope;
import com.mt.framework.tenant.TenantContext;
import com.mt.framework.tenant.TenantInfo;
import com.mt.system.dto.CaptchaResp;
import com.mt.system.dto.LoginReq;
import com.mt.system.dto.LoginResp;
import com.mt.system.dto.MeResp;
import com.mt.system.dto.RouterNode;
import com.mt.system.dto.TenantSwitchReq;
import com.mt.system.service.AuthService;
import com.mt.system.service.RouterAssembler;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 认证接口。
 * <p>
 * 权限码豁免规则：
 * <ul>
 * <li>完全免登录：{@code /captcha}、{@code /login}、{@code /logout}；</li>
 * <li>需登录但免权限码：{@code /me}、{@code /routers}、{@code /perms}。</li>
 * </ul>
 * 免登录由 {@code WebMvcConfig} 的 excludePathPatterns 配置；其余由 {@code AuthInterceptor} 校验会话。
 *
 * @author shang
 */
@Tag(name = "01-认证", description = "验证码 / 登录 / 登出 / 当前用户 / 动态路由 / 权限码集合")
@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService authService;
    private final CaptchaService captchaService;
    private final SessionService sessionService;
    private final PermissionService permissionService;
    private final PermissionDataProvider permissionDataProvider;
    private final AuthProperties authProperties;
    private final com.mt.system.service.TenantSwitchService tenantSwitchService;
    private final com.mt.system.service.TenantService tenantService;

    public AuthController(AuthService authService,
                          CaptchaService captchaService,
                          SessionService sessionService,
                          PermissionService permissionService,
                          PermissionDataProvider permissionDataProvider,
                          AuthProperties authProperties,
                          com.mt.system.service.TenantSwitchService tenantSwitchService,
                          com.mt.system.service.TenantService tenantService) {
        this.authService = authService;
        this.captchaService = captchaService;
        this.sessionService = sessionService;
        this.permissionService = permissionService;
        this.permissionDataProvider = permissionDataProvider;
        this.authProperties = authProperties;
        this.tenantSwitchService = tenantSwitchService;
        this.tenantService = tenantService;
    }

    @Operation(summary = "获取图形验证码（F-09）", description = "无需登录；4 位、120 秒、一次性")
    @GetMapping("/captcha")
    public R<CaptchaResp> captcha() {
        CaptchaService.Captcha captcha = captchaService.generate();
        return R.ok(new CaptchaResp(captcha.enabled(), captcha.captchaKey(),
                captcha.captchaImage(), captcha.expireSeconds()));
    }

    @Operation(summary = "登录页租户品牌", description = "无需登录；按租户编码返回系统名称与 Logo")
    @GetMapping("/branding")
    public R<com.mt.system.dto.TenantDtos.BrandingResp> branding(@RequestParam String tenantCode) {
        return R.ok(tenantService.brandingByTenantCode(tenantCode));
    }

    @Operation(summary = "账号密码登录（F-10）",
            description = "无需登录；租户编码 + 账号 + 密码 + 验证码。成功返回 X-Session-Id 响应头")
    @PostMapping("/login")
    public R<LoginResp> login(@Valid @RequestBody LoginReq req,
                              HttpServletRequest request,
                              HttpServletResponse response) {
        String ip = resolveIp(request);
        String userAgent = request.getHeader("User-Agent");
        LoginResp resp = authService.login(req, ip, userAgent);
        response.setHeader(MtConstants.HEADER_SESSION_ID, resp.getSessionId());
        // BUG-BE-01：下发 HttpOnly 会话 Cookie（整页刷新/F5/新标签页靠它保活）。
        // 用 Spring 的 ResponseCookie 构造，避免手工拼字符串漏 SameSite。
        response.addHeader(HttpHeaders.SET_COOKIE, buildSessionCookie(resp.getSessionId(), -1));
        return R.ok(resp);
    }

    @Operation(summary = "登出（F-12）", description = "无需登录；幂等，重复调用仍返回成功")
    @PostMapping("/logout")
    public R<Void> logout(HttpServletRequest request, HttpServletResponse response) {
        String sessionId = sessionService.resolveSessionId(request);
        sessionService.logout(sessionId);
        // BUG-BE-01：清 Cookie（Max-Age=0）
        response.addHeader(HttpHeaders.SET_COOKIE, buildSessionCookie("", 0));
        return R.ok();
    }

    /**
     * 构造会话 Cookie（tech-spec §7.3）：{@code HttpOnly; Path=/; SameSite=Lax}，
     * HTTPS 部署时按 {@code mt.auth.cookie-secure} 追加 {@code Secure}；{@code Domain} 不设（同源部署）。
     *
     * @param maxAge 秒；{@code -1} = 会话 Cookie（浏览器关闭即失效），{@code 0} = 立即删除
     */
    private String buildSessionCookie(String value, long maxAge) {
        ResponseCookie.ResponseCookieBuilder builder = ResponseCookie
                .from(authProperties.getCookieName(), value)
                .httpOnly(true)
                .path("/")
                .sameSite(authProperties.getCookieSameSite())
                .secure(authProperties.isCookieSecure());
        if (maxAge >= 0) {
            builder.maxAge(maxAge);
        }
        return builder.build().toString();
    }

    @Operation(summary = "当前用户与租户信息（需登录，无权限码）",
            description = "额外返回 roleNames（启用角色名称数组）与 dataScope（合并后的数据范围码 1-5，无角色为 null）")
    @GetMapping("/me")
    public R<MeResp> me(HttpServletRequest request) {
        TenantInfo info = TenantContext.get();
        SessionInfo session = sessionService.find(info.getSessionId());
        long ttl = sessionService.ttlSeconds(info.getSessionId());
        List<RoleScope> scopes = permissionDataProvider.loadRoleScopes(
                info.getCurrentTenantId(), info.getUserId());
        MeResp resp = MeResp.builder()
                .userId(info.getUserId())
                .username(info.getUsername())
                .nickname(session == null ? null : session.getNickname())
                .avatar(authService.loadAvatar(info.getUserId()))
                .ownerTenantId(info.getOwnerTenantId())
                .currentTenantId(info.getCurrentTenantId())
                .tenantCode(session == null ? null : session.getTenantCode())
                .tenantName(session == null ? null : session.getTenantName())
                .deptId(info.getDeptId())
                .deptName(session == null ? null : session.getDeptName())
                .isPlatformAdmin(info.isPlatformAdmin())
                .loginIp(session == null ? null : session.getLoginIp())
                .loginTime(session == null ? null : session.loginTimeText())
                .lastAccessTime(session == null ? null : session.lastAccessTimeText())
                .expireSeconds(ttl < 0 ? authProperties.getDefaultTimeoutSeconds() : ttl)
                .roleNames(DataScopeMerger.roleNames(scopes))
                .dataScope(DataScopeMerger.representativeScope(scopes))
                .build();
        return R.ok(resp);
    }

    @Operation(summary = "动态路由树（F-40，需登录，无权限码）",
            description = "只返回 M/C 节点，绝不返回 F 节点；visible=1 仍下发并由 meta.hidden 标记；"
                    + "平台管理员进入某租户上下文后返回该租户菜单副本的全部 M/C 节点")
    @GetMapping("/routers")
    public R<List<RouterNode>> routers() {
        TenantInfo info = TenantContext.get();
        List<MenuItem> menus = info.isPlatformAdmin()
                // permission-model §2：L1 在租户上下文内默认拥有该租户全部菜单
                ? permissionDataProvider.loadAllMenus(info.getCurrentTenantId())
                : permissionDataProvider.loadUserMenus(info.getCurrentTenantId(), info.getUserId());
        return R.ok(RouterAssembler.assemble(menus));
    }

    @Operation(summary = "权限码集合（F-40/F-41，需登录，无权限码）",
            description = "返回当前用户全部有效权限码；super_admin 返回该租户菜单副本全量权限码")
    @GetMapping("/perms")
    public R<List<String>> perms() {
        TenantInfo info = TenantContext.get();
        Set<String> codes = permissionService.codes(info);
        return R.ok(RouterAssembler.sortedCodes(codes));
    }

    @Operation(summary = "跨租户切换（F-07，A7）",
            description = "权限码：system:tenant:switch（仅平台管理员）。只改会话 currentTenantId，"
                    + "存储键与 ownerTenantId 不变；切换后前端必须重拉 /auth/routers 与 /auth/perms")
    @RequiresPerm("system:tenant:switch")
    @com.mt.framework.tenant.AllowTenantIdInBody
    @OperLog(title = "租户切换", businessType = BusinessType.UPDATE)
    @PostMapping("/tenant/switch")
    public R<Map<String, Object>> switchTenant(@Valid @RequestBody TenantSwitchReq req) {
        return R.ok(tenantSwitchService.switchTo(req.tenantId()));
    }

    @Operation(summary = "退出切换，回到平台上下文（F-07，A8）",
            description = "权限码：system:tenant:switch；已在平台上下文时返回 A0202")
    @RequiresPerm("system:tenant:switch")
    @OperLog(title = "租户切换", businessType = BusinessType.UPDATE)
    @PostMapping("/tenant/switch/exit")
    public R<Map<String, Object>> exitTenantSwitch() {
        return R.ok(tenantSwitchService.exitToPlatform());
    }

    /** 取真实客户端 IP（考虑反向代理头） */
    private String resolveIp(HttpServletRequest request) {        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            int idx = forwarded.indexOf(',');
            return (idx > 0 ? forwarded.substring(0, idx) : forwarded).trim();
        }
        String realIp = request.getHeader("X-Real-IP");
        if (realIp != null && !realIp.isBlank()) {
            return realIp.trim();
        }
        String remote = request.getRemoteAddr();
        return remote == null ? "unknown" : remote;
    }

    /** 供子类/测试引用：默认错误码（避免魔法字符串） */
    static ErrorCode defaultError() {
        return ErrorCode.SYSTEM_ERROR;
    }
}
