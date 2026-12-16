package com.mt.system.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.mt.system.entity.SysDept;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

/**
 * 部门 Mapper。
 *
 * @author shang
 */
@Mapper
public interface SysDeptMapper extends BaseMapper<SysDept> {

    /**
     * 取该租户全部未删除部门（仅 3 列），用于在内存中计算"本部门及以下"。
     * <p>
     * 为什么不在 SQL 里做 {@code ancestors LIKE} / {@code FIND_IN_SET}：
     * ① {@code FIND_IN_SET} 为 MySQL 专有函数；
     * ② 单租户部门数 ≤100（N-03），内存 BFS 成本可忽略；
     * ③ 结果由 {@code DataScopeService} 的规则缓存兜住，不会每请求执行。
     */
    @Select("""
            SELECT dept_id, parent_id, ancestors
            FROM sys_dept
            WHERE tenant_id = #{tenantId} AND del_flag = '0'
            """)
    List<SysDept> selectAllForTree(@Param("tenantId") long tenantId);

    @Select("""
            SELECT COUNT(1) FROM sys_dept
            WHERE parent_id = #{deptId} AND del_flag = '0'
            """)
    long countChildren(@Param("deptId") long deptId);

    @Select("""
            SELECT COUNT(1) FROM sys_user
            WHERE dept_id = #{deptId} AND del_flag = '0'
            """)
    long countUsers(@Param("deptId") long deptId);

    @Update("""
            UPDATE sys_dept SET ancestors = #{ancestors}, update_by = #{updateBy}, update_time = NOW()
            WHERE dept_id = #{deptId} AND del_flag = '0'
            """)
    int updateAncestors(@Param("deptId") long deptId,
                        @Param("ancestors") String ancestors,
                        @Param("updateBy") long updateBy);

    /** 逻辑删除：改写 dept_name 后缀 + 置 del_flag=2（C-02） */
    @Update("""
            UPDATE sys_dept SET dept_name = #{deletedName}, del_flag = '2', update_time = NOW()
            WHERE dept_id = #{deptId} AND del_flag = '0'
            """)
    int logicalDelete(@Param("deptId") long deptId, @Param("deletedName") String deletedName);

    /** 删除部门后清理角色-部门关联（F-20 规则 3） */
    @Update("""
            UPDATE sys_role_dept SET del_flag = '2'
            WHERE dept_id = #{deptId} AND del_flag = '0'
            """)
    int deleteRoleDeptRefs(@Param("deptId") long deptId);

    /** 忽略租户按主键查（跨租户存在性探测用，调用方需 @IgnoreTenant） */
    @Select("""
            SELECT dept_id, tenant_id, parent_id, ancestors, dept_name, order_num, leader, phone, email,
                   status, create_by, create_time, update_by, update_time, del_flag
            FROM sys_dept WHERE dept_id = #{deptId} AND del_flag = '0'
            """)
    SysDept selectByIdIgnoreTenant(@Param("deptId") long deptId);
}