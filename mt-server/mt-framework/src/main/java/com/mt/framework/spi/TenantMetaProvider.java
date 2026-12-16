package com.mt.framework.spi;

/**
 * 租户元数据 SPI（鉴权链步骤 3：租户停用 → A0303）。
 *
 * @author shang
 */
public interface TenantMetaProvider {

    /**
     * 租户状态；租户不存在或已删除返回 null。
     *
     * @return "0"=启用、"1"=停用
     */
    String loadStatus(long tenantId);

    /**
     * 租户级参数（F-06），键为白名单键；未配置的键不出现。
     */
    java.util.Map<String, String> loadConfig(long tenantId);
}
