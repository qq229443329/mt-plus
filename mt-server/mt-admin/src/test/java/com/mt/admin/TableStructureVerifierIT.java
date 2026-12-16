package com.mt.admin;

import com.mt.framework.config.TableStructureVerifier;
import com.mt.framework.config.TableVerifyException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 启动期表结构校验。
 * <p>
 * 正向： schema 通过校验（应用能启动本身就是证据）；
 * 反向：缺 tenant_id、唯一索引首列非 tenant_id → 必须 fail-fast 并列出表名。
 *
 * @author shang
 */
@SpringBootTest
@ActiveProfiles("mysql")
class TableStructureVerifierIT {

    @Autowired
    private TableStructureVerifier verifier;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    @DisplayName("正向：现有业务表全部通过（含 14 张 sys_ 表 + demo_product）")
    void passesOnValidSchema() {
        assertThatCode(() -> verifier.verify()).doesNotThrowAnyException();

        Integer sysTables = jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM information_schema.tables
                WHERE table_schema = DATABASE() AND table_name LIKE 'sys\\_%'
                """, Integer.class);
        Integer demoTables = jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM information_schema.tables
                WHERE table_schema = 'mtrbac_demo' AND table_name LIKE 'demo\\_%'
                """, Integer.class);
        assertThat(sysTables).isEqualTo(14);
        assertThat(demoTables).isEqualTo(1);
    }

    @Test
    @DisplayName("反向：表缺 tenant_id → 启动校验失败并点名该表（AC-35-2）")
    void failsWhenTenantIdMissing() {
        jdbcTemplate.execute("DROP TABLE IF EXISTS biz_no_tenant");
        jdbcTemplate.execute("""
                CREATE TABLE biz_no_tenant (
                  id BIGINT NOT NULL AUTO_INCREMENT,
                  name VARCHAR(50) NOT NULL,
                  PRIMARY KEY (id)
                )
                """);
        try {
            assertThatThrownBy(() -> verifier.verify())
                    .isInstanceOf(TableVerifyException.class)
                    .hasMessageContaining("biz_no_tenant")
                    .hasMessageContaining("tenant_id");
        } finally {
            jdbcTemplate.execute("DROP TABLE IF EXISTS biz_no_tenant");
        }
        // 清理后应恢复通过
        assertThatCode(() -> verifier.verify()).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("反向：唯一索引首列非 tenant_id → 启动校验失败并点名索引")
    void failsWhenUniqueIndexNotTenantPrefixed() {
        jdbcTemplate.execute("DROP TABLE IF EXISTS biz_bad_uk");
        jdbcTemplate.execute("""
                CREATE TABLE biz_bad_uk (
                  id BIGINT NOT NULL AUTO_INCREMENT,
                  tenant_id BIGINT NOT NULL,
                  code VARCHAR(30) NOT NULL,
                  PRIMARY KEY (id)
                )
                """);
        jdbcTemplate.execute("CREATE UNIQUE INDEX uk_code_only ON biz_bad_uk (code)");
        try {
            assertThatThrownBy(() -> verifier.verify())
                    .isInstanceOf(TableVerifyException.class)
                    .hasMessageContaining("biz_bad_uk")
                    .hasMessageContaining("uk_code_only");
        } finally {
            jdbcTemplate.execute("DROP TABLE IF EXISTS biz_bad_uk");
        }
        assertThatCode(() -> verifier.verify()).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("sys_tenant 是唯一豁免表：其唯一索引不以 tenant_id 为前缀也不报错")
    void sysTenantIsExempt() {
        // sys_tenant 有 tenant_id 列（主键），但它的唯一索引 uk_tenant_code/uk_tenant_name
        // 不以 tenant_id 为最左前缀 —— 正是 V-2 的豁免对象
        Integer tenantIdColumn = jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM information_schema.columns
                WHERE table_schema = DATABASE() AND table_name = 'sys_tenant' AND column_name = 'tenant_id'
                """, Integer.class);
        assertThat(tenantIdColumn).isEqualTo(1);

        Integer nonTenantPrefixedUk = jdbcTemplate.queryForObject("""
                SELECT COUNT(DISTINCT index_name) FROM information_schema.statistics
                WHERE table_schema = DATABASE() AND table_name = 'sys_tenant'
                  AND non_unique = 0 AND index_name LIKE 'uk_tenant_%'
                """, Integer.class);
        assertThat(nonTenantPrefixedUk).isEqualTo(2);

        // 关键：即使上述唯一索引首列不是 tenant_id，校验也必须通过（豁免）
        assertThatCode(() -> verifier.verify()).doesNotThrowAnyException();
    }
}
