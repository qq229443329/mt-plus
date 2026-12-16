package com.mt.system.support;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.mt.system.entity.SysMenu;
import com.mt.system.entity.SysRole;
import com.mt.system.mapper.SysMenuMapper;
import com.mt.system.mapper.SysRoleMapper;
import com.mt.system.mapper.SysRoleMenuMapper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 租户开通正向计数与授权写入失败时整体失败。
 *
 * @author shang
 */
@ExtendWith(MockitoExtension.class)
class TenantProvisionerTest {

    private static final long NEW_TENANT = 99L;

    /**
     * MyBatis-Plus 3.5.17 的 Lambda 条件构造器要求实体 TableInfo 已注册
     * （纯 Mockito 单测没有 MyBatis 容器初始化，需手工注册，否则报
     * {@code can not find lambda cache for this entity}）。
     */
    @BeforeAll
    static void initLambdaCache() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, SysMenu.class);
        TableInfoHelper.initTableInfo(assistant, SysRole.class);
    }

    @Mock
    private SysMenuMapper menuMapper;
    @Mock
    private SysRoleMapper roleMapper;
    @Mock
    private SysRoleMenuMapper roleMenuMapper;

    @InjectMocks
    private TenantProvisioner provisioner;

    @Test
    @DisplayName("provision：1 菜单 + 1 角色 + 1 授权 → Result(1,1,1)")
    void provisionSuccess() {
        stubTemplate();
        doAnswer(inv -> {
            SysMenu copy = inv.getArgument(0);
            copy.setMenuId(10001L);
            return 1;
        }).when(menuMapper).insert(any(SysMenu.class));
        doAnswer(inv -> {
            SysRole copy = inv.getArgument(0);
            copy.setRoleId(20001L);
            return 1;
        }).when(roleMapper).insert(any(SysRole.class));

        TenantProvisioner.Result result = provisioner.provision(NEW_TENANT, 1L);
        assertThat(result.menuCount()).isEqualTo(1);
        assertThat(result.roleCount()).isEqualTo(1);
        assertThat(result.roleMenuCount()).isEqualTo(1);
        verify(roleMenuMapper).insertOne(NEW_TENANT, 20001L, 10001L, 1L);
    }

    @Test
    @DisplayName("授权写入抛错：provision 失败（事务外层回滚）")
    void provisionFailsOnGrantInsert() {
        stubTemplate();
        doAnswer(inv -> {
            SysMenu copy = inv.getArgument(0);
            copy.setMenuId(10001L);
            return 1;
        }).when(menuMapper).insert(any(SysMenu.class));
        doAnswer(inv -> {
            SysRole copy = inv.getArgument(0);
            copy.setRoleId(20001L);
            return 1;
        }).when(roleMapper).insert(any(SysRole.class));
        doThrow(new RuntimeException("grant insert failed"))
                .when(roleMenuMapper).insertOne(anyLong(), anyLong(), anyLong(), anyLong());

        assertThatThrownBy(() -> provisioner.provision(NEW_TENANT, 1L))
                .isInstanceOf(RuntimeException.class)
                .hasMessageContaining("grant insert failed");
    }

    private void stubTemplate() {
        SysMenu menu = new SysMenu();
        menu.setMenuId(1100L);
        menu.setParentId(0L);
        menu.setMenuName("用户管理");
        menu.setMenuType("C");
        menu.setOrderNum(1);

        SysRole role = new SysRole();
        role.setRoleId(501L);
        role.setRoleKey("tenant_admin");
        role.setRoleName("租户管理员");

        when(menuMapper.selectList(any())).thenReturn(List.of(menu));
        when(roleMapper.selectList(any())).thenReturn(List.of(role));
        when(roleMenuMapper.selectTemplateGrants())
                .thenReturn(List.of(Map.of("role_id", 501L, "menu_id", 1100L)));
    }
}