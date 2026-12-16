package com.mt.framework.config;

import org.springdoc.core.models.GroupedOpenApi;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * OpenAPI 分组。
 * <p>
 * 10 个分组与 一致；启动后
 * {@code /v3/api-docs} 与 {@code /swagger-ui/index.html} 可访问。
 * 生产 profile 通过 {@code springdoc.api-docs.enabled=false} 关闭。
 *
 * @author shang
 */
@Configuration
public class OpenApiConfig {

    private static final String[] AUTH = {"/api/auth/**"};
    private static final String[] PROFILE = {"/api/profile/**"};
    private static final String[] TENANT = {"/api/system/tenant/**"};
    private static final String[] DEPT = {"/api/system/dept/**"};
    private static final String[] USER = {"/api/system/user/**"};
    private static final String[] ROLE = {"/api/system/role/**"};
    private static final String[] MENU = {"/api/system/menu/**"};
    private static final String[] DICT = {"/api/system/dict/**"};
    private static final String[] MONITOR = {"/api/monitor/**"};
    private static final String[] DEMO = {"/api/demo/**"};

    @Bean
    public GroupedOpenApi authApi() {
        return GroupedOpenApi.builder().group("01-认证").pathsToMatch(AUTH).build();
    }

    @Bean
    public GroupedOpenApi profileApi() {
        return GroupedOpenApi.builder().group("02-个人中心").pathsToMatch(PROFILE).build();
    }

    @Bean
    public GroupedOpenApi tenantApi() {
        return GroupedOpenApi.builder().group("03-租户管理").pathsToMatch(TENANT).build();
    }

    @Bean
    public GroupedOpenApi deptApi() {
        return GroupedOpenApi.builder().group("04-部门管理").pathsToMatch(DEPT).build();
    }

    @Bean
    public GroupedOpenApi userApi() {
        return GroupedOpenApi.builder().group("05-用户管理").pathsToMatch(USER).build();
    }

    @Bean
    public GroupedOpenApi roleApi() {
        return GroupedOpenApi.builder().group("06-角色管理").pathsToMatch(ROLE).build();
    }

    @Bean
    public GroupedOpenApi menuApi() {
        return GroupedOpenApi.builder().group("07-菜单管理").pathsToMatch(MENU).build();
    }

    @Bean
    public GroupedOpenApi dictApi() {
        return GroupedOpenApi.builder().group("08-数据字典").pathsToMatch(DICT).build();
    }

    @Bean
    public GroupedOpenApi monitorApi() {
        return GroupedOpenApi.builder().group("09-系统监控").pathsToMatch(MONITOR).build();
    }

    @Bean
    public GroupedOpenApi demoApi() {
        return GroupedOpenApi.builder().group("10-接入示例").pathsToMatch(DEMO).build();
    }
}
