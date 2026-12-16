package com.mt.system.dto;

import com.mt.framework.core.PageQuery;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;

import java.time.LocalDateTime;

/**
 * 监控模块 DTO。
 *
 * @author shang
 */
public final class MonitorDtos {

    private MonitorDtos() {
    }

    /** 在线会话查询条件 */
    @Data
    @EqualsAndHashCode(callSuper = true)
    public static class SessionQuery extends PageQuery {
        private static final long serialVersionUID = 1L;
        /** 模糊 */
        private String username;
    }

    /** 审计日志查询条件（登录日志/操作日志共用时间范围） */
    @Data
    @EqualsAndHashCode(callSuper = true)
    public static class LogQuery extends PageQuery {
        private static final long serialVersionUID = 1L;

        private String username;
        private String operName;
        private String title;
        private String ipaddr;
        private String status;
        private String businessType;

        @DateTimeFormat(pattern = "yyyy-MM-dd HH:mm:ss")
        private LocalDateTime beginTime;

        @DateTimeFormat(pattern = "yyyy-MM-dd HH:mm:ss")
        private LocalDateTime endTime;
    }

    /**
     * 在线会话行（F-13 + D-15）。
     * <p>
     * {@code sessionId} 恒为脱敏值（前 8 位 + {@code ****}）；
     * {@code sessionKey} 仅在当前用户持有 {@code monitor:session:forceLogout} 时返回完整值，
     * 否则为 {@code null}（前端据此隐藏"强制下线"按钮）。
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class SessionResp {
        private String sessionId;
        private String sessionKey;
        private String username;
        private String nickname;
        private String tenantCode;
        private String loginIp;
        private String loginTime;
        private String lastAccessTime;
        private Long expireSeconds;
        /** 是否为当前请求所在的会话 */
        private Boolean current;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class LoginLogResp {
        private Long infoId;
        private Long tenantId;
        private String tenantCode;
        private String username;
        private String ipaddr;
        private String loginLocation;
        private String browser;
        private String os;
        private String status;
        private String msg;
        private LocalDateTime loginTime;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class OperLogResp {
        private Long operId;
        private Long tenantId;
        private String tenantCode;
        private String title;
        private String businessType;
        private String method;
        private String requestMethod;
        private String operName;
        private String deptName;
        private String operUrl;
        private String operIp;
        private String operParam;
        private String jsonResult;
        private String status;
        private String errorMsg;
        private Long costTime;
        private LocalDateTime operTime;
    }
}
