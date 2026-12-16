package com.mt.system.controller;

import com.mt.framework.core.R;
import com.mt.framework.log.BusinessType;
import com.mt.framework.log.OperLog;
import com.mt.framework.security.RequiresPerm;
import com.mt.framework.tenant.TenantContext;
import com.mt.system.dto.TenantDtos;
import com.mt.system.service.TenantService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 系统设置：当前操作租户的品牌展示与锁屏策略（每租户一条配置，存 ext_json.config）。
 *
 * @author shang
 */
@Tag(name = "04-系统设置", description = "租户级 Logo / 名称 / 锁屏")
@RestController
@RequestMapping("/api/system/settings")
public class SystemSettingsController {

    private final TenantService tenantService;

    public SystemSettingsController(TenantService tenantService) {
        this.tenantService = tenantService;
    }

    /**
     * 读取当前租户系统设置（仅需登录）。
     * <p>供布局/登录页展示品牌，不要求 {@code system:settings:list}，避免库未迁菜单时 admin 无法拉取配置。</p>
     */
    @Operation(summary = "读取系统设置", description = "需登录、无权限码；按当前操作租户读取")
    @GetMapping
    public R<TenantDtos.SystemSettingsResp> get() {
        long tenantId = TenantContext.requireTenantId();
        return R.ok(tenantService.getSystemSettings(tenantId));
    }

    /**
     * 保存当前租户系统设置。
     */
    @Operation(summary = "保存系统设置", description = "权限码：system:settings:edit")
    @RequiresPerm("system:settings:edit")
    @OperLog(title = "系统设置", businessType = BusinessType.UPDATE)
    @PutMapping
    public R<TenantDtos.SystemSettingsResp> save(@RequestBody TenantDtos.SystemSettingsSaveReq req) {
        long tenantId = TenantContext.requireTenantId();
        return R.ok(tenantService.saveSystemSettings(tenantId, req));
    }
}