package com.mt.framework.security;

import com.mt.framework.cache.CacheStore;
import com.mt.framework.core.MtConstants;
import com.mt.framework.spi.TenantMetaProvider;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.Map;

/**
 * 租户运行时参数解析。
 * <p>
 * 优先级：租户配置值（{@code sys_tenant.ext_json.config}）> 平台默认值（{@link AuthProperties}）。
 * 缓存策略：逐键缓存，TTL 300 秒；参数保存时由 system 侧 {@code DEL} 对应键立即生效。
 * 租户状态单独缓存 60 秒，停用/启用时立即 DEL。
 *
 * @author shang
 */
@Slf4j
@Service
public class TenantRuntimeConfig {

    public static final String KEY_TIMEOUT = "session.timeout.seconds";
    public static final String KEY_MAX_CONCURRENT = "session.max.concurrent";
    public static final String KEY_FAIL_MAX = "login.fail.max";
    public static final String KEY_LOCK_MINUTES = "login.lock.minutes";
    public static final String KEY_CAPTCHA_ENABLED = "captcha.enabled";

    /** 租户展示名称（空则前端回落 i18n 默认标题） */
    public static final String KEY_SYSTEM_NAME = "system.name";

    /** 租户 Logo（HTTP(S) URL 或 data:image/*;base64,...） */
    public static final String KEY_SYSTEM_LOGO = "system.logo";

    /** 是否启用锁屏功能 */
    public static final String KEY_LOCKSCREEN_ENABLED = "lockscreen.enabled";

    /** 锁屏解锁失败次数上限 */
    public static final String KEY_LOCKSCREEN_FAIL_MAX = "lockscreen.fail.max";

    private static final Duration CFG_TTL = Duration.ofSeconds(300);
    private static final Duration STATUS_TTL = Duration.ofSeconds(60);

    private final CacheStore cache;
    private final TenantMetaProvider tenantMetaProvider;
    private final AuthProperties props;

    public TenantRuntimeConfig(CacheStore cache, TenantMetaProvider tenantMetaProvider, AuthProperties props) {
        this.cache = cache;
        this.tenantMetaProvider = tenantMetaProvider;
        this.props = props;
    }

    private static String cfgKey(long tenantId, String key) {
        return MtConstants.KEY_PREFIX + "tenant:cfg:" + tenantId + ":" + key;
    }

    private static String statusKey(long tenantId) {
        return MtConstants.KEY_PREFIX + "tenant:status:" + tenantId;
    }

    /**
     * 租户状态（"0"/"1"）；租户不存在返回 null。平台租户恒为 "0"。
     */
    public String tenantStatus(long tenantId) {
        if (tenantId == MtConstants.PLATFORM_TENANT_ID) {
            return MtConstants.STATUS_NORMAL;
        }
        String cached = cache.get(statusKey(tenantId));
        if (cached != null) {
            return cached;
        }
        String status = tenantMetaProvider.loadStatus(tenantId);
        if (status != null) {
            cache.set(statusKey(tenantId), status, STATUS_TTL);
        }
        return status;
    }

    /** 参数保存后立即失效（F-06 规则 3：对已登录会话立即生效） */
    public void evictConfig(long tenantId) {
        for (String key : new String[]{
                KEY_TIMEOUT, KEY_MAX_CONCURRENT, KEY_FAIL_MAX, KEY_LOCK_MINUTES, KEY_CAPTCHA_ENABLED,
                KEY_SYSTEM_NAME, KEY_SYSTEM_LOGO, KEY_LOCKSCREEN_ENABLED, KEY_LOCKSCREEN_FAIL_MAX
        }) {
            cache.delete(cfgKey(tenantId, key));
        }
    }

    /** 租户停用/启用后立即失效（AC-28-2） */
    public void evictStatus(long tenantId) {
        cache.delete(statusKey(tenantId));
    }

    private String configValue(long tenantId, String key) {
        String cached = cache.get(cfgKey(tenantId, key));
        if (cached != null) {
            return cached;
        }
        Map<String, String> config = tenantMetaProvider.loadConfig(tenantId);
        String value = config == null ? null : config.get(key);
        if (value != null && !value.isBlank()) {
            cache.set(cfgKey(tenantId, key), value, CFG_TTL);
            return value;
        }
        return null;
    }

    public int sessionTimeoutSeconds(long tenantId) {
        return intValue(configValue(tenantId, KEY_TIMEOUT), props.getDefaultTimeoutSeconds());
    }

    public int maxConcurrentSessions(long tenantId) {
        return intValue(configValue(tenantId, KEY_MAX_CONCURRENT), props.getDefaultMaxConcurrent());
    }

    public int loginFailMax(long tenantId) {
        return intValue(configValue(tenantId, KEY_FAIL_MAX), props.getDefaultLoginFailMax());
    }

    public int lockMinutes(long tenantId) {
        return intValue(configValue(tenantId, KEY_LOCK_MINUTES), props.getDefaultLockMinutes());
    }

    public boolean captchaEnabled(long tenantId) {
        String value = configValue(tenantId, KEY_CAPTCHA_ENABLED);
        if (value == null) {
            return props.isCaptchaEnabled();
        }
        return Boolean.parseBoolean(value.trim());
    }

    /**
     * 是否启用锁屏（未配置时默认开启）。
     */
    public boolean lockScreenEnabled(long tenantId) {
        String value = configValue(tenantId, KEY_LOCKSCREEN_ENABLED);
        if (value == null || value.isBlank()) {
            return true;
        }
        return Boolean.parseBoolean(value.trim());
    }

    /**
     * 锁屏口令连续错误上限（未配置时回落平台默认登录失败阈值）。
     */
    public int lockScreenFailMax(long tenantId) {
        return intValue(configValue(tenantId, KEY_LOCKSCREEN_FAIL_MAX), props.getDefaultLoginFailMax());
    }

    public String systemName(long tenantId) {
        String value = configValue(tenantId, KEY_SYSTEM_NAME);
        return value == null ? "" : value.trim();
    }

    public String systemLogo(long tenantId) {
        String value = configValue(tenantId, KEY_SYSTEM_LOGO);
        return value == null ? "" : value.trim();
    }

    private int intValue(String raw, int fallback) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        try {
            return Integer.parseInt(raw.trim());
        } catch (NumberFormatException e) {
            log.warn("租户参数解析失败，使用默认值 {}：raw={}", fallback, raw);
            return fallback;
        }
    }
}
