package com.mt.system.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.mt.system.entity.SysMenu;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/**
 * 菜单 Mapper。
 * <p>
 * 三条核心查询（权限计算 / 动态路由 / 超管全集）都带显式 {@code tenant_id} 条件
 * 租户拦截器会再追加一次（语义一致，AND 关系）。
 *
 * @author shang
 */
@Mapper
public interface SysMenuMapper extends BaseMapper<SysMenu> {

    /**
     * 用户权限码集合：启用角色 → sys_role_menu → sys_menu.perms（非空、status=0、del_flag=0）去重。
     */
    @Select("""
            SELECT DISTINCT m.perms
            FROM sys_user_role ur
            JOIN sys_role r      ON r.role_id  = ur.role_id  AND r.tenant_id = ur.tenant_id
            JOIN sys_role_menu rm ON rm.role_id = r.role_id   AND rm.tenant_id = r.tenant_id
            JOIN sys_menu m       ON m.menu_id  = rm.menu_id  AND m.tenant_id = rm.tenant_id
            WHERE ur.tenant_id = #{tenantId}
              AND ur.user_id   = #{userId}
              AND ur.del_flag = '0'
              AND r.del_flag  = '0' AND r.status = '0'
              AND rm.del_flag = '0'
              AND m.del_flag  = '0' AND m.status = '0'
              AND m.perms IS NOT NULL AND m.perms <> ''
            """)
    List<String> selectPermsByUser(@Param("tenantId") long tenantId, @Param("userId") long userId);

    /**
     * 用户可见菜单（仅 M/C，status=0），按 parent_id + order_num 排序。
     */
    @Select("""
            SELECT DISTINCT m.menu_id, m.parent_id, m.menu_name, m.menu_type, m.path, m.component,
                   m.perms, m.icon, m.order_num, m.visible
            FROM sys_user_role ur
            JOIN sys_role r      ON r.role_id  = ur.role_id  AND r.tenant_id = ur.tenant_id
            JOIN sys_role_menu rm ON rm.role_id = r.role_id   AND rm.tenant_id = r.tenant_id
            JOIN sys_menu m       ON m.menu_id  = rm.menu_id  AND m.tenant_id = rm.tenant_id
            WHERE ur.tenant_id = #{tenantId}
              AND ur.user_id   = #{userId}
              AND ur.del_flag = '0'
              AND r.del_flag  = '0' AND r.status = '0'
              AND rm.del_flag = '0'
              AND m.del_flag  = '0' AND m.status = '0'
              AND m.menu_type IN ('M', 'C')
            ORDER BY m.parent_id, m.order_num
            """)
    List<SysMenu> selectMenusByUser(@Param("tenantId") long tenantId, @Param("userId") long userId);

    /**
     * 该租户菜单副本的全量权限码（super_admin 短路；AC-23-4 期望 45 个）。
     */
    @Select("""
            SELECT DISTINCT perms
            FROM sys_menu
            WHERE tenant_id = #{tenantId}
              AND status = '0' AND del_flag = '0'
              AND perms IS NOT NULL AND perms <> ''
            """)
    List<String> selectAllPerms(@Param("tenantId") long tenantId);

    @Select("""
            SELECT COUNT(1) FROM sys_menu WHERE parent_id = #{menuId} AND del_flag = '0'
            """)
    long countChildren(@Param("menuId") long menuId);

    /** 该租户菜单副本的全部 M/C 节点（平台管理员进入租户上下文时的路由来源） */
    @Select("""
            SELECT menu_id, parent_id, menu_name, menu_type, path, component, perms, icon, order_num, visible
            FROM sys_menu
            WHERE tenant_id = #{tenantId} AND status = '0' AND del_flag = '0'
              AND menu_type IN ('M', 'C')
            ORDER BY parent_id, order_num
            """)
    List<SysMenu> selectAllMenuNodes(@Param("tenantId") long tenantId);

    /** 逻辑删除：改写 menu_name 后缀 + 置 del_flag=2（C-02；该表唯一索引不含 del_flag） */
    @org.apache.ibatis.annotations.Update("""
            UPDATE sys_menu SET menu_name = #{deletedName}, del_flag = '2', update_time = NOW()
            WHERE menu_id = #{menuId} AND del_flag = '0'
            """)
    int logicalDelete(@Param("menuId") long menuId, @Param("deletedName") String deletedName);

    /** 删除菜单后清理角色授权关联（F-39 规则 2） */
    @org.apache.ibatis.annotations.Update("""
            UPDATE sys_role_menu SET del_flag = '2' WHERE menu_id = #{menuId} AND del_flag = '0'
            """)
    int deleteRoleMenuRefs(@Param("menuId") long menuId);

    /** 忽略租户按主键查（跨租户存在性探测用，调用方需 @IgnoreTenant） */
    @Select("""
            SELECT menu_id, tenant_id, parent_id, menu_name, menu_type, path, component, perms, icon,
                   order_num, visible, status, remark, create_by, create_time, update_by, update_time, del_flag
            FROM sys_menu WHERE menu_id = #{menuId} AND del_flag = '0'
            """)
    SysMenu selectByIdIgnoreTenant(@Param("menuId") long menuId);
}