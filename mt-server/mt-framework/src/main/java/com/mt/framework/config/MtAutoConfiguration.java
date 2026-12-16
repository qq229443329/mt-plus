package com.mt.framework.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

/**
 * 框架核心 Bean 注册。
 * <p>
 * 只引入 {@code spring-security-crypto}（不引入 spring-boot-starter-security）
 * 避免激活 Spring Security 默认过滤器链与自研鉴权链冲突。
 *
 * @author shang
 */
@Configuration
public class MtAutoConfiguration {

    /** 密码编码器：BCrypt，cost=10，输出 {@code $2a$} 前缀 */
    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder(10);
    }
}
