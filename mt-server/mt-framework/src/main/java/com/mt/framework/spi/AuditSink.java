package com.mt.framework.spi;

/**
 * 审计落库 SPI（由 mt-system 实现）。
 * <p>
 * 实现<b>必须异步</b>（{@code @Async("mtLogExecutor")}）且<b>吞掉所有异常</b>：
 * 审计失败不得阻塞或回滚业务。
 *
 * @author shang
 */
public interface AuditSink {

    /** 异步写操作日志 */
    void saveOperLogAsync(OperLogRecord record);

    /** 异步写登录日志 */
    void saveLoginLogAsync(LoginLogRecord record);
}
