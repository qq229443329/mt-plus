package com.mt.framework.spi;

import java.util.List;
import java.util.Set;

/**
 * 权限数据 SPI（由 mt-system 实现）。
 * <p>
 * 路由约定：本接口的实现<b>不标 {@code @DS}</b>；
 * 只要调用方不在任何 {@code @DS} 作用域内，默认 primary 即系统库 {@code master}。
 * 若某条链路可能处于 {@code @DS("demo")} 作用域内，必须显式
 * {@code DynamicDataSourceContextHolder.push("master")} 包裹（DS-3）。
 *
 * @author shang
 */
public interface PermissionDataProvider {

    /**
     * 用户权限码集合：启用角色 → sys_role_menu → sys_menu.perms（非空、status=0、del_flag=0）去重。
     */
    Set<String> loadPermCodes(long tenantId, long userId);

    /**
     * 用户可见菜单（M/C，status=0，按 parent_id + order_num 排序）。
     */
    List<MenuItem> loadUserMenus(long tenantId, long userId);

    /**
     * 该租户菜单副本的全量权限码（super_admin 短路用；AC-23-4 期望 45 个）。
     */
    Set<String> loadAllPermCodes(long tenantId);

    /**
     * 该租户菜单副本的<b>全部 M/C 节点</b>（平台管理员进入租户上下文时的路由来源）。
     * <p>
     * permission-model §2：L1 进入某租户上下文后默认拥有该租户全部菜单权限，
     * 而他在目标租户里并没有角色绑定，因此路由不能按"用户角色授权"算。
     */
    List<MenuItem> loadAllMenus(long tenantId);

    /**
     * 是否为超级管理员（拥有 role_key='super_admin' 的启用角色）。
     */
    boolean isSuperAdmin(long tenantId, long userId);

    /**
     * 用户全部<b>启用</b>角色的数据范围快照（用于 /auth/me 展示与 F-44 并集合并）。
     */
    List<RoleScope> loadRoleScopes(long tenantId, long userId);
}
