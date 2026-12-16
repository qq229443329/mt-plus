package com.mt.admin;

import com.mt.admin.testsupport.SqlCapture;
import com.mt.demo.mapper.ScopeProbeMapper;
import com.mt.framework.tenant.TenantContext;
import com.mt.framework.tenant.TenantInfo;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 数据权限注入的<b>顺序与职责边界</b>。
 * <p>
 * 硬断言（不可放宽）：
 * <ol>
 * <li>最终 SQL 中 <b>{@code tenant_id} 条件出现在 {@code dept_id} 条件之前</b>，且两者以 {@code AND} 连接；</li>
 * <li>数据权限<b>只做 AND 追加</b>，永不覆盖/删除租户条件；</li>
 * <li>5 类范围分别生成正确条件，无角色 → {@code 1 = 2} 空集。</li>
 * </ol>
 * 同时做数据级断言（行数），避免只靠 SQL 文本。
 *
 * @author shang
 */
@SpringBootTest
@ActiveProfiles("mysql")
class DataPermissionOrderTest {

    private static final long TENANT = 1L;
    private static final long DEPT_MARKET = 1004L;
    private static final long DEPT_DEV = 1002L;
    private static final long USER_MGR = 301L;
    private static final long USER_OTHER = 302L;

    @Autowired
    private ScopeProbeMapper scopeProbeMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private com.mt.framework.security.DataScopeService dataScopeService;

    @BeforeEach
    void prepareFixtures() {
        cleanFixtures();
        // 关键：数据范围规则按 (tenantId,userId) 缓存，测试内改角色绑定后必须显式失效，
        // 否则第一条用例的结果会污染后续用例（生产上由"角色变更→INCR 版本"负责）
        dataScopeService.invalidate(TENANT, USER_MGR);
        jdbcTemplate.update("""
                INSERT INTO sys_tenant (tenant_id, tenant_code, tenant_name, status, create_by, create_time, del_flag)
                VALUES (?, 'tenantA', '租户A', '0', 0, CURRENT_TIMESTAMP, '0')
                """, TENANT);
        jdbcTemplate.update("""
                INSERT INTO sys_dept (dept_id, tenant_id, parent_id, ancestors, dept_name, order_num, status,
                                      create_by, create_time, del_flag)
                VALUES (1002, ?, 0, '0', '研发部', 1, '0', 0, CURRENT_TIMESTAMP, '0')
                """, TENANT);
        jdbcTemplate.update("""
                INSERT INTO sys_dept (dept_id, tenant_id, parent_id, ancestors, dept_name, order_num, status,
                                      create_by, create_time, del_flag)
                VALUES (1004, ?, 0, '0', '市场部', 2, '0', 0, CURRENT_TIMESTAMP, '0')
                """, TENANT);
        // 两个用户同部门，但创建人不同（用于区分 scope3 与 scope5）
        insertUser(USER_MGR, "a_mgr", DEPT_MARKET, USER_MGR);
        insertUser(USER_OTHER, "a_other", DEPT_MARKET, USER_OTHER);

        insertRole(501L, "scope_dept", "3");
        insertRole(502L, "scope_custom", "2");
        insertRole(503L, "scope_all", "1");
        insertRole(504L, "scope_self", "5");
        jdbcTemplate.update("""
                INSERT INTO sys_role_dept (tenant_id, role_id, dept_id, create_by, create_time, del_flag)
                VALUES (?, 502, ?, 0, CURRENT_TIMESTAMP, '0')
                """, TENANT, DEPT_DEV);
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
        cleanFixtures();
    }

    private void cleanFixtures() {
        jdbcTemplate.update("DELETE FROM sys_user_role WHERE tenant_id = ?", TENANT);
        jdbcTemplate.update("DELETE FROM sys_role_dept WHERE tenant_id = ?", TENANT);
        jdbcTemplate.update("DELETE FROM sys_role WHERE tenant_id = ?", TENANT);
        jdbcTemplate.update("DELETE FROM sys_user WHERE tenant_id = ?", TENANT);
        jdbcTemplate.update("DELETE FROM sys_dept WHERE tenant_id = ?", TENANT);
        jdbcTemplate.update("DELETE FROM sys_tenant WHERE tenant_id = ?", TENANT);
    }

    private void insertUser(long userId, String username, long deptId, long createBy) {
        jdbcTemplate.update("""
                INSERT INTO sys_user (user_id, tenant_id, dept_id, username, nickname, password, gender, status,
                                      create_by, create_time, del_flag)
                VALUES (?, ?, ?, ?, ?, 'x', '0', '0', ?, CURRENT_TIMESTAMP, '0')
                """, userId, TENANT, deptId, username, username, createBy);
    }

    private void insertRole(long roleId, String roleKey, String dataScope) {
        jdbcTemplate.update("""
                INSERT INTO sys_role (role_id, tenant_id, role_name, role_key, role_sort, data_scope, status,
                                      create_by, create_time, del_flag)
                VALUES (?, ?, ?, ?, 1, ?, '0', 0, CURRENT_TIMESTAMP, '0')
                """, roleId, TENANT, roleKey, roleKey, dataScope);
    }

    private void bindRole(long roleId) {
        jdbcTemplate.update("""
                INSERT INTO sys_user_role (tenant_id, user_id, role_id, create_by, create_time, del_flag)
                VALUES (?, ?, ?, 0, CURRENT_TIMESTAMP, '0')
                """, TENANT, USER_MGR, roleId);
        dataScopeService.invalidate(TENANT, USER_MGR);
    }

    private void loginAs(long userId, Long deptId) {
        TenantContext.set(TenantInfo.builder()
                .ownerTenantId(TENANT)
                .currentTenantId(TENANT)
                .userId(userId)
                .username("probe")
                .deptId(deptId)
                .build());
    }

    private String runAndCapture() {
        SqlCapture.INSTANCE.clear();
        scopeProbeMapper.selectUsersInScope();
        String sql = SqlCapture.INSTANCE.lastNormalized();
        assertThat(sql).as("必须捕获到最终 SQL").isNotNull();
        return sql;
    }

    @Test
    @DisplayName("顺序：tenant_id 条件在 dept_id 之前，且以 AND 连接（AC-F43-1）")
    void tenantConditionPrecedesDataPermission() {
        bindRole(501L);
        loginAs(USER_MGR, DEPT_MARKET);
        String sql = runAndCapture();

        assertThat(sql).contains("tenant_id = " + TENANT);
        assertThat(sql).contains("dept_id IN (" + DEPT_MARKET + ")");
        // 注意：不能直接 indexOf("dept_id")——SELECT 列清单里也有 dept_id；
        // 必须比较"条件表达式"的位置
        assertThat(sql.indexOf("tenant_id = " + TENANT))
                .isLessThan(sql.indexOf("dept_id IN ("));
        assertThat(sql).contains(" AND ");
        // 数据权限只做 AND 追加：不得出现"OR 掉租户条件"的形态
        assertThat(sql).doesNotContain("OR tenant_id");
    }

    @Test
    @DisplayName("scope=3 本部门 → dept_id IN (当前部门)，只返回本部门数据")
    void scope3OwnDept() {
        bindRole(501L);
        loginAs(USER_MGR, DEPT_MARKET);
        String sql = runAndCapture();

        assertThat(sql).contains("dept_id IN (" + DEPT_MARKET + ")");
        List<Map<String, Object>> rows = scopeProbeMapper.selectUsersInScope();
        assertThat(rows).hasSize(2);
    }

    @Test
    @DisplayName("scope=1 全部数据 → 不注入 dept/create_by 条件")
    void scope1NoDataCondition() {
        bindRole(503L);
        loginAs(USER_MGR, DEPT_MARKET);
        String sql = runAndCapture();

        assertThat(sql).contains("tenant_id = " + TENANT);
        assertThat(sql).doesNotContain("dept_id IN");
        assertThat(sql).doesNotContain("create_by =");
        assertThat(scopeProbeMapper.selectUsersInScope()).hasSize(2);
    }

    @Test
    @DisplayName("scope=5 仅本人 → create_by = 当前用户，只返回自己创建的数据")
    void scope5OnlySelf() {
        bindRole(504L);
        loginAs(USER_MGR, DEPT_MARKET);
        String sql = runAndCapture();

        assertThat(sql).contains("create_by = " + USER_MGR);
        List<Map<String, Object>> rows = scopeProbeMapper.selectUsersInScope();
        assertThat(rows).hasSize(1);
        assertThat(rows.get(0).get("username")).isEqualTo("a_mgr");
    }

    @Test
    @DisplayName("scope=2 自定义部门 → dept_id IN (配置部门)")
    void scope2CustomDept() {
        bindRole(502L);
        loginAs(USER_MGR, DEPT_MARKET);
        String sql = runAndCapture();

        assertThat(sql).contains("dept_id IN (" + DEPT_DEV + ")");
        assertThat(scopeProbeMapper.selectUsersInScope()).isEmpty();
    }

    @Test
    @DisplayName("多角色并集：scope3 ∪ scope5 → (dept_id IN (X) OR create_by = Y)")
    void unionOfDeptAndSelf() {
        bindRole(501L);
        bindRole(504L);
        loginAs(USER_MGR, DEPT_MARKET);
        String sql = runAndCapture();

        assertThat(sql).contains("dept_id IN (" + DEPT_MARKET + ")");
        assertThat(sql).contains("OR sys_user.create_by = " + USER_MGR);
        // 租户条件仍在，且仍是 AND 关系
        assertThat(sql).contains("tenant_id = " + TENANT + " AND (");
        assertThat(scopeProbeMapper.selectUsersInScope()).hasSize(2);
    }

    @Test
    @DisplayName("无任何启用角色 → 1 = 2 空集（AC-26-4：不是全部数据）")
    void noRoleYieldsEmpty() {
        loginAs(USER_MGR, DEPT_MARKET);
        String sql = runAndCapture();

        assertThat(sql).contains("1 = 2");
        assertThat(scopeProbeMapper.selectUsersInScope()).isEmpty();
    }

    @Test
    @DisplayName("停用角色不参与合并 → 退化为空集（AC-26-3）")
    void disabledRoleIgnored() {
        bindRole(501L);
        jdbcTemplate.update("UPDATE sys_role SET status = '1' WHERE tenant_id = ? AND role_id = 501", TENANT);
        dataScopeService.invalidate(TENANT, USER_MGR);
        loginAs(USER_MGR, DEPT_MARKET);
        String sql = runAndCapture();

        assertThat(sql).contains("1 = 2");
        assertThat(scopeProbeMapper.selectUsersInScope()).isEmpty();
    }
}
