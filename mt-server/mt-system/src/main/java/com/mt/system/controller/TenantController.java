package com.mt.system.controller;

import com.mt.framework.core.PageResult;
import com.mt.framework.log.BusinessType;
import com.mt.framework.log.OperLog;
import com.mt.framework.core.R;
import com.mt.framework.security.RequiresPerm;
import com.mt.system.dto.TenantDtos;
import com.mt.system.dto.TenantQuery;
import com.mt.system.service.TenantService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 租户管理。仅平台管理员可用（权限码见各方法）。
 *
 * @author shang
 */
@Tag(name = "03-租户管理", description = "租户 CRUD / 启停 / 参数配置")
@RestController
@RequestMapping("/api/system/tenant")
public class TenantController {

    private final TenantService tenantService;

    public TenantController(TenantService tenantService) {
        this.tenantService = tenantService;
    }

    @Operation(summary = "租户分页查询（F-01）", description = "权限码：system:tenant:list；平台租户置顶且带 userCount")
    @RequiresPerm("system:tenant:list")
    @GetMapping("/page")
    public R<PageResult<TenantDtos.Resp>> page(TenantQuery query) {
        return R.ok(tenantService.page(query));
    }

    @Operation(summary = "可切换租户下拉（F-07 辅助）", description = "权限码：system:tenant:list")
    @RequiresPerm("system:tenant:list")
    @GetMapping("/options")
    public R<List<TenantDtos.OptionResp>> options() {
        return R.ok(tenantService.options());
    }

    @Operation(summary = "租户详情（F-08）", description = "权限码：system:tenant:query")
    @RequiresPerm("system:tenant:query")
    @GetMapping("/{tenantId}")
    public R<TenantDtos.DetailResp> detail(@PathVariable long tenantId) {
        return R.ok(tenantService.detail(tenantId));
    }

    @Operation(summary = "新增租户（F-02）",
            description = "权限码：system:tenant:add；同事务复制 63 菜单 + 3 角色 + 65 行模板授权（seed v1.2）")
    @RequiresPerm("system:tenant:add")
    @OperLog(title = "租户管理", businessType = BusinessType.INSERT)
    @PostMapping
    public R<Map<String, Object>> create(@Valid @RequestBody TenantDtos.CreateReq req) {
        return R.ok(tenantService.create(req));
    }

    @Operation(summary = "编辑租户（F-03）", description = "权限码：system:tenant:edit；tenantCode 不可改（A0205）")
    @RequiresPerm("system:tenant:edit")
    @com.mt.framework.tenant.AllowTenantIdInBody
    @OperLog(title = "租户管理", businessType = BusinessType.UPDATE)
    @PutMapping
    public R<Void> update(@Valid @RequestBody TenantDtos.UpdateReq req) {
        tenantService.update(req);
        return R.ok();
    }

    @Operation(summary = "租户启用/停用（F-04）", description = "权限码：system:tenant:status")
    @RequiresPerm("system:tenant:status")
    @com.mt.framework.tenant.AllowTenantIdInBody
    @OperLog(title = "租户管理", businessType = BusinessType.STATUS)
    @PutMapping("/status")
    public R<Void> updateStatus(@Valid @RequestBody TenantDtos.StatusReq req) {
        tenantService.updateStatus(req);
        return R.ok();
    }

    @Operation(summary = "租户逻辑删除（F-05）", description = "权限码：system:tenant:remove；需已停用且无用户")
    @RequiresPerm("system:tenant:remove")
    @OperLog(title = "租户管理", businessType = BusinessType.DELETE)
    @DeleteMapping("/{tenantId}")
    public R<Void> remove(@PathVariable long tenantId) {
        tenantService.remove(tenantId);
        return R.ok();
    }

    @Operation(summary = "读取租户参数（F-06）", description = "权限码：system:tenant:config")
    @RequiresPerm("system:tenant:config")
    @GetMapping("/{tenantId}/config")
    public R<TenantDtos.ConfigResp> getConfig(@PathVariable long tenantId) {
        return R.ok(tenantService.getConfig(tenantId));
    }

    @Operation(summary = "保存租户参数（F-06）", description = "权限码：system:tenant:config；保存后对已登录会话立即生效")
    @RequiresPerm("system:tenant:config")
    @OperLog(title = "租户管理", businessType = BusinessType.UPDATE)
    @PutMapping("/{tenantId}/config")
    public R<Map<String, String>> saveConfig(@PathVariable long tenantId,
                                             @RequestBody TenantDtos.ConfigReq req) {
        return R.ok(tenantService.saveConfig(tenantId, req));
    }

    @Operation(summary = "预览菜单同步差异",
            description = "权限码：system:tenant:edit；对比平台模板与租户副本，返回缺失/一致/差异及租户独有菜单")
    @RequiresPerm("system:tenant:edit")
    @GetMapping("/{tenantId}/menu-sync/preview")
    public R<TenantDtos.MenuSyncPreviewResp> menuSyncPreview(@PathVariable long tenantId) {
        return R.ok(tenantService.previewMenuSync(tenantId));
    }

    @Operation(summary = "执行菜单同步（勾选）",
            description = "权限码：system:tenant:edit；仅同步请求中的模板 menuId（自动含祖先），不删除租户自创菜单")
    @RequiresPerm("system:tenant:edit")
    @OperLog(title = "租户管理", businessType = BusinessType.UPDATE)
    @PostMapping("/{tenantId}/menu-sync")
    public R<TenantDtos.SyncMenusResp> menuSyncApply(@PathVariable long tenantId,
                                                     @RequestBody TenantDtos.MenuSyncApplyReq req) {
        return R.ok(tenantService.applyMenuSync(tenantId, req));
    }
}
