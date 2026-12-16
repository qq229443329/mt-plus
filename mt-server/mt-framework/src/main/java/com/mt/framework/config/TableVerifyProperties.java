package com.mt.framework.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * 启动期表结构校验配置。
 * <p>
 * <b>不提供 enabled 开关</b>：该校验是 R-03（漏加 tenant_id 即数据泄漏）的强制门禁
 * 不可通过配置关闭。可配的只有扫描前缀与必查清单。
 *
 * @author shang
 */
@Data
@Component
@ConfigurationProperties(prefix = "mt.security.table-verify")
public class TableVerifyProperties {

    /** 参与校验的表名前缀 */
    private List<String> tablePrefixes = new ArrayList<>(List.of("sys_", "demo_", "biz_"));

    /**
     * 必查表清单（防止连错库）：配置的每一张表都必须存在，否则启动失败。
     */
    private List<String> requiredTables = new ArrayList<>(List.of(
            "sys_tenant", "sys_user", "sys_role", "sys_menu", "sys_dept",
            "sys_user_role", "sys_role_menu", "sys_role_dept",
            "sys_login_log", "sys_oper_log",
            "sys_dict_type", "sys_dict_data", "demo_product"));

    /**
     * 无 tenant_id 列的豁免表（硬编码语义，仅允许 sys_tenant）。
     * 配置成其它表会被忽略并记 WARN —— 避免"随手加白名单绕过隔离"。
     */
    private List<String> exemptTables = new ArrayList<>(List.of("sys_tenant"));
}
