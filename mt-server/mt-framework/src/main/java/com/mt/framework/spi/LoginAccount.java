package com.mt.framework.spi;

/**
 * 登录查询结果（tenantCode + username 定位）。
 * <p>
 * framework 不依赖 system 实体，所有跨模块数据通过本类 record 传递。
 *
 * @author shang
 */
public record LoginAccount(
        /** 租户是否存在（del_flag=0） */
        boolean tenantFound,
        long tenantId,
        String tenantCode,
        String tenantName,
        /** 租户状态：0=启用、1=停用 */
        String tenantStatus,
        /** 用户是否存在（del_flag=0） */
        boolean userFound,
        long userId,
        String username,
        String nickname,
        /** BCrypt 摘要 */
        String password,
        /** 用户状态：0=正常、1=停用 */
        String userStatus,
        Long deptId,
        String deptName,
        String avatar
) {

    public static LoginAccount tenantNotFound(String tenantCode) {
        return new LoginAccount(false, 0L, tenantCode, null, null,
                false, 0L, null, null, null, null, null, null, null);
    }

    public boolean tenantDisabled() {
        return tenantFound && !"0".equals(tenantStatus);
    }

    public boolean userDisabled() {
        return userFound && !"0".equals(userStatus);
    }
}
