package com.mt.system.controller;

import com.mt.framework.core.PageResult;
import com.mt.framework.log.BusinessType;
import com.mt.framework.log.OperLog;
import com.mt.framework.core.R;
import com.mt.framework.security.RequiresPerm;
import com.mt.system.dto.RoleDtos;
import com.mt.system.dto.RoleQuery;
import com.mt.system.service.RoleService;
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
 * 角色管理。
 *
 * @author shang
 */
@Tag(name = "06-角色管理", description = "角色 CRUD / 启停 / 菜单授权 / 数据范围")
@RestController
@RequestMapping("/api/system/role")
public class RoleController {

    private final RoleService roleService;

    public RoleController(RoleService roleService) {
        this.roleService = roleService;
    }

    @Operation(summary = "角色分页查询（F-29）", description = "权限码：system:role:list")
    @RequiresPerm("system:role:list")
    @GetMapping("/page")
    public R<PageResult<RoleDtos.Resp>> page(RoleQuery query) {
        return R.ok(roleService.page(query));
    }

    @Operation(summary = "角色下拉（用户表单用）", description = "权限码：system:role:list")
    @RequiresPerm("system:role:list")
    @GetMapping("/options")
    public R<List<RoleDtos.Resp>> options() {
        return R.ok(roleService.options());
    }

    @Operation(summary = "角色详情（F-31 回显）", description = "权限码：system:role:list")
    @RequiresPerm("system:role:list")
    @GetMapping("/{roleId}")
    public R<RoleDtos.DetailResp> detail(@PathVariable long roleId) {
        return R.ok(roleService.detail(roleId));
    }

    @Operation(summary = "新增角色（F-30）", description = "权限码：system:role:add；dataScope 固定为 5")
    @RequiresPerm("system:role:add")
    @OperLog(title = "角色管理", businessType = BusinessType.INSERT)
    @PostMapping
    public R<Map<String, Object>> create(@Valid @RequestBody RoleDtos.CreateReq req) {
        return R.ok(roleService.create(req));
    }

    @Operation(summary = "编辑角色（F-31）", description = "权限码：system:role:edit")
    @RequiresPerm("system:role:edit")
    @OperLog(title = "角色管理", businessType = BusinessType.UPDATE)
    @PutMapping
    public R<Void> update(@Valid @RequestBody RoleDtos.UpdateReq req) {
        roleService.update(req);
        return R.ok();
    }

    @Operation(summary = "角色启用/停用（F-35）", description = "权限码：system:role:status；停用后权限立即失效")
    @RequiresPerm("system:role:status")
    @OperLog(title = "角色管理", businessType = BusinessType.STATUS)
    @PutMapping("/status")
    public R<Void> updateStatus(@Valid @RequestBody RoleDtos.StatusReq req) {
        roleService.updateStatus(req);
        return R.ok();
    }

    @Operation(summary = "删除角色（F-32）", description = "权限码：system:role:remove；删除后回收绑定用户权限")
    @RequiresPerm("system:role:remove")
    @OperLog(title = "角色管理", businessType = BusinessType.DELETE)
    @DeleteMapping("/{roleId}")
    public R<Map<String, Object>> remove(@PathVariable long roleId) {
        return R.ok(roleService.remove(roleId));
    }

    @Operation(summary = "角色已授权菜单（F-33 回显）", description = "权限码：system:role:assignMenu")
    @RequiresPerm("system:role:assignMenu")
    @GetMapping("/{roleId}/menus")
    public R<RoleDtos.MenuAssignResp> getMenus(@PathVariable long roleId) {
        return R.ok(roleService.getMenus(roleId));
    }

    @Operation(summary = "角色菜单与按钮授权（F-33）",
            description = "权限码：system:role:assignMenu；全量覆盖 + 自动补齐祖先链 + 立即失效权限缓存")
    @RequiresPerm("system:role:assignMenu")
    @OperLog(title = "角色管理", businessType = BusinessType.GRANT)
    @PutMapping("/{roleId}/menus")
    public R<RoleDtos.MenuAssignResult> assignMenus(@PathVariable long roleId,
                                                    @RequestBody RoleDtos.AssignMenuReq req) {
        return R.ok(roleService.assignMenus(roleId, req));
    }

    @Operation(summary = "读取角色数据范围（F-34 回显）", description = "权限码：system:role:dataScope")
    @RequiresPerm("system:role:dataScope")
    @GetMapping("/{roleId}/data-scope")
    public R<RoleDtos.DataScopeResp> getDataScope(@PathVariable long roleId) {
        return R.ok(roleService.getDataScope(roleId));
    }

    @Operation(summary = "设置角色数据范围（F-34）",
            description = "权限码：system:role:dataScope；保存后已登录用户的过滤条件立即变化")
    @RequiresPerm("system:role:dataScope")
    @OperLog(title = "角色管理", businessType = BusinessType.GRANT)
    @PutMapping("/{roleId}/data-scope")
    public R<RoleDtos.DataScopeResp> saveDataScope(@PathVariable long roleId,
                                                   @Valid @RequestBody RoleDtos.DataScopeReq req) {
        return R.ok(roleService.saveDataScope(roleId, req));
    }
}
