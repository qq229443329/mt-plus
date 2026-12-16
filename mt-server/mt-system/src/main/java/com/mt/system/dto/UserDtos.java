package com.mt.system.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 用户模块 DTO。
 *
 * @author shang
 */
public final class UserDtos {

    private UserDtos() {
    }

    public record CreateReq(
            @NotBlank(message = "账号不能为空")
            @Pattern(regexp = "^[A-Za-z0-9_]{3,30}$", message = "账号需为 3–30 位字母、数字或下划线")
            String username,

            @NotBlank(message = "昵称不能为空")
            @Size(min = 2, max = 30, message = "昵称长度需为 2–30 个字符")
            String nickname,

            @NotBlank(message = "密码不能为空")
            @Pattern(regexp = "^(?=.*[A-Za-z])(?=.*\\d)[\\x21-\\x7E]{8,20}$",
                    message = "密码需为 8-20 位且同时包含字母和数字")
            String password,

            Long deptId,

            List<Long> roleIds,

            @Pattern(regexp = "^$|^1[3-9]\\d{9}$", message = "请输入正确的手机号")
            String phone,

            @Email(message = "请输入正确的邮箱地址")
            @Size(max = 50, message = "邮箱长度不能超过 50 个字符")
            String email,

            @Pattern(regexp = "^[012]$", message = "性别取值非法")
            String gender,

            @Pattern(regexp = "^[01]$", message = "账号状态取值非法")
            String status,

            @Size(max = 500, message = "备注长度不能超过 500 个字符")
            String remark
    ) {
    }

    /** 编辑用户（F-23）：username / tenantId 不可改，出现即 A0205 */
    public record UpdateReq(
            Long userId,
            @NotBlank(message = "昵称不能为空")
            @Size(min = 2, max = 30, message = "昵称长度需为 2–30 个字符")
            String nickname,
            Long deptId,
            @Pattern(regexp = "^$|^1[3-9]\\d{9}$", message = "请输入正确的手机号")
            String phone,
            @Email(message = "请输入正确的邮箱地址")
            @Size(max = 50, message = "邮箱长度不能超过 50 个字符")
            String email,
            @Pattern(regexp = "^[012]$", message = "性别取值非法")
            String gender,
            @Size(max = 500, message = "备注长度不能超过 500 个字符")
            String remark,
            /** 仅用于检测"提交了不可改字段" */
            String username
    ) {
    }

    public record StatusReq(
            Long userId,
            @Pattern(regexp = "^[01]$", message = "账号状态取值非法")
            String status
    ) {
    }

    public record ResetPwdReq(
            @NotBlank(message = "密码不能为空")
            @Pattern(regexp = "^(?=.*[A-Za-z])(?=.*\\d)[\\x21-\\x7E]{8,20}$",
                    message = "密码需为 8-20 位且同时包含字母和数字")
            String password
    ) {
    }

    /** 全量覆盖式角色分配（F-26），可为空数组 */
    public record AssignRoleReq(List<Long> roleIds) {
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Resp {
        private Long userId;
        private String username;
        private String nickname;
        private String deptName;
        private List<String> roleNames;
        private String phone;
        private String status;
        /** 仅平台上下文返回 */
        private String tenantCode;
        private LocalDateTime createTime;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class DetailResp {
        private Long userId;
        private String username;
        private String nickname;
        private Long deptId;
        private String deptName;
        private String phone;
        private String email;
        private String gender;
        private String avatar;
        private String status;
        private String remark;
        private String loginIp;
        private LocalDateTime loginTime;
        private LocalDateTime createTime;
        private List<RoleItem> roles;
    }

    public record RoleItem(Long roleId, String roleName, String roleKey) {
    }
}
