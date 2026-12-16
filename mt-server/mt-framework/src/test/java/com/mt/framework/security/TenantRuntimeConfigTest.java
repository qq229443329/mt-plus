package com.mt.framework.security;

import com.mt.framework.cache.InMemoryCacheStore;
import com.mt.framework.spi.TenantMetaProvider;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * ：租户参数缓存失效后重新加载。
 *
 * @author shang
 */
@ExtendWith(MockitoExtension.class)
class TenantRuntimeConfigTest {

    private static final long TENANT = 88L;

    @Mock
    private TenantMetaProvider tenantMetaProvider;

    private InMemoryCacheStore cache;
    private TenantRuntimeConfig config;
    private AuthProperties props;

    @BeforeEach
    void setUp() {
        cache = new InMemoryCacheStore();
        props = new AuthProperties();
        props.setDefaultTimeoutSeconds(1800);
        props.setDefaultLoginFailMax(5);
        props.setDefaultLockMinutes(10);
        config = new TenantRuntimeConfig(cache, tenantMetaProvider, props);
    }

    @Test
    @DisplayName("evictConfig 后 sessionTimeoutSeconds 读取新值")
    void evictConfigReloadsValue() {
        when(tenantMetaProvider.loadConfig(TENANT))
                .thenReturn(Map.of(TenantRuntimeConfig.KEY_TIMEOUT, "900"))
                .thenReturn(Map.of(TenantRuntimeConfig.KEY_TIMEOUT, "600"));

        assertThat(config.sessionTimeoutSeconds(TENANT)).isEqualTo(900);
        config.evictConfig(TENANT);
        assertThat(config.sessionTimeoutSeconds(TENANT)).isEqualTo(600);
        verify(tenantMetaProvider, org.mockito.Mockito.atLeast(2)).loadConfig(TENANT);
    }

    @Test
    @DisplayName("evictStatus 后 tenantStatus 重新查询")
    void evictStatusReloadsStatus() {
        when(tenantMetaProvider.loadStatus(TENANT)).thenReturn("0").thenReturn("1");
        assertThat(config.tenantStatus(TENANT)).isEqualTo("0");
        config.evictStatus(TENANT);
        assertThat(config.tenantStatus(TENANT)).isEqualTo("1");
    }
}