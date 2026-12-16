package com.mt.framework.mybatis;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * 数据范围扫描配置。
 *
 * @author shang
 */
@Data
@Component
@ConfigurationProperties(prefix = "mt.data-scope")
public class DataScopeProperties {

    /**
     * 需要扫描 {@code @DataScope} 的 Mapper 包（逗号分隔）。
     * 默认覆盖 system 与 demo；测试可追加自定义包。
     */
    private List<String> mapperPackages = new ArrayList<>(
            List.of("com.mt.system.mapper", "com.mt.demo.mapper"));
}
