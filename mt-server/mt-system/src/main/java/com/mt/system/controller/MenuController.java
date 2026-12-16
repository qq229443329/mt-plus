package com.mt.system.controller;

import com.mt.framework.log.BusinessType;
import com.mt.framework.log.OperLog;
import com.mt.framework.core.R;
import com.mt.framework.security.RequiresPerm;
import com.mt.system.dto.MenuDtos;
import com.mt.system.service.MenuService;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 菜单管理。
 *
 * @author shang
 */
@Tag(name = "07-菜单管理", description = "菜单树（含 tenantId）/ 新增编辑 / 删除")
@RestController
@RequestMapping("/api/system/menu")
public class MenuController {

    private final MenuService menuService;

    public MenuController(MenuService menuService) {
        this.menuService = menuService;
    }

    @Operation(summary = "菜单树查询（F-36）",
            description = "权限码：system:menu:list；含 F 按钮节点；每个节点返回 tenantId（0=平台模板）")
    @RequiresPerm("system:menu:list")
    @GetMapping("/tree")
    public R<List<MenuDtos.NodeResp>> tree(@RequestParam(required = false) String menuName,
                                           @RequestParam(required = false) String status) {
        return R.ok(menuService.tree(menuName, status));
    }

    @Operation(summary = "菜单详情（F-37/F-38 回显）", description = "权限码：system:menu:list")
    @RequiresPerm("system:menu:list")
    @GetMapping("/{menuId}")
    public R<MenuDtos.NodeResp> detail(@PathVariable long menuId) {
        return R.ok(menuService.detail(menuId));
    }

    @Operation(summary = "新增菜单（F-37）", description = "权限码：system:menu:add；perms 租户内唯一")
    @RequiresPerm("system:menu:add")
    @OperLog(title = "菜单管理", businessType = BusinessType.INSERT)
    @PostMapping
    public R<Map<String, Object>> create(@Valid @RequestBody MenuDtos.CreateReq req) {
        return R.ok(menuService.create(req));
    }

    @Operation(summary = "编辑菜单（F-38）",
            description = "权限码：system:menu:edit；有子节点不可改类型；perms 变更立即失效权限缓存")
    @RequiresPerm("system:menu:edit")
    @OperLog(title = "菜单管理", businessType = BusinessType.UPDATE)
    @PutMapping
    public R<Void> update(@Valid @RequestBody MenuDtos.UpdateReq req) {
        menuService.update(req);
        return R.ok();
    }

    @Operation(summary = "删除菜单（F-39）", description = "权限码：system:menu:remove；有子节点 A0204；模板节点 A0305")
    @RequiresPerm("system:menu:remove")
    @OperLog(title = "菜单管理", businessType = BusinessType.DELETE)
    @DeleteMapping("/{menuId}")
    public R<Map<String, Object>> remove(@PathVariable long menuId) {
        return R.ok(menuService.remove(menuId));
    }
}
