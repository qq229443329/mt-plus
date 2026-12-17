package com.mt.system.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Builder;
import lombok.Data;

/**
 * 当前用户与租户信息（/auth/me，A4）。
 *
 * @author shang
 */
@Data
@Builder
public class MeResp {

    private long userId;

    private String username;

    private String nickname;

    /** 头像地址（顶栏/锁屏展示，与个人中心一致） */
    private String avatar;

    /** 用户归属租户 */
    private long ownerTenantId;

    /** 当前操作租户 */
    private long currentTenantId;

    private String tenantCode;

    private String tenantName;

    private Long deptId;

    private String deptName;

    /**
     * 是否平台管理员；JSON 字段名固定为 {@code isPlatformAdmin}。
     * 布尔字段勿用 {@code isXxx} 命名，否则 Lombok + Jackson 会同时序列化 {@code platformAdmin} 与 {@code isPlatformAdmin}（P-05）。
     */
    @JsonProperty("isPlatformAdmin")
    private boolean platformAdmin;

    private String loginIp;

    private String loginTime;

    private String lastAccessTime;

    /** 当前会话剩余 TTL（秒） */
    private long expireSeconds;

    /**
     * 当前用户全部启用角色的名称（去重、按 role_sort 排序）—— 前端工作台展示用。
     * 无角色时为空数组。
     */
    private java.util.List<String> roleNames;

    /**
     * 数据可见范围（合并后的代表性范围码）：1=全部、2=自定义部门、3=本部门、4=本部门及以下、5=仅本人；
     * 无任何启用角色时为 {@code null}（空集）。
     * <p>
     * 合并口径（permission-model §5.2）：任一角色为 1 则返回 "1"；否则按最宽取 4 &gt; 3 &gt; 2 &gt; 5。
     * 多角色并存时真实可见范围是<b>并集</b>，本字段仅用于展示；
     * 判定永远以数据权限拦截器生成的并集条件为准。
     */
    private String dataScope;
}
