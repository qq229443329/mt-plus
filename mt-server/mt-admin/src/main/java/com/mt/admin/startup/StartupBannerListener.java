package com.mt.admin.startup;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationEnvironmentPreparedEvent;
import org.springframework.context.ApplicationListener;
import org.springframework.core.Ordered;
import org.springframework.core.env.Environment;

import java.util.List;

/**
 * 启动横幅与 profile 守卫。
 * <p>
 * 若未显式指定 {@code spring.profiles.active}，运维直接 {@code java -jar}
 * 可能连错库或连不上库，且错误信息不指向根因。
 * <p>
 * 两道保险：
 * <ol>
 * <li><b>fail-fast</b>：profile 为空 → 直接抛异常终止启动，并给出明确文案；</li>
 * <li><b>启动固定横幅</b>：无论哪个 profile，都打印 {@code Active profiles: [...]} 与
 * <b>实际连接的数据源 URL（密码脱敏）</b>。</li>
 * </ol>
 * 实现为 {@code ApplicationEnvironmentPreparedEvent} 监听器（经 {@code META-INF/spring.factories}
 * 注册），因此是本应用最早的日志输出之一；排序设为 {@link Ordered#LOWEST_PRECEDENCE}
 * 确保在 {@code LoggingApplicationListener} 完成日志初始化之后执行。
 *
 * @author shang
 */
public class StartupBannerListener implements ApplicationListener<ApplicationEnvironmentPreparedEvent>, Ordered {

    private static final String LINE = "============================================================";

    @Override
    public void onApplicationEvent(ApplicationEnvironmentPreparedEvent event) {
        Environment env = event.getEnvironment();
        List<String> profiles = List.of(env.getActiveProfiles());

        requireProfile(profiles);

        String url = maskPassword(env.getProperty("spring.datasource.dynamic.datasource.master.url",
                "(未配置)"));

        StartupDiagnostics.record(profiles, url);

        Logger log = LoggerFactory.getLogger(StartupBannerListener.class);
        log.info("\n{}\n Active profiles: {}\n Datasource URL : {}\n{}",
                LINE, profiles, url, LINE);
    }

    /**
     * profile 守卫（可单测的纯函数）。
     *
     * @throws IllegalStateException profile 为空时
     */
    public static void requireProfile(List<String> profiles) {
        if (profiles == null || profiles.isEmpty()) {
            throw new IllegalStateException(StartupDiagnostics.NO_PROFILE_MESSAGE);
        }
    }

    /** 脱敏：password=xxx → password=***（同时兼容 & 与 ; 分隔） */
    public static String maskPassword(String url) {
        if (url == null) {
            return "(未配置)";
        }
        return url.replaceAll("(?i)(password=)[^&;]*", "$1***")
                .replaceAll("(?i)(pwd=)[^&;]*", "$1***");
    }

    @Override
    public int getOrder() {
        return Ordered.LOWEST_PRECEDENCE;
    }
}
