package com.mt.system.mapper;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

/**
 * 角色-部门关联 Mapper（仅 {@code data_scope=2} 有数据）。
 * <p>
 * 该表无自增主键，故不继承 {@code BaseMapper}；读写一律用显式 SQL
 *
 * @author shang
 */
@Mapper
public interface SysRoleDeptMapper {

    @Select("""
            SELECT dept_id FROM sys_role_dept
            WHERE tenant_id = #{tenantId} AND role_id = #{roleId} AND del_flag = '0'
            """)
    List<Long> selectDeptIdsByRole(@Param("tenantId") long tenantId, @Param("roleId") long roleId);

    @Select("""
            SELECT COUNT(1) FROM sys_role_dept
            WHERE tenant_id = #{tenantId} AND role_id = #{roleId} AND dept_id = #{deptId} AND del_flag = '2'
            """)
    int countDeleted(@Param("tenantId") long tenantId,
                     @Param("roleId") long roleId,
                     @Param("deptId") long deptId);

    @Insert("""
            INSERT INTO sys_role_dept (tenant_id, role_id, dept_id, create_by, create_time, del_flag)
            VALUES (#{tenantId}, #{roleId}, #{deptId}, #{createBy}, NOW(), '0')
            """)
    int insertOne(@Param("tenantId") long tenantId,
                  @Param("roleId") long roleId,
                  @Param("deptId") long deptId,
                  @Param("createBy") long createBy);

    @Update("""
            UPDATE sys_role_dept SET del_flag = '0'
            WHERE tenant_id = #{tenantId} AND role_id = #{roleId} AND dept_id = #{deptId} AND del_flag = '2'
            """)
    int reviveOne(@Param("tenantId") long tenantId,
                  @Param("roleId") long roleId,
                  @Param("deptId") long deptId);

    @Update("""
            UPDATE sys_role_dept SET del_flag = '2'
            WHERE tenant_id = #{tenantId} AND role_id = #{roleId} AND del_flag = '0'
            """)
    int deleteByRole(@Param("tenantId") long tenantId, @Param("roleId") long roleId);

    @Update("""
            UPDATE sys_role_dept SET del_flag = '2'
            WHERE tenant_id = #{tenantId} AND role_id = #{roleId} AND dept_id = #{deptId} AND del_flag = '0'
            """)
    int deleteOne(@Param("tenantId") long tenantId,
                  @Param("roleId") long roleId,
                  @Param("deptId") long deptId);
}
