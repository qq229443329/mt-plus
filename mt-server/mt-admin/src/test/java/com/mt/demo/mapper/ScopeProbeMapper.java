package com.mt.demo.mapper;

import com.mt.framework.security.DataScope;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

import java.util.List;
import java.util.Map;

/**
 * 数据权限探针 Mapper（<b>仅测试</b>，位于 {@code com.mt.demo.mapper} 以便被
 * 应用的 {@code @MapperScan} 与 {@code DataScopeRegistry} 自动发现）。
 * <p>
 * 故意<b>不</b>继承 {@code BaseMapper}，以同时覆盖"注解显式声明 table"的解析路径。
 *
 * @author shang
 */
@Mapper
public interface ScopeProbeMapper {

    @DataScope(table = "sys_user", deptColumn = "dept_id", userColumn = "create_by")
    @Select("SELECT user_id, username, dept_id, create_by FROM sys_user WHERE del_flag = '0' ORDER BY user_id")
    List<Map<String, Object>> selectUsersInScope();
}
