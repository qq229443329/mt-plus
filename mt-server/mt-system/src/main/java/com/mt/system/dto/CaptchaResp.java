package com.mt.system.dto;

/**
 * 图形验证码响应。
 * <p>
 * {@code enabled=false} 时 {@code captchaKey}/{@code captchaImage} 为 null，登录时跳过校验。
 *
 * @author shang
 */
public record CaptchaResp(
        boolean enabled,
        String captchaKey,
        String captchaImage,
        int expireSeconds
) {
}
