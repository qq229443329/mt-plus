package com.mt.system.support;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.mt.framework.spi.TenantMetaProvider;
import com.mt.system.entity.SysTenant;
import com.mt.system.mapper.SysTenantMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 租户元数据 SPI 实现。
 * <p>
 * 租户级参数存放于 {@code sys_tenant.ext_json} 的 {@code config} 子键
 * ：
 * <pre>
 * { "config": { "session.timeout.seconds": "600", "login.fail.max": "3" } }
 * </pre>
 *
 * @author shang
 */
@Slf4j
@Service
public class TenantMetaProviderImpl implements TenantMetaProvider {

    private final SysTenantMapper tenantMapper;
    private final ObjectMapper objectMapper;

    public TenantMetaProviderImpl(SysTenantMapper tenantMapper, ObjectMapper objectMapper) {
        this.tenantMapper = tenantMapper;
        this.objectMapper = objectMapper;
    }

    @Override
    public String loadStatus(long tenantId) {
        SysTenant tenant = tenantMapper.selectById(tenantId);
        if (tenant == null || !"0".equals(tenant.getDelFlag())) {
            return null;
        }
        return tenant.getStatus();
    }

    @Override
    public Map<String, String> loadConfig(long tenantId) {
        SysTenant tenant = tenantMapper.selectById(tenantId);
        if (tenant == null || tenant.getExtJson() == null || tenant.getExtJson().isBlank()) {
            return Map.of();
        }
        try {
            JsonNode root = objectMapper.readTree(tenant.getExtJson());
            JsonNode config = root.get("config");
            if (config == null || !config.isObject()) {
                return Map.of();
            }
            Map<String, String> result = new LinkedHashMap<>();
            config.fields().forEachRemaining(entry -> result.put(entry.getKey(), entry.getValue().asText()));
            return result;
        } catch (Exception e) {
            log.warn("租户参数解析失败，回落平台默认值：tenantId={}, extJson={}", tenantId, tenant.getExtJson(), e);
            return Map.of();
        }
    }
}
