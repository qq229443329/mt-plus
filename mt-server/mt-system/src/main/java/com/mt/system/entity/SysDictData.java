package com.mt.system.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.mt.framework.mybatis.TenantBaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 字典项
 *
 * @author shang
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("sys_dict_data")
public class SysDictData extends TenantBaseEntity {

    private static final long serialVersionUID = 1L;

    @TableId(value = "dict_data_id", type = IdType.AUTO)
    private Long dictDataId;

    private String dictType;

    private String dictLabel;

    private String dictValue;

    /** 显示顺序（列名 sort） */
    private Integer sort;

    /** 0=启用、1=停用 */
    private String status;

    private String remark;
}
