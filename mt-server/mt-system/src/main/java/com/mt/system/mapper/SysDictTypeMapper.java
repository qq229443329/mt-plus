package com.mt.system.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.mt.system.entity.SysDictType;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

/**
 * 字典类型 Mapper
 *
 * @author shang
 */
@Mapper
public interface SysDictTypeMapper extends BaseMapper<SysDictType> {

    /** 逻辑删除：改写 dict_type / dict_name 后缀 + 置 del_flag=2（C-02） */
    @Update("""
            UPDATE sys_dict_type
            SET dict_type = #{deletedType}, dict_name = #{deletedName}, del_flag = '2', update_time = NOW()
            WHERE dict_type_id = #{dictTypeId} AND del_flag = '0'
            """)
    int logicalDelete(@Param("dictTypeId") long dictTypeId,
                      @Param("deletedType") String deletedType,
                      @Param("deletedName") String deletedName);
}
