package com.mt.framework.spi;

import java.time.LocalDateTime;

/**
 * 操作日志记录（framework → system 的数据载体，避免 framework 依赖 system 实体）。
 *
 * @author shang
 */
public record OperLogRecord(
        long tenantId,
        String title,
        String businessType,
        String method,
        String requestMethod,
        String operName,
        String deptName,
        String operUrl,
        String operIp,
        String operParam,
        String jsonResult,
        String status,
        String errorMsg,
        long costTime,
        LocalDateTime operTime
) {
}
