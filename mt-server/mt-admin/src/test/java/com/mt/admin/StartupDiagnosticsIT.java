package com.mt.admin;

import com.mt.admin.startup.StartupDiagnostics;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 启动横幅记录 profile 与脱敏 URL，以及无 profile 拒绝文案。
 *
 * @author shang
 */
@SpringBootTest
@ActiveProfiles("mysql")
class StartupDiagnosticsIT {

    @Test
    @DisplayName("启动横幅记录实际 profile 与脱敏后的数据源 URL")
    void bannerRecordsProfileAndMaskedUrl() {
        assertThat(StartupDiagnostics.activeProfiles()).contains("mysql");
        assertThat(StartupDiagnostics.maskedDatasourceUrl())
                .isNotBlank()
                .doesNotContain("Yxl06@@Mysql");
    }

    @Test
    @DisplayName("未指定 profile 的启动被拒绝（fail-fast 文案明确）")
    void noProfileRejected() {
        assertThat(StartupDiagnostics.NO_PROFILE_MESSAGE)
                .contains("拒绝启动")
                .contains("MT_PROFILE");
    }
}
