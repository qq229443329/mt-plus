package com.mt.system.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.mt.system.entity.SysLoginLog;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDateTime;

/**
 * 登录日志 Mapper。租户隔离由拦截器注入（日志表<b>不</b>豁免）。
 *
 * @author shang
 */
@Mapper
public interface SysLoginLogMapper extends BaseMapper<SysLoginLog> {

    @Select("""
            <script>
            SELECT info_id, tenant_id, username, ipaddr, login_location, browser, os, status, msg, login_time
            FROM sys_login_log
            WHERE login_time &gt;= #{begin} AND login_time &lt;= #{end}
            <if test="username != null and username != ''">AND username LIKE CONCAT('%', #{username}, '%')</if>
            <if test="status != null and status != ''">AND status = #{status}</if>
            <if test="ipaddr != null and ipaddr != ''">AND ipaddr LIKE CONCAT('%', #{ipaddr}, '%')</if>
            ORDER BY login_time DESC, info_id DESC
            </script>
            """)
    IPage<SysLoginLog> selectPageByCondition(IPage<SysLoginLog> page,
                                             @Param("username") String username,
                                             @Param("status") String status,
                                             @Param("ipaddr") String ipaddr,
                                             @Param("begin") LocalDateTime begin,
                                             @Param("end") LocalDateTime end);

    /** 平台上下文跨租户分页（调用方用 @IgnoreTenant 包裹） */
    @Select("""
            <script>
            SELECT info_id, tenant_id, username, ipaddr, login_location, browser, os, status, msg, login_time
            FROM sys_login_log
            WHERE login_time &gt;= #{begin} AND login_time &lt;= #{end}
            <if test="username != null and username != ''">AND username LIKE CONCAT('%', #{username}, '%')</if>
            <if test="status != null and status != ''">AND status = #{status}</if>
            <if test="ipaddr != null and ipaddr != ''">AND ipaddr LIKE CONCAT('%', #{ipaddr}, '%')</if>
            ORDER BY login_time DESC, info_id DESC
            </script>
            """)
    IPage<SysLoginLog> selectPageAllTenants(IPage<SysLoginLog> page,
                                            @Param("username") String username,
                                            @Param("status") String status,
                                            @Param("ipaddr") String ipaddr,
                                            @Param("begin") LocalDateTime begin,
                                            @Param("end") LocalDateTime end);
}
