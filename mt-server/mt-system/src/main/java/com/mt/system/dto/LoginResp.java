package com.mt.system.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Builder;
import lombok.Data;

/**
 * 登录响应：包含会话与用户基础信息；
 * <b>不包含</b>密码、菜单、权限码。
 *
 * @author shang
 */
@Data
@Builder
public class LoginResp {

    private String sessionId;

    private long userId;

    private String username;

    private String nickname;

    /** 头像地址 */
    private String avatar;

    /** 用户归属租户 */
    private long tenantId;

    private String tenantCode;

    private String tenantName;

    /** 当前操作租户 */
    private long currentTenantId;

    /** 契约字段名固定为 isPlatformAdmin（Lombok 布尔 getter 默认会生成 platformAdmin，故显式指定） */
    @JsonProperty("isPlatformAdmin")
    private boolean isPlatformAdmin;

    /** 会话 TTL（秒） */
    private int expireSeconds;
}
