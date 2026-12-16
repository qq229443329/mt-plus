package com.mt.system.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.mt.framework.mybatis.TenantBaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 字典类型
 *
 * @author shang
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("sys_dict_type")
public class SysDictType extends TenantBaseEntity {

    private static final long serialVersionUID = 1L;

    @TableId(value = "dict_type_id", type = IdType.AUTO)
    private Long dictTypeId;

    private String dictType;

    private String dictName;

    /** 0=启用、1=停用 */
    private String status;

    private String remark;
}
