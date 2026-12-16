package com.mt.system.controller;

import com.mt.framework.core.PageResult;
import com.mt.framework.log.BusinessType;
import com.mt.framework.log.OperLog;
import com.mt.framework.core.R;
import com.mt.framework.security.PermissionService;
import com.mt.framework.security.RequiresPerm;
import com.mt.framework.tenant.TenantContext;
import com.mt.system.dto.MonitorDtos;
import com.mt.system.service.MonitorService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 系统监控。
 *
 * @author shang
 */
@Tag(name = "09-系统监控", description = "在线会话（脱敏）/ 强制下线 / 登录日志 / 操作日志")
@RestController
@RequestMapping("/api/monitor")
public class MonitorController {

    private static final String PERM_FORCE_LOGOUT = "monitor:session:forceLogout";

    private final MonitorService monitorService;
    private final PermissionService permissionService;

    public MonitorController(MonitorService monitorService, PermissionService permissionService) {
        this.monitorService = monitorService;
        this.permissionService = permissionService;
    }

    @Operation(summary = "在线会话查询（F-13）",
            description = "权限码：monitor:session:list；sessionId 脱敏，sessionKey 仅在持有 forceLogout 权限时返回")
    @RequiresPerm("monitor:session:list")
    @GetMapping("/session/page")
    public R<PageResult<MonitorDtos.SessionResp>> sessionPage(MonitorDtos.SessionQuery query) {
        boolean canForceLogout = permissionService.has(TenantContext.get(), PERM_FORCE_LOGOUT);
        return R.ok(monitorService.sessionPage(query, canForceLogout));
    }

    @Operation(summary = "强制下线（F-14）",
            description = "权限码：monitor:session:forceLogout；跨租户 A0302，下线自己 A0202")
    @RequiresPerm(PERM_FORCE_LOGOUT)
    @OperLog(title = "在线会话", businessType = BusinessType.FORCE_LOGOUT)
    @DeleteMapping("/session/{sessionKey}")
    public R<Map<String, Object>> forceLogout(@PathVariable String sessionKey) {
        return R.ok(monitorService.forceLogout(sessionKey));
    }

    @Operation(summary = "登录日志查询（F-52）",
            description = "权限码：monitor:loginlog:list；默认最近 7 天，最大跨度 90 天")
    @RequiresPerm("monitor:loginlog:list")
    @GetMapping("/login-log/page")
    public R<PageResult<MonitorDtos.LoginLogResp>> loginLogPage(MonitorDtos.LogQuery query) {
        return R.ok(monitorService.loginLogPage(query));
    }

    @Operation(summary = "操作日志查询（F-52）", description = "权限码：monitor:operlog:list")
    @RequiresPerm("monitor:operlog:list")
    @GetMapping("/oper-log/page")
    public R<PageResult<MonitorDtos.OperLogResp>> operLogPage(MonitorDtos.LogQuery query) {
        return R.ok(monitorService.operLogPage(query));
    }
}
