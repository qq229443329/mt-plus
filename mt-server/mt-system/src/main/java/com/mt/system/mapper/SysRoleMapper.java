package com.mt.system.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.mt.system.entity.SysRole;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 角色 Mapper。
 *
 * @author shang
 */
@Mapper
public interface SysRoleMapper extends BaseMapper<SysRole> {

    /**
     * 是否为超级管理员：拥有 role_key='super_admin' 的<b>启用</b>角色（permission-model §3.3 短路依据）。
     */
    @Select("""
            SELECT COUNT(1)
            FROM sys_user_role ur
            JOIN sys_role r ON r.role_id = ur.role_id AND r.tenant_id = ur.tenant_id
            WHERE ur.tenant_id = #{tenantId}
              AND ur.user_id = #{userId}
              AND ur.del_flag = '0'
              AND r.del_flag = '0'
              AND r.status = '0'
              AND r.role_key = 'super_admin'
            """)
    long countSuperAdminRole(@Param("tenantId") long tenantId, @Param("userId") long userId);

    /**
     * 用户全部<b>启用</b>角色（/auth/me 展示 + F-44 并集合并的数据来源）。
     */
    @Select("""
            SELECT r.role_id, r.tenant_id, r.role_name, r.role_key, r.role_sort, r.data_scope, r.status, r.del_flag
            FROM sys_user_role ur
            JOIN sys_role r ON r.role_id = ur.role_id AND r.tenant_id = ur.tenant_id
            WHERE ur.tenant_id = #{tenantId}
              AND ur.user_id = #{userId}
              AND ur.del_flag = '0'
              AND r.del_flag = '0'
              AND r.status = '0'
            ORDER BY r.role_sort, r.role_id
            """)
    java.util.List<SysRole> selectRolesByUser(@Param("tenantId") long tenantId, @Param("userId") long userId);

    /** 逻辑删除：改写 role_key / role_name 后缀 + 置 del_flag=2（C-02） */
    @org.apache.ibatis.annotations.Update("""
            UPDATE sys_role
            SET role_key = #{deletedKey}, role_name = #{deletedName}, del_flag = '2', update_time = NOW()
            WHERE role_id = #{roleId} AND del_flag = '0'
            """)
    int logicalDelete(@Param("roleId") long roleId,
                      @Param("deletedKey") String deletedKey,
                      @Param("deletedName") String deletedName);

    /** 忽略租户按主键查（跨租户存在性探测用，调用方需 @IgnoreTenant） */
    @Select("""
            SELECT role_id, tenant_id, role_name, role_key, role_sort, data_scope, status, remark,
                   create_by, create_time, update_by, update_time, del_flag
            FROM sys_role WHERE role_id = #{roleId} AND del_flag = '0'
            """)
    SysRole selectByIdIgnoreTenant(@Param("roleId") long roleId);

    /** 用户已启用的角色名（个人中心 P1 展示用） */
    @Select("""
            SELECT r.role_name
            FROM sys_role r
            JOIN sys_user_role ur ON ur.role_id = r.role_id AND ur.tenant_id = r.tenant_id
            WHERE r.tenant_id = #{tenantId} AND ur.user_id = #{userId}
              AND r.status = '0' AND r.del_flag = '0' AND ur.del_flag = '0'
            ORDER BY r.role_sort, r.role_id
            """)
    java.util.List<String> selectRoleNamesByUser(@Param("tenantId") long tenantId,
                                                 @Param("userId") long userId);
}