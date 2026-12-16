package com.mt.framework.spi;

/**
 * 用户账号 SPI（由 mt-system 实现，framework 只依赖本接口 + record）。
 *
 * @author shang
 */
public interface UserAccountProvider {

    /**
     * 按 tenantCode + username 定位登录账号（登录流程专用，可无租户上下文）。
     */
    LoginAccount loadForLogin(String tenantCode, String username);

    /**
     * 按 (tenantId, userId) 查账号状态（鉴权链步骤 4）。
     */
    AccountStatus loadStatus(long tenantId, long userId);

    /**
     * 是否为平台超级管理员（ownerTenantId=0 且拥有 role_key='super_admin' 的启用角色）。
     */
    boolean isPlatformSuperAdmin(long tenantId, long userId);
}
