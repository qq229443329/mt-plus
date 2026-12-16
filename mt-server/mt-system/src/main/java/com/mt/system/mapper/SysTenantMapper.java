package com.mt.system.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.mt.system.entity.SysTenant;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

/**
 * 租户 Mapper。
 * <p>
 * {@code sys_tenant} 是租户拦截器的<b>恒忽略表</b>（无 tenant_id 列）
 * 因此本 Mapper 的查询不受租户上下文约束。
 *
 * @author shang
 */
@Mapper
public interface SysTenantMapper extends BaseMapper<SysTenant> {

    @Select("""
            SELECT tenant_id, tenant_code, tenant_name, contact_person, contact_phone, contact_email,
                   status, remark, ext_json, create_by, create_time, update_by, update_time, del_flag
            FROM sys_tenant
            WHERE tenant_code = #{tenantCode} AND del_flag = '0'
            LIMIT 1
            """)
    SysTenant selectByCode(@Param("tenantCode") String tenantCode);

    /** 逻辑删除：改写 tenant_code / tenant_name 后缀 + 置 del_flag=2（C-02 / D-17） */
    @Update("""
            UPDATE sys_tenant
            SET tenant_code = #{deletedCode}, tenant_name = #{deletedName}, del_flag = '2', update_time = NOW()
            WHERE tenant_id = #{tenantId} AND del_flag = '0'
            """)
    int logicalDelete(@Param("tenantId") long tenantId,
                      @Param("deletedCode") String deletedCode,
                      @Param("deletedName") String deletedName);
}
