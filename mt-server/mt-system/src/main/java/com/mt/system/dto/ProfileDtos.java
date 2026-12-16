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
 * 个人中心 DTO。
 *
 * @author shang
 */
public final class ProfileDtos {

    private ProfileDtos() {
    }

    /** P1 响应 */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Resp {
        private Long userId;
        private String username;
        private String nickname;
        private String tenantCode;
        private String tenantName;
        private String deptName;
        private List<String> roleNames;
        private String phone;
        private String email;
        private String gender;
        private String avatar;
        private String loginIp;
        private LocalDateTime loginTime;
    }

    /**
     * P2 请求：只允许改本人资料字段。
     * <p>
     * {@code username}/{@code deptId}/{@code roleIds} 若出现在请求体里 → {@code A0205}（不可自改）。
     */
    public record UpdateReq(
            @NotBlank(message = "昵称不能为空")
            @Size(min = 2, max = 30, message = "昵称长度需为 2–30 个字符")
            String nickname,
            @Pattern(regexp = "^$|^1[3-9]\\d{9}$", message = "请输入正确的手机号")
            String phone,
            @Email(message = "请输入正确的邮箱地址")
            @Size(max = 100, message = "邮箱长度不能超过 100 个字符")
            String email,
            @Pattern(regexp = "^[012]$", message = "性别取值非法")
            String gender,
            @Size(max = 255, message = "头像地址长度不能超过 255 个字符")
            String avatar,
            /** 以下三个仅用于检测"提交了不可改字段" */
            String username,
            Long deptId,
            List<Long> roleIds
    ) {
    }

    /** P3 请求 */
    public record PasswordReq(
            @NotBlank(message = "原密码不能为空")
            String oldPassword,
            @NotBlank(message = "新密码不能为空")
            String newPassword,
            @NotBlank(message = "确认密码不能为空")
            String confirmPassword
    ) {
    }
}
