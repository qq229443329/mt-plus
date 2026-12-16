package com.mt.system.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.mt.system.entity.SysOperLog;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDateTime;

/**
 * 操作日志 Mapper。租户隔离由拦截器注入（日志表<b>不</b>豁免）。
 *
 * @author shang
 */
@Mapper
public interface SysOperLogMapper extends BaseMapper<SysOperLog> {

    @Select("""
            <script>
            SELECT oper_id, tenant_id, title, business_type, method, request_method, oper_name, dept_name,
                   oper_url, oper_ip, oper_param, json_result, status, error_msg, cost_time, oper_time
            FROM sys_oper_log
            WHERE oper_time &gt;= #{begin} AND oper_time &lt;= #{end}
            <if test="title != null and title != ''">AND title LIKE CONCAT('%', #{title}, '%')</if>
            <if test="operName != null and operName != ''">AND oper_name LIKE CONCAT('%', #{operName}, '%')</if>
            <if test="businessType != null and businessType != ''">AND business_type = #{businessType}</if>
            <if test="status != null and status != ''">AND status = #{status}</if>
            ORDER BY oper_time DESC, oper_id DESC
            </script>
            """)
    IPage<SysOperLog> selectPageByCondition(IPage<SysOperLog> page,
                                            @Param("title") String title,
                                            @Param("operName") String operName,
                                            @Param("businessType") String businessType,
                                            @Param("status") String status,
                                            @Param("begin") LocalDateTime begin,
                                            @Param("end") LocalDateTime end);

    /** 平台上下文跨租户分页（调用方用 @IgnoreTenant 包裹） */
    @Select("""
            <script>
            SELECT oper_id, tenant_id, title, business_type, method, request_method, oper_name, dept_name,
                   oper_url, oper_ip, oper_param, json_result, status, error_msg, cost_time, oper_time
            FROM sys_oper_log
            WHERE oper_time &gt;= #{begin} AND oper_time &lt;= #{end}
            <if test="title != null and title != ''">AND title LIKE CONCAT('%', #{title}, '%')</if>
            <if test="operName != null and operName != ''">AND oper_name LIKE CONCAT('%', #{operName}, '%')</if>
            <if test="businessType != null and businessType != ''">AND business_type = #{businessType}</if>
            <if test="status != null and status != ''">AND status = #{status}</if>
            ORDER BY oper_time DESC, oper_id DESC
            </script>
            """)
    IPage<SysOperLog> selectPageAllTenants(IPage<SysOperLog> page,
                                           @Param("title") String title,
                                           @Param("operName") String operName,
                                           @Param("businessType") String businessType,
                                           @Param("status") String status,
                                           @Param("begin") LocalDateTime begin,
                                           @Param("end") LocalDateTime end);
}
