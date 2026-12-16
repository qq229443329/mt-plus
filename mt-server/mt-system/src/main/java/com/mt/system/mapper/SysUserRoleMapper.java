package com.mt.system.mapper;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

/**
 * 用户-角色关联 Mapper（无自增主键，故不继承 {@code BaseMapper}）。
 * <p>
 * 写入策略 = "复活式写入"：
 * 存在 {@code del_flag='2'} 的同键行则 UPDATE 回 0，否则 INSERT。
 * 这样"授权→撤销→再授权→再撤销"永不触发唯一键冲突。
 *
 * @author shang
 */
@Mapper
public interface SysUserRoleMapper {

    @Select("""
            SELECT role_id FROM sys_user_role
            WHERE tenant_id = #{tenantId} AND user_id = #{userId} AND del_flag = '0'
            """)
    List<Long> selectRoleIdsByUser(@Param("tenantId") long tenantId, @Param("userId") long userId);

    @Select("""
            SELECT DISTINCT user_id FROM sys_user_role
            WHERE tenant_id = #{tenantId} AND role_id = #{roleId} AND del_flag = '0'
            """)
    List<Long> selectUserIdsByRole(@Param("tenantId") long tenantId, @Param("roleId") long roleId);

    @Select("""
            SELECT COUNT(1) FROM sys_user_role
            WHERE tenant_id = #{tenantId} AND user_id = #{userId} AND role_id = #{roleId} AND del_flag = '2'
            """)
    int countDeleted(@Param("tenantId") long tenantId,
                     @Param("userId") long userId,
                     @Param("roleId") long roleId);

    @Insert("""
            INSERT INTO sys_user_role (tenant_id, user_id, role_id, create_by, create_time, del_flag)
            VALUES (#{tenantId}, #{userId}, #{roleId}, #{createBy}, NOW(), '0')
            """)
    int insertOne(@Param("tenantId") long tenantId,
                  @Param("userId") long userId,
                  @Param("roleId") long roleId,
                  @Param("createBy") long createBy);

    @Update("""
            UPDATE sys_user_role SET del_flag = '0'
            WHERE tenant_id = #{tenantId} AND user_id = #{userId} AND role_id = #{roleId} AND del_flag = '2'
            """)
    int reviveOne(@Param("tenantId") long tenantId,
                  @Param("userId") long userId,
                  @Param("roleId") long roleId);

    @Update("""
            UPDATE sys_user_role SET del_flag = '2'
            WHERE tenant_id = #{tenantId} AND user_id = #{userId} AND del_flag = '0'
            """)
    int deleteByUser(@Param("tenantId") long tenantId, @Param("userId") long userId);

    @Update("""
            UPDATE sys_user_role SET del_flag = '2'
            WHERE tenant_id = #{tenantId} AND user_id = #{userId} AND role_id = #{roleId} AND del_flag = '0'
            """)
    int deleteOne(@Param("tenantId") long tenantId,
                  @Param("userId") long userId,
                  @Param("roleId") long roleId);

    /** 删除角色时清理该角色的全部绑定（F-32 规则 2） */
    @Update("""
            UPDATE sys_user_role SET del_flag = '2'
            WHERE tenant_id = #{tenantId} AND role_id = #{roleId} AND del_flag = '0'
            """)
    int deleteByUserRole(@Param("tenantId") long tenantId, @Param("roleId") long roleId);
}
