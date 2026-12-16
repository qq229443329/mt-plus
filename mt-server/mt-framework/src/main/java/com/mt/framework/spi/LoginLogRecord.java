package com.mt.framework.spi;

import java.time.LocalDateTime;

/**
 * 登录日志记录。
 *
 * @author shang
 */
public record LoginLogRecord(
        long tenantId,
        String username,
        String ipaddr,
        String loginLocation,
        String browser,
        String os,
        String status,
        String msg,
        LocalDateTime loginTime
) {
}
