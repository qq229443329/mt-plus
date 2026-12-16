package com.mt.admin.startup;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 纯单元测试：profile 守卫与密码脱敏（不启动 Spring 上下文，毫秒级）。
 *
 * @author shang
 */
class StartupProfileGuardTest {

    @Test
    @DisplayName("profile 为空 → 抛异常拒绝启动（fail-fast）")
    void emptyProfileRejected() {
        assertThatThrownBy(() -> StartupBannerListener.requireProfile(List.of()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("拒绝启动")
                .hasMessageContaining("MT_PROFILE");
        assertThatThrownBy(() -> StartupBannerListener.requireProfile(null))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    @DisplayName("显式 profile（mysql/rw/full）→ 放行")
    void explicitProfileAccepted() {
        for (String profile : List.of("mysql", "rw", "full")) {
            StartupBannerListener.requireProfile(List.of(profile));
        }
    }

    @Test
    @DisplayName("数据源 URL 密码脱敏：password=xxx → password=***")
    void passwordMasked() {
        String masked = StartupBannerListener.maskPassword(
                "jdbc:mysql://127.0.0.1:3306/mtrbac?useUnicode=true&password=Yxl06@@Mysql&useSSL=false");
        assertThat(masked).contains("password=***").doesNotContain("Yxl06@@Mysql");
        assertThat(StartupBannerListener.maskPassword(null)).isEqualTo("(未配置)");
    }
}