package com.mt.system.controller;

import com.mt.framework.log.BusinessType;
import com.mt.framework.log.OperLog;
import com.mt.framework.core.R;
import com.mt.framework.security.RequiresPerm;
import com.mt.system.dto.DeptDtos;
import com.mt.system.service.DeptService;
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
 * 部门管理。
 *
 * @author shang
 */
@Tag(name = "04-部门管理", description = "部门树 / 新增编辑 / 删除")
@RestController
@RequestMapping("/api/system/dept")
public class DeptController {

    private final DeptService deptService;

    public DeptController(DeptService deptService) {
        this.deptService = deptService;
    }

    @Operation(summary = "部门树查询（F-18）", description = "权限码：system:dept:list；含停用节点（disabled=true）")
    @RequiresPerm("system:dept:list")
    @GetMapping("/tree")
    public R<List<DeptDtos.NodeResp>> tree(@RequestParam(required = false) String deptName,
                                           @RequestParam(required = false) String status) {
        return R.ok(deptService.tree(deptName, status));
    }

    @Operation(summary = "部门详情（F-19 回显）", description = "权限码：system:dept:list")
    @RequiresPerm("system:dept:list")
    @GetMapping("/{deptId}")
    public R<DeptDtos.DetailResp> detail(@PathVariable long deptId) {
        return R.ok(deptService.detail(deptId));
    }

    @Operation(summary = "新增部门（F-19）", description = "权限码：system:dept:add；服务端计算 ancestors")
    @RequiresPerm("system:dept:add")
    @OperLog(title = "部门管理", businessType = BusinessType.INSERT)
    @PostMapping
    public R<Map<String, Object>> create(@Valid @RequestBody DeptDtos.CreateReq req) {
        return R.ok(deptService.create(req));
    }

    @Operation(summary = "编辑部门（F-19）", description = "权限码：system:dept:edit；parentId 变更重算子孙 ancestors 且防环")
    @RequiresPerm("system:dept:edit")
    @OperLog(title = "部门管理", businessType = BusinessType.UPDATE)
    @PutMapping
    public R<Void> update(@Valid @RequestBody DeptDtos.UpdateReq req) {
        deptService.update(req);
        return R.ok();
    }

    @Operation(summary = "删除部门（F-20）", description = "权限码：system:dept:remove；有子部门/有用户则 A0204")
    @RequiresPerm("system:dept:remove")
    @OperLog(title = "部门管理", businessType = BusinessType.DELETE)
    @DeleteMapping("/{deptId}")
    public R<Void> remove(@PathVariable long deptId) {
        deptService.remove(deptId);
        return R.ok();
    }
}
