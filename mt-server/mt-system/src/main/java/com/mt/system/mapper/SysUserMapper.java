package com.mt.system.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.mt.framework.security.DataScope;
import com.mt.system.dto.UserQuery;
import com.mt.system.entity.SysUser;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * 用户 Mapper。
 * <p>
 * 所有查询都会由租户拦截器自动追加 {@code tenant_id = ?}（当前上下文租户）
 * 因此调用方必须先把上下文切到目标租户（{@code TenantContext.runAs}）。
 *
 * @author shang
 */
@Mapper
public interface SysUserMapper extends BaseMapper<SysUser> {

    @Select("""
            SELECT user_id, tenant_id, dept_id, username, nickname, password, email, phone, gender,
                   avatar, status, login_ip, login_time, remark,
                   create_by, create_time, update_by, update_time, del_flag
            FROM sys_user
            WHERE username = #{username} AND del_flag = '0'
            LIMIT 1
            """)
    SysUser selectByUsername(@Param("username") String username);

    @Update("""
            UPDATE sys_user
            SET login_ip = #{loginIp}, login_time = #{loginTime}, update_time = #{loginTime}
            WHERE user_id = #{userId} AND del_flag = '0'
            """)
    int updateLoginInfo(@Param("userId") long userId,
                        @Param("loginIp") String loginIp,
                        @Param("loginTime") java.time.LocalDateTime loginTime);

    /** 部门名称（会话快照用，避免每请求查库） */
    @Select("""
            SELECT dept_name FROM sys_dept
            WHERE dept_id = #{deptId} AND del_flag = '0'
            LIMIT 1
            """)
    String selectDeptName(@Param("deptId") Long deptId);

    /**
     * 用户分页（F-21）：租户上下文内 + <b>数据范围过滤</b>（F-42）。
     */
    @DataScope(table = "sys_user", deptColumn = "dept_id", userColumn = "create_by")
    @Select("""
            <script>
            SELECT user_id, tenant_id, dept_id, username, nickname, phone, status, create_time
            FROM sys_user
            WHERE del_flag = '0'
            <if test="q.username != null and q.username != ''">AND username LIKE CONCAT('%', #{q.username}, '%')</if>
            <if test="q.nickname != null and q.nickname != ''">AND nickname LIKE CONCAT('%', #{q.nickname}, '%')</if>
            <if test="q.phone != null and q.phone != ''">AND phone LIKE CONCAT('%', #{q.phone}, '%')</if>
            <if test="q.status != null and q.status != ''">AND status = #{q.status}</if>
            <if test="q.deptId != null">AND dept_id = #{q.deptId}</if>
            ORDER BY create_time DESC, user_id
            </script>
            """)
    IPage<SysUser> selectPageInScope(IPage<SysUser> page, @Param("q") UserQuery q);

    /**
     * 用户分页（平台上下文，跨租户，F-21 规则 2）：调用方必须用 {@code @IgnoreTenant} 包裹。
     */
    @Select("""
            <script>
            SELECT user_id, tenant_id, dept_id, username, nickname, phone, status, create_time
            FROM sys_user
            WHERE del_flag = '0'
            <if test="q.username != null and q.username != ''">AND username LIKE CONCAT('%', #{q.username}, '%')</if>
            <if test="q.nickname != null and q.nickname != ''">AND nickname LIKE CONCAT('%', #{q.nickname}, '%')</if>
            <if test="q.phone != null and q.phone != ''">AND phone LIKE CONCAT('%', #{q.phone}, '%')</if>
            <if test="q.status != null and q.status != ''">AND status = #{q.status}</if>
            <if test="q.deptId != null">AND dept_id = #{q.deptId}</if>
            ORDER BY tenant_id, create_time DESC, user_id
            </script>
            """)
    IPage<SysUser> selectPageAllTenants(IPage<SysUser> page, @Param("q") UserQuery q);

    /** 批量取部门名称（列表页避免 N+1） */
    @Select("""
            <script>
            SELECT dept_id, dept_name FROM sys_dept
            WHERE del_flag = '0' AND dept_id IN
            <foreach collection="ids" item="id" open="(" separator="," close=")">#{id}</foreach>
            </script>
            """)
    List<Map<String, Object>> selectDeptNames(@Param("ids") Collection<Long> ids);

    /** 批量取用户角色名称（列表页避免 N+1） */
    @Select("""
            <script>
            SELECT ur.user_id AS user_id, r.role_name AS role_name
            FROM sys_user_role ur
            JOIN sys_role r ON r.role_id = ur.role_id AND r.tenant_id = ur.tenant_id
            WHERE ur.del_flag = '0' AND r.del_flag = '0'
              AND ur.user_id IN
            <foreach collection="ids" item="id" open="(" separator="," close=")">#{id}</foreach>
            ORDER BY r.role_sort, r.role_id
            </script>
            """)
    List<Map<String, Object>> selectRoleNamesByUserIds(@Param("ids") Collection<Long> ids);

    /** 各租户用户数（F-01 userCount）：调用方必须用 {@code @IgnoreTenant} 包裹 */
    @Select("""
            SELECT tenant_id AS tenant_id, COUNT(1) AS user_count
            FROM sys_user
            WHERE del_flag = '0'
            GROUP BY tenant_id
            """)
    List<Map<String, Object>> countUsersGroupByTenant();

    /** 逻辑删除：改写 username 后缀 + 置 del_flag=2（C-02） */
    @Update("""
            UPDATE sys_user SET username = #{deletedUsername}, del_flag = '2', update_time = NOW()
            WHERE user_id = #{userId} AND del_flag = '0'
            """)
    int logicalDelete(@Param("userId") long userId, @Param("deletedUsername") String deletedUsername);

    // ==================== 归属校验（先查后写，permission-model §6.1 步骤 6/7） ====================

    /** ① 租户 + 数据范围（正常拦截器生效） */
    @DataScope(table = "sys_user", deptColumn = "dept_id", userColumn = "create_by")
    @Select("""
            SELECT user_id, tenant_id, dept_id, username, nickname, phone, email, gender, avatar,
                   status, remark, login_ip, login_time, create_by, create_time, del_flag
            FROM sys_user WHERE user_id = #{id} AND del_flag = '0'
            """)
    SysUser selectByIdInScope(@Param("id") long id);

    /** ③ 仅租户、不带数据范围（判断是否"租户内但超范围"） */
    @Select("""
            SELECT user_id, tenant_id, dept_id, username, nickname, phone, email, gender, avatar,
                   status, remark, login_ip, login_time, create_by, create_time, del_flag
            FROM sys_user WHERE user_id = #{id} AND del_flag = '0'
            """)
    SysUser selectByIdInTenant(@Param("id") long id);

    /** ② 忽略租户（判断是否"跨租户"）：调用方必须用 {@code @IgnoreTenant} 包裹 */
    @Select("""
            SELECT user_id, tenant_id, dept_id, username, nickname, phone, email, gender, avatar,
                   status, remark, login_ip, login_time, create_by, create_time, del_flag
            FROM sys_user WHERE user_id = #{id} AND del_flag = '0'
            """)
    SysUser selectByIdIgnoreTenant(@Param("id") long id);
}
