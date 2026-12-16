package com.mt.system.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 登录请求。字段约束与 PRD 字段级需求逐字一致。
 *
 * @author shang
 */
@Data
public class LoginReq {

    @NotBlank(message = "租户编码不能为空")
    @Pattern(regexp = "^[A-Za-z0-9_]{4,20}$", message = "租户编码需为 4–20 位字母、数字或下划线")
    private String tenantCode;

    @NotBlank(message = "账号不能为空")
    @Size(min = 3, max = 30, message = "账号需为 3–30 位字母、数字或下划线")
    private String username;

    @NotBlank(message = "密码不能为空")
    @Size(min = 8, max = 20, message = "密码需为 8-20 位且同时包含字母和数字")
    private String password;

    /** captcha.enabled=true 时必填 */
    private String captchaKey;

    /** captcha.enabled=true 时必填 */
    private String captchaCode;
}
