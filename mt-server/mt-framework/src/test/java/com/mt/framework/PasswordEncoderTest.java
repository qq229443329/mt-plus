package com.mt.framework;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * BCrypt 基线验证（ 第 0 步验证项 3）。
 * <p>
 * 目的：确认 spring-security-crypto 6.4.4 离线可用，且 seed 脚本中 admin 的密文
 * 与明文 {@code admin123} 匹配。若本测试失败，必须用
 * {@code new BCryptPasswordEncoder(10).encode("admin123")} 重新生成并替换 seed 脚本。
 *
 * @author shang
 */
class PasswordEncoderTest {

    /** seed-data.sql / seed-h2.sql 中 admin 的密码摘要 */
    static final String ADMIN_HASH = "$2a$10$7JB720yubVSZvUI0rEqK/.VqGOZTH.ulu33dHOiBE8ByOhJIrdAu2";

    static final String ADMIN_PLAIN = "admin123";

    @Test
    @DisplayName("seed 中 admin 的 BCrypt 密文与明文 admin123 匹配")
    void adminSeedHashMatchesPlaintext() {
        BCryptPasswordEncoder encoder = new BCryptPasswordEncoder(10);
        assertThat(encoder.matches(ADMIN_PLAIN, ADMIN_HASH))
                .as("seed 脚本中的 admin 密文必须与明文 admin123 匹配")
                .isTrue();
    }

    @Test
    @DisplayName("BCrypt 摘要以 $2a$ 开头且每次加盐不同")
    void encodeProducesSaltedHash() {
        BCryptPasswordEncoder encoder = new BCryptPasswordEncoder(10);
        String a = encoder.encode(ADMIN_PLAIN);
        String b = encoder.encode(ADMIN_PLAIN);
        assertThat(a).startsWith("$2a$");
        assertThat(a).isNotEqualTo(b);
        assertThat(encoder.matches(ADMIN_PLAIN, a)).isTrue();
        assertThat(encoder.matches("wrong-password", a)).isFalse();
    }
}
