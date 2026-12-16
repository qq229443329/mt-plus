package com.mt.framework.security;

import com.mt.framework.cache.InMemoryCacheStore;
import com.mt.framework.spi.OrgDataProvider;
import com.mt.framework.spi.PermissionDataProvider;
import com.mt.framework.spi.RoleScope;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 多角色数据范围合并。
 * <p>
 * 纯计算（无 Spring），直接断言合并结果；SQL 生成在 {@code DataPermissionOrderTest} 里断言。
 *
 * @author shang
 */
class DataScopeServiceTest {

    private PermissionDataProvider permissionDataProvider;
    private OrgDataProvider orgDataProvider;
    private DataScopeService service;

    @BeforeEach
    void setUp() {
        permissionDataProvider = mock(PermissionDataProvider.class);
        orgDataProvider = mock(OrgDataProvider.class);
        service = new DataScopeService(permissionDataProvider, orgDataProvider, new InMemoryCacheStore());
    }

    private static RoleScope role(long id, String roleKey, String dataScope, Long... deptIds) {
        return new RoleScope(id, "角色" + id, roleKey, dataScope, List.of(deptIds));
    }

    private void givenRoles(RoleScope... scopes) {
        when(permissionDataProvider.loadRoleScopes(anyLong(), anyLong())).thenReturn(List.of(scopes));
    }

    @Test
    @DisplayName("无任何启用角色 → 空集（AC-26-4：列表空，不是全部数据）")
    void noRoleIsEmpty() {
        givenRoles();
        DataScopeRule rule = service.compute(1L, 100L, 1004L);
        assertThat(rule.isEmpty()).isTrue();
        assertThat(rule.all()).isFalse();
        assertThat(rule.includeSelf()).isFalse();
    }

    @Test
    @DisplayName("任一角色为 1 → 全部数据短路（AC-26-2）")
    void allScopeShortCircuits() {
        givenRoles(role(1, "r1", "3"), role(2, "r2", "1"), role(3, "r3", "5"));
        DataScopeRule rule = service.compute(1L, 100L, 1004L);
        assertThat(rule.all()).isTrue();
        assertThat(rule.deptIds()).isEmpty();
    }

    @Test
    @DisplayName("多角色部门维度取并集（scope3=1004 ∪ scope2=[1002] → {1002,1004}，AC-26-1）")
    void deptUnion() {
        givenRoles(role(1, "r1", "3"), role(2, "r2", "2", 1002L));
        DataScopeRule rule = service.compute(1L, 100L, 1004L);
        assertThat(rule.all()).isFalse();
        assertThat(rule.deptIds()).containsExactlyInAnyOrder(1002L, 1004L);
        assertThat(rule.includeSelf()).isFalse();
    }

    @Test
    @DisplayName("scope4 本部门及以下 → 本部门 + 全部子孙")
    void deptAndDescendants() {
        givenRoles(role(1, "r1", "4"));
        when(orgDataProvider.loadDeptAndDescendants(1L, 1004L)).thenReturn(Set.of(1004L, 1005L, 1006L));
        DataScopeRule rule = service.compute(1L, 100L, 1004L);
        assertThat(rule.deptIds()).containsExactlyInAnyOrder(1004L, 1005L, 1006L);
    }

    @Test
    @DisplayName("存在 scope5 → 追加『仅本人』维度（与部门维度并存 → OR）")
    void selfDimension() {
        givenRoles(role(1, "r1", "3"), role(2, "r2", "5"));
        DataScopeRule rule = service.compute(1L, 100L, 1004L);
        assertThat(rule.includeSelf()).isTrue();
        assertThat(rule.deptIds()).containsExactly(1004L);
        assertThat(rule.userId()).isEqualTo(100L);
    }

    @Test
    @DisplayName("用户无部门且角色为 scope3 → 部门集合为空（不报错，退化为空集）")
    void nullDeptWithScope3() {
        givenRoles(role(1, "r1", "3"));
        DataScopeRule rule = service.compute(1L, 100L, null);
        assertThat(rule.deptIds()).isEmpty();
        assertThat(rule.isEmpty()).isTrue();
    }

    @Test
    @DisplayName("停用角色不参与合并（provider 只返回启用角色，AC-26-3）")
    void disabledRoleExcluded() {
        // provider 语义：只返回 status='0' 的角色；此处模拟"只剩 scope2"
        givenRoles(role(2, "r2", "2", 1002L));
        DataScopeRule rule = service.compute(1L, 100L, 1004L);
        assertThat(rule.deptIds()).containsExactly(1002L);
    }

    @Test
    @DisplayName("encode/decode 往返一致（缓存编码）")
    void encodeDecodeRoundTrip() {
        DataScopeRule rule = DataScopeRule.of(Set.of(1002L, 1004L), true, 7L);
        DataScopeRule decoded = DataScopeRule.decode(rule.encode(), 7L);
        assertThat(decoded.deptIds()).containsExactlyInAnyOrder(1002L, 1004L);
        assertThat(decoded.includeSelf()).isTrue();
        assertThat(decoded.all()).isFalse();

        DataScopeRule allRule = DataScopeRule.all(7L);
        assertThat(DataScopeRule.decode(allRule.encode(), 7L).all()).isTrue();
    }

    @Test
    @DisplayName("结果走缓存：第二次计算不再调用 provider")
    void cached() {
        givenRoles(role(1, "r1", "3"));
        service.resolve(1L, 100L, 1004L);
        service.resolve(1L, 100L, 1004L);
        org.mockito.Mockito.verify(permissionDataProvider, org.mockito.Mockito.times(1))
                .loadRoleScopes(1L, 100L);
    }
}
