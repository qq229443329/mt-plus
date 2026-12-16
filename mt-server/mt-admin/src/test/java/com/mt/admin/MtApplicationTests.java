package com.mt.admin;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 应用启动与初始化数据自检。
 * <p>
 * 使用 profile（memory 缓存/会话），验证：
 * 上下文可加载、schema+seed 可执行、50 条菜单 / 47 个权限码 / 100 行模板授权。
 *
 * @author shang
 */
@SpringBootTest
@ActiveProfiles("mysql")
class MtApplicationTests {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    @DisplayName("Spring 上下文加载成功（含 MyBatis 拦截器、鉴权链、SPI 装配）")
    void contextLoads() {
        assertThat(jdbcTemplate).isNotNull();
    }

    @Test
    @DisplayName("平台租户存在且 tenant_id = 0")
    void platformTenantSeeded() {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM sys_tenant WHERE tenant_id = 0 AND tenant_code = 'platform' AND del_flag = '0'",
                Integer.class);
        assertThat(count).isEqualTo(1);
    }

    @Test
    @DisplayName("admin 用户存在且绑定 super_admin")
    void adminSeeded() {
        Integer users = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM sys_user WHERE user_id = 1 AND username = 'admin' AND tenant_id = 0 AND del_flag = '0'",
                Integer.class);
        assertThat(users).isEqualTo(1);

        Integer bindings = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM sys_user_role WHERE tenant_id = 0 AND user_id = 1 AND role_id = 1 AND del_flag = '0'",
                Integer.class);
        assertThat(bindings).isEqualTo(1);
    }

    @Test
    @DisplayName("4 个默认角色（super_admin/tenant_admin/tenant_user/auditor）")
    void rolesSeeded() {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM sys_role WHERE tenant_id = 0 AND del_flag = '0'", Integer.class);
        assertThat(count).isEqualTo(4);

        Integer superAdmin = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM sys_role WHERE tenant_id = 0 AND role_key = 'super_admin' AND data_scope = '1' AND del_flag = '0'",
                Integer.class);
        assertThat(superAdmin).isEqualTo(1);
    }

    @Test
    @DisplayName("50 条菜单 = 15 个 M/C + 35 个 F，去重权限码 47 个")
    void menusSeeded() {
        Integer total = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM sys_menu WHERE tenant_id = 0 AND del_flag = '0'", Integer.class);
        Integer mc = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM sys_menu WHERE tenant_id = 0 AND del_flag = '0' AND menu_type IN ('M','C')",
                Integer.class);
        Integer buttons = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM sys_menu WHERE tenant_id = 0 AND del_flag = '0' AND menu_type = 'F'",
                Integer.class);
        Integer perms = jdbcTemplate.queryForObject(
                "SELECT COUNT(DISTINCT perms) FROM sys_menu WHERE tenant_id = 0 AND del_flag = '0' "
                        + "AND perms IS NOT NULL AND perms <> ''", Integer.class);

        assertThat(total).isEqualTo(50);
        assertThat(mc).isEqualTo(15);
        assertThat(buttons).isEqualTo(35);
        assertThat(perms).isEqualTo(47);
    }

    @Test
    @DisplayName("模板角色授权 100 行（super_admin 50 / tenant_admin 42 / tenant_user 4 / auditor 6）")
    void roleMenuSeeded() {
        Integer total = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM sys_role_menu WHERE tenant_id = 0 AND del_flag = '0'", Integer.class);
        assertThat(total).isEqualTo(100);

        assertThat(countByRole(1)).isEqualTo(50);
        assertThat(countByRole(2)).isEqualTo(42);
        assertThat(countByRole(3)).isEqualTo(4);
        assertThat(countByRole(4)).isEqualTo(6);
    }

    @Test
    @DisplayName("tenant_admin 已授予字典菜单 1600~1603（Lead 裁决 D-21）")
    void tenantAdminHasDictMenus() {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM sys_role_menu WHERE tenant_id = 0 AND role_id = 2 AND del_flag = '0' "
                        + "AND menu_id IN (1600, 1601, 1602, 1603)", Integer.class);
        assertThat(count).isEqualTo(4);
    }

    @Test
    @DisplayName("tenant_admin 未授予租户管理 1100~1107")
    void tenantAdminHasNoTenantMenus() {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM sys_role_menu WHERE tenant_id = 0 AND role_id = 2 AND del_flag = '0' "
                        + "AND menu_id BETWEEN 1100 AND 1107", Integer.class);
        assertThat(count).isZero();
    }

    private Integer countByRole(long roleId) {
        return jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM sys_role_menu WHERE tenant_id = 0 AND role_id = ? AND del_flag = '0'",
                Integer.class, roleId);
    }
}
