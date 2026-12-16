package com.mt.framework.tenant;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * 租户上下文快照。
 * <p>
 * 关键区分：
 * <ul>
 * <li>{@code ownerTenantId} —— 用户归属租户（= 会话 tenantId），Redis 存储键用它；</li>
 * <li>{@code currentTenantId} —— 本次请求生效租户（= 会话 currentTenantId）
 * 所有数据过滤用它。L2/ 用户两者恒等，仅 平台管理员切换租户后可不等。</li>
 * </ul>
 *
 * @author shang
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TenantInfo implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 用户归属租户（存储键维度） */
    private long ownerTenantId;

    /** 当前操作租户（数据过滤维度） */
    private long currentTenantId;

    private long userId;

    private String username;

    private Long deptId;

    private String sessionId;

    /** 是否平台管理员（ownerTenantId==0 且拥有 super_admin 角色） */
    private boolean platformAdmin;

    /**
     * 本次调用是否绕过租户拦截（仅 {@code @IgnoreTenant} 且平台管理员可置 true）。
     * 逐请求可变，不参与会话持久化。
     */
    private boolean ignoreTenant;

    public boolean isPlatformScope() {
        return currentTenantId == 0L;
    }
}
