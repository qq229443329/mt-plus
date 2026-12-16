package com.mt.framework.web;

import com.mt.framework.security.AuthInterceptor;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Web 配置：鉴权链注册 + CORS 约定。
 * <p>
 * 免登录接口：
 * {@code /api/auth/captcha}、{@code /api/auth/login}、{@code /api/auth/logout}（登出幂等，未登录也返回成功）。
 * <p>
 * {@code /actuator/**}、{@code /v3/api-docs/**}、{@code /swagger-ui/**} 不在 {@code /api/**} 下
 * 天然不进鉴权链。
 *
 * @author shang
 */
@Configuration
public class WebMvcConfig implements WebMvcConfigurer {

    private final AuthInterceptor authInterceptor;

    public WebMvcConfig(AuthInterceptor authInterceptor) {
        this.authInterceptor = authInterceptor;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(authInterceptor)
                .addPathPatterns("/api/**")
                .excludePathPatterns(
                        "/api/auth/captcha",
                        "/api/auth/branding",
                        "/api/auth/login",
                        "/api/auth/logout");
    }

    @Override
    public void addCorsMappings(CorsRegistry registry) {
        registry.addMapping("/api/**")
                .allowedOriginPatterns("*")
                .allowedMethods("GET", "POST", "PUT", "DELETE", "OPTIONS")
                .allowedHeaders("Authorization", "Content-Type",
                        "X-Tenant-Id", "X-Internal-Sign", "X-Timestamp", "X-Request-Id")
                .exposedHeaders("X-Session-Id", "X-Trace-Id")
                .allowCredentials(true)
                .maxAge(3600);
    }
}
