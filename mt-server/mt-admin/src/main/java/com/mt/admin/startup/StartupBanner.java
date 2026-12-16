package com.mt.admin.startup;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.Ordered;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 启动守卫+ 横幅兜底。
 * <p>
 * 为什么用 {@link ApplicationRunner} 而不是环境准备阶段的事件：
 * {@code @SpringBootTest} 的 {@code @ActiveProfiles} 在
 * {@code ApplicationEnvironmentPreparedEvent} 之后才生效，若在事件里抛异常会误伤全部测试。
 * 放在 runner 里，profile 已确定，既能对生产 fail-fast，也能被测试断言。
 * <p>
 * 未指定 profile 时抛 {@link IllegalStateException} → Spring Boot 启动失败、进程非 0 退出
 * 且日志给出明确文案，不会静默连到未声明的数据源。
 *
 * @author shang
 */
@Component
public class StartupBanner implements ApplicationRunner, Ordered {

    private static final String LINE = "============================================================";

    private final Environment environment;

    public StartupBanner(Environment environment) {
        this.environment = environment;
    }

    @Override
    public void run(ApplicationArguments args) {
        List<String> profiles = List.of(environment.getActiveProfiles());
        String url = StartupBannerListener.maskPassword(
                environment.getProperty("spring.datasource.dynamic.datasource.master.url", "(未配置)"));

        StartupBannerListener.requireProfile(profiles);

        boolean alreadyPrinted = StartupDiagnostics.activeProfiles().equals(profiles);
        StartupDiagnostics.record(profiles, url);

        Logger log = LoggerFactory.getLogger(StartupBanner.class);
        if (!alreadyPrinted) {
            log.info("\n{}\n Active profiles: {}\n Datasource URL : {}\n{}",
                    LINE, profiles, url, LINE);
        }
    }

    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE;
    }
}
