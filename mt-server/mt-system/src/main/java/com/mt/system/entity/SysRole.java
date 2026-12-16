package com.mt.system.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.mt.framework.mybatis.TenantBaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 角色表实体（权限集合载体，绑定菜单/按钮与数据范围）。
 *
 * @author shang
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("sys_role")
public class SysRole extends TenantBaseEntity {

    private static final long serialVersionUID = 1L;

    @TableId(value = "role_id", type = IdType.AUTO)
    private Long roleId;

    private String roleName;

    private String roleKey;

    private Integer roleSort;

    /** 1=全部数据、2=自定义部门、3=本部门、4=本部门及以下、5=仅本人 */
    private String dataScope;

    /** 0=正常、1=停用 */
    private String status;

    private String remark;
}
