package com.mt.system.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.mt.framework.mybatis.TenantBaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 部门表实体（租户内部门树，数据范围 2/3/4 的判定载体）。
 *
 * @author shang
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("sys_dept")
public class SysDept extends TenantBaseEntity {

    private static final long serialVersionUID = 1L;

    @TableId(value = "dept_id", type = IdType.AUTO)
    private Long deptId;

    private Long parentId;

    /** 祖先链，逗号分隔（根为 "0"，如 0,100,101） */
    private String ancestors;

    private String deptName;

    private Integer orderNum;

    private String leader;

    private String phone;

    private String email;

    /** 0=正常、1=停用 */
    private String status;
}
