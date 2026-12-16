package com.mt.system.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.mt.system.entity.SysOssConfig;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

/**
 * 存储配置 Mapper（sys_oss_config）。
 *
 * @author shang
 */
@Mapper
public interface SysOssConfigMapper extends BaseMapper<SysOssConfig> {

    /**
     * 将当前租户下所有配置的默认标记清空（设新默认前调用）。
     */
    @Update("""
            UPDATE sys_oss_config SET is_default = '0', update_time = NOW()
            WHERE tenant_id = #{tenantId} AND del_flag = '0' AND is_default = '1'
            """)
    int clearDefault(@Param("tenantId") long tenantId);
}
