package com.mt.demo.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

/**
 * 连接级探针（仅测试用）：用于证明「读真的走了从库」。
 * <p>
 * {@code SELECT DATABASE} 返回当前连接所在的库名，用于连接级断言。
 *
 * @author shang
 */
@Mapper
public interface DbProbeMapper {

    /** 当前连接的库名（连接级断言） */
    @Select("SELECT DATABASE()")
    String currentCatalog();

    /** 无害写操作（触发 WRITE 意图，用于验证「写后读走主库」） */
    @Update("UPDATE sys_tenant SET remark = remark WHERE tenant_id = 0")
    int noopWrite();
}
