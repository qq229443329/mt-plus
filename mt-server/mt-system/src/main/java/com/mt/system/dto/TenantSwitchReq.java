package com.mt.system.dto;

import jakarta.validation.constraints.NotNull;

/**
 * 跨租户切换请求。
 *
 * @author shang
 */
public record TenantSwitchReq(
        @NotNull(message = "目标租户不能为空")
        Long tenantId
) {
}
