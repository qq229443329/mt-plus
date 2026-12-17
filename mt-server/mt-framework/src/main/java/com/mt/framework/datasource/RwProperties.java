package com.mt.framework.datasource;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 读写分离配置。
 * <p>
 * 须同时满足：{@link #enabled} 为 true，且已配置 {@code spring.datasource.dynamic.datasource.slave}。
 *
 * @author shang
 */
@Data
@Component
@ConfigurationProperties(prefix = "mt.datasource.rw")
public class RwProperties {

    /** 是否启用读写分离（环境变量 {@code MT_RW_ENABLED}，默认 false） */
    private boolean enabled = false;

    /**
     * 写后读容差（毫秒）：非 0 时，写请求结束后的这段时间内读请求走主库，
     * 规避主从异步复制延迟导致的"刚写完读不到"。
     * <p>
     * 默认 0（关闭）。生产若使用异步复制且存在"写后立即跨请求读"场景，建议设为 500~1000。
     */
    private long lagToleranceMs = 0L;
}
