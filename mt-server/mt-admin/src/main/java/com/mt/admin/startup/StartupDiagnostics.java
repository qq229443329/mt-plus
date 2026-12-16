package com.mt.admin.startup;

import java.util.List;

/**
 * 启动诊断信息持有者。
 * <p>
 * 由 {@link StartupBannerListener} 在环境准备阶段写入，供运维排障与回归测试断言。
 *
 * @author shang
 */
public final class StartupDiagnostics {

    /** 未指定 profile 时的拒绝启动文案 */
    public static final String NO_PROFILE_MESSAGE =
            "未指定 profile，拒绝启动。请显式设置 MT_PROFILE=mysql|rw|full"
                    + "（或 --spring.profiles.active=mysql），禁止以默认/空 profile 部署。";

    private static volatile List<String> activeProfiles = List.of();
    private static volatile String maskedDatasourceUrl = "(未配置)";

    private StartupDiagnostics() {
    }

    static void record(List<String> profiles, String maskedUrl) {
        activeProfiles = List.copyOf(profiles);
        maskedDatasourceUrl = maskedUrl;
    }

    /** 实际激活的 profile（可能为空） */
    public static List<String> activeProfiles() {
        return activeProfiles;
    }

    /** 实际连接的数据源 URL（密码已脱敏） */
    public static String maskedDatasourceUrl() {
        return maskedDatasourceUrl;
    }

    /** 测试辅助：重置（同一 JVM 多次启动时使用） */
    public static void reset() {
        activeProfiles = List.of();
        maskedDatasourceUrl = "(未配置)";
    }
}
