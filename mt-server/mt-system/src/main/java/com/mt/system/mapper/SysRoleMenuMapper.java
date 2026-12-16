package com.mt.system.mapper;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;
import java.util.Map;

/**
 * 角色-菜单关联 Mapper（无自增主键，故不继承 {@code BaseMapper}）。
 *
 * @author shang
 */
@Mapper
public interface SysRoleMenuMapper {

    @Select("""
            SELECT menu_id FROM sys_role_menu
            WHERE tenant_id = #{tenantId} AND role_id = #{roleId} AND del_flag = '0'
            """)
    List<Long> selectMenuIdsByRole(@Param("tenantId") long tenantId, @Param("roleId") long roleId);

    /** 模板角色授权（{@code tenant_id=0}），用于租户开通时复制 */
    @Select("""
            SELECT role_id AS role_id, menu_id AS menu_id FROM sys_role_menu
            WHERE tenant_id = 0 AND role_id IN (2, 3, 4) AND del_flag = '0'
            """)
    List<Map<String, Object>> selectTemplateGrants();

    @Insert("""
            INSERT INTO sys_role_menu (tenant_id, role_id, menu_id, create_by, create_time, del_flag)
            VALUES (#{tenantId}, #{roleId}, #{menuId}, #{createBy}, NOW(), '0')
            """)
    int insertOne(@Param("tenantId") long tenantId,
                  @Param("roleId") long roleId,
                  @Param("menuId") long menuId,
                  @Param("createBy") long createBy);

    @Select("""
            SELECT COUNT(1) FROM sys_role_menu
            WHERE tenant_id = #{tenantId} AND role_id = #{roleId} AND menu_id = #{menuId} AND del_flag = '0'
            """)
    int countActive(@Param("tenantId") long tenantId,
                    @Param("roleId") long roleId,
                    @Param("menuId") long menuId);

    @Select("""
            SELECT COUNT(1) FROM sys_role_menu
            WHERE tenant_id = #{tenantId} AND role_id = #{roleId} AND menu_id = #{menuId} AND del_flag = '2'
            """)
    int countDeleted(@Param("tenantId") long tenantId,
                     @Param("roleId") long roleId,
                     @Param("menuId") long menuId);

    @Update("""
            UPDATE sys_role_menu SET del_flag = '0'
            WHERE tenant_id = #{tenantId} AND role_id = #{roleId} AND menu_id = #{menuId} AND del_flag = '2'
            """)
    int reviveOne(@Param("tenantId") long tenantId,
                  @Param("roleId") long roleId,
                  @Param("menuId") long menuId);

    @Update("""
            UPDATE sys_role_menu SET del_flag = '2'
            WHERE tenant_id = #{tenantId} AND role_id = #{roleId} AND del_flag = '0'
            """)
    int deleteByRole(@Param("tenantId") long tenantId, @Param("roleId") long roleId);

    @Update("""
            UPDATE sys_role_menu SET del_flag = '2'
            WHERE tenant_id = #{tenantId} AND role_id = #{roleId} AND menu_id = #{menuId} AND del_flag = '0'
            """)
    int deleteOne(@Param("tenantId") long tenantId,
                  @Param("roleId") long roleId,
                  @Param("menuId") long menuId);

    /** 引用该菜单的角色（权限码变更时失效缓存用） */
    @Select("""
            SELECT DISTINCT role_id FROM sys_role_menu
            WHERE menu_id = #{menuId} AND del_flag = '0'
            """)
    List<Long> selectRoleIdsByMenu(@Param("menuId") long menuId);
}
