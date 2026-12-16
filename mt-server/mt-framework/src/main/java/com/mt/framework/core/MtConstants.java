package com.mt.framework.core;

/**
 * 框架常量。
 *
 * @author shang
 */
public final class MtConstants {

    private MtConstants() {
    }

    /** 平台租户 ID（sys_tenant 内置行，不可停用/删除） */
    public static final long PLATFORM_TENANT_ID = 0L;

    /** 内置超级管理员用户 ID */
    public static final long ADMIN_USER_ID = 1L;

    /** 超级管理员角色标识（权限集合短路为全集） */
    public static final String ROLE_KEY_SUPER_ADMIN = "super_admin";

    /** 租户 ID 列名 */
    public static final String TENANT_ID_COLUMN = "tenant_id";

    /** 唯一恒忽略租户拦截的表（它本身是租户主表，无 tenant_id 列） */
    public static final String TABLE_SYS_TENANT = "sys_tenant";

    /** 未删除标记 */
    public static final String DEL_FLAG_NORMAL = "0";

    /** 已删除标记（不使用 1，避免与"停用"混淆） */
    public static final String DEL_FLAG_DELETED = "2";

    /** 启用/正常状态 */
    public static final String STATUS_NORMAL = "0";

    /** 停用状态 */
    public static final String STATUS_DISABLED = "1";

    /** 请求头：会话标识 */
    public static final String HEADER_AUTHORIZATION = "Authorization";

    /** 会话前缀：Authorization: Session &lt;sessionId&gt; */
    public static final String SESSION_PREFIX = "Session ";

    /** 响应头：登录成功返回会话 ID */
    public static final String HEADER_SESSION_ID = "X-Session-Id";

    /** Cookie 名：会话标识（HttpOnly 兜底传递） */
    public static final String COOKIE_SESSION_ID = "MT_SID";

    /** 请求头/响应头：链路追踪 */
    public static final String HEADER_TRACE_ID = "X-Trace-Id";

    /** 请求头：内部调用租户标识（仅无会话时生效，必须带签名） */
    public static final String HEADER_TENANT_ID = "X-Tenant-Id";

    /** 请求头：内部调用签名 */
    public static final String HEADER_INTERNAL_SIGN = "X-Internal-Sign";

    /** 请求头：内部调用时间戳（epoch 秒） */
    public static final String HEADER_INTERNAL_TIMESTAMP = "X-Timestamp";

    /** Redis 键前缀 */
    public static final String KEY_PREFIX = "mt:";
}
