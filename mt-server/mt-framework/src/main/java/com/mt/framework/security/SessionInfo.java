package com.mt.framework.security;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

/**
 * 会话对象。
 * <p>
 * 时间统一用 epoch 毫秒存储，避免 Redis JSON 序列化对 {@code LocalDateTime} 的依赖差异；
 * 出参时格式化为 {@code yyyy-MM-dd HH:mm:ss}。
 *
 * @author shang
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SessionInfo implements Serializable {

    private static final long serialVersionUID = 1L;

    private static final DateTimeFormatter FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");

    private String sessionId;

    /** 用户归属租户（存储键维度） */
    private long ownerTenantId;

    /** 当前操作租户（数据过滤维度） */
    private long currentTenantId;

    private long userId;

    private String username;

    private String nickname;

    /** 当前租户编码（登录/切换租户时写入，供 /auth/me 直接返回） */
    private String tenantCode;

    /** 当前租户名称 */
    private String tenantName;

    private Long deptId;

    private String deptName;

    private String loginIp;

    private long loginTimeMillis;

    private long lastAccessTimeMillis;

    private String userAgent;

    /** 是否平台管理员（登录时计算，避免每次请求查角色） */
    private boolean platformAdmin;

    public String loginTimeText() {
        return format(loginTimeMillis);
    }

    public String lastAccessTimeText() {
        return format(lastAccessTimeMillis);
    }

    private String format(long millis) {
        if (millis <= 0L) {
            return null;
        }
        return LocalDateTime.ofInstant(Instant.ofEpochMilli(millis), ZONE).format(FMT);
    }
}
