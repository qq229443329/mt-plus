package com.mt.framework.spi;

/**
 * 用户状态快照（鉴权链步骤 4：账号停用/删除 → A0236）。
 *
 * @author shang
 */
public record AccountStatus(
        boolean exists,
        /** 0=正常、1=停用 */
        String status,
        /** 0=正常、2=已删除 */
        String delFlag
) {

    public static AccountStatus missing() {
        return new AccountStatus(false, null, null);
    }

    public boolean isUsable() {
        return exists && "0".equals(status) && "0".equals(delFlag);
    }
}
