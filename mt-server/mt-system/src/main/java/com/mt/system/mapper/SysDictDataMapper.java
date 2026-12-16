package com.mt.system.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.mt.system.entity.SysDictData;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

/**
 * 字典项 Mapper
 *
 * @author shang
 */
@Mapper
public interface SysDictDataMapper extends BaseMapper<SysDictData> {

    /** 逻辑删除：改写 dict_value 后缀 + 置 del_flag=2（C-02） */
    @Update("""
            UPDATE sys_dict_data
            SET dict_value = #{deletedValue}, del_flag = '2', update_time = NOW()
            WHERE dict_data_id = #{dictDataId} AND del_flag = '0'
            """)
    int logicalDelete(@Param("dictDataId") long dictDataId, @Param("deletedValue") String deletedValue);

    /** 删除字典类型时清理其字典项 */
    @Update("""
            UPDATE sys_dict_data SET del_flag = '2', update_time = NOW()
            WHERE dict_type = #{dictType} AND del_flag = '0'
            """)
    int deleteByDictType(@Param("dictType") String dictType);
}
