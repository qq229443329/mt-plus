package com.mt.system.controller;

import com.mt.framework.core.R;
import com.mt.framework.log.BusinessType;
import com.mt.framework.log.OperLog;
import com.mt.framework.security.RequiresPerm;
import com.mt.system.dto.ProfileDtos;
import com.mt.system.service.ProfileService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 个人中心。
 * <p>
 * 目标用户恒为<b>当前会话本人</b>，接口不接受任何 userId 入参 —— 从形状上杜绝越权。
 *
 * @author shang
 */
@Tag(name = "02-个人中心", description = "本人资料查看/修改、本人改密（F-16、F-17）")
@RestController
@RequestMapping("/api/profile")
public class ProfileController {

    private final ProfileService profileService;

    public ProfileController(ProfileService profileService) {
        this.profileService = profileService;
    }

    @Operation(summary = "查询本人资料（F-17，P1）", description = "权限码：system:profile:query")
    @RequiresPerm("system:profile:query")
    @GetMapping
    public R<ProfileDtos.Resp> me() {
        return R.ok(profileService.me());
    }

    @Operation(summary = "修改本人资料（F-17，P2）",
            description = "权限码：system:profile:edit；username/deptId/roleIds 出现即 A0205")
    @RequiresPerm("system:profile:edit")
    @OperLog(title = "个人中心", businessType = BusinessType.UPDATE)
    @PutMapping
    public R<Void> update(@Valid @RequestBody ProfileDtos.UpdateReq req) {
        profileService.update(req);
        return R.ok();
    }

    @Operation(summary = "修改本人密码（F-16，P3）",
            description = "无权限码（任何有效会话可访问）；成功后删除本用户除当前会话外的全部会话")
    @OperLog(title = "个人中心", businessType = BusinessType.UPDATE)
    @PutMapping("/password")
    public R<Void> changePassword(@Valid @RequestBody ProfileDtos.PasswordReq req) {
        profileService.changePassword(req);
        return R.ok();
    }
}
