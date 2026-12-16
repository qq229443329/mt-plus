package com.mt.system.controller;

import com.mt.framework.core.PageResult;
import com.mt.framework.log.BusinessType;
import com.mt.framework.log.OperLog;
import com.mt.framework.core.R;
import com.mt.framework.security.RequiresPerm;
import com.mt.system.dto.UserDtos;
import com.mt.system.dto.UserQuery;
import com.mt.system.service.UserService;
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

import java.util.Map;

/**
 * 用户管理。
 * <p>
 * 所有单条读写接口都先经 {@code OwnershipChecker}（先查后写）
 * 跨租户 → {@code A0302}，数据范围外 → {@code A0304}。
 *
 * @author shang
 */
@Tag(name = "05-用户管理", description = "用户 CRUD / 启停 / 重置密码 / 分配角色")
@RestController
@RequestMapping("/api/system/user")
public class UserController {

    private final UserService userService;

    public UserController(UserService userService) {
        this.userService = userService;
    }

    @Operation(summary = "用户分页查询（F-21）",
            description = "权限码：system:user:list；受数据范围约束（列表静默过滤）")
    @RequiresPerm("system:user:list")
    @GetMapping("/page")
    public R<PageResult<UserDtos.Resp>> page(UserQuery query) {
        return R.ok(userService.page(query));
    }

    @Operation(summary = "用户详情（F-28）", description = "权限码：system:user:query；范围外 A0304、跨租户 A0302")
    @RequiresPerm("system:user:query")
    @GetMapping("/{userId}")
    public R<UserDtos.DetailResp> detail(@PathVariable long userId) {
        return R.ok(userService.detail(userId));
    }

    @Operation(summary = "新增用户（F-22）", description = "权限码：system:user:add；tenant_id 由会话强制填充")
    @RequiresPerm("system:user:add")
    @OperLog(title = "用户管理", businessType = BusinessType.INSERT)
    @PostMapping
    public R<Map<String, Object>> create(@Valid @RequestBody UserDtos.CreateReq req) {
        return R.ok(userService.create(req));
    }

    @Operation(summary = "编辑用户（F-23）", description = "权限码：system:user:edit；username 不可改（A0205）")
    @RequiresPerm("system:user:edit")
    @OperLog(title = "用户管理", businessType = BusinessType.UPDATE)
    @PutMapping
    public R<Void> update(@Valid @RequestBody UserDtos.UpdateReq req) {
        userService.update(req);
        return R.ok();
    }

    @Operation(summary = "用户启用/停用（F-24）", description = "权限码：system:user:status；停用立即删除全部会话")
    @RequiresPerm("system:user:status")
    @OperLog(title = "用户管理", businessType = BusinessType.STATUS)
    @PutMapping("/status")
    public R<Void> updateStatus(@Valid @RequestBody UserDtos.StatusReq req) {
        userService.updateStatus(req);
        return R.ok();
    }

    @Operation(summary = "重置密码（F-25）", description = "权限码：system:user:resetPwd；重置后删除该用户全部会话")
    @RequiresPerm("system:user:resetPwd")
    @OperLog(title = "用户管理", businessType = BusinessType.UPDATE)
    @PutMapping("/{userId}/password")
    public R<Void> resetPassword(@PathVariable long userId,
                                 @Valid @RequestBody UserDtos.ResetPwdReq req) {
        userService.resetPassword(userId, req);
        return R.ok();
    }

    @Operation(summary = "分配角色（F-26）", description = "权限码：system:user:assignRole；全量覆盖，≤5 秒生效")
    @RequiresPerm("system:user:assignRole")
    @OperLog(title = "用户管理", businessType = BusinessType.GRANT)
    @PutMapping("/{userId}/roles")
    public R<Map<String, Object>> assignRoles(@PathVariable long userId,
                                              @RequestBody UserDtos.AssignRoleReq req) {
        return R.ok(userService.assignRoles(userId, req));
    }

    @Operation(summary = "用户逻辑删除（F-27）", description = "权限码：system:user:remove；需已停用")
    @RequiresPerm("system:user:remove")
    @OperLog(title = "用户管理", businessType = BusinessType.DELETE)
    @DeleteMapping("/{userId}")
    public R<Void> remove(@PathVariable long userId) {
        userService.remove(userId);
        return R.ok();
    }
}
