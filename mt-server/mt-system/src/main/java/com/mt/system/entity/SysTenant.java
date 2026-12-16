package com.mt.system.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 租户表实体。
 * <p>
 * 例外：本表<b>不含 tenant_id</b>（它是租户主表），故不继承 {@code TenantBaseEntity}。
 *
 * @author shang
 */
@Data
@TableName("sys_tenant")
public class SysTenant implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(value = "tenant_id", type = IdType.AUTO)
    private Long tenantId;

    private String tenantCode;

    private String tenantName;

    private String contactPerson;

    private String contactPhone;

    private String contactEmail;

    /** 0=启用、1=停用 */
    private String status;

    private String remark;

    /** 扩展字段；约定仅 config 子键承载租户级参数（F-06） */
    private String extJson;

    @TableField(value = "create_by", fill = FieldFill.INSERT)
    private Long createBy;

    @TableField(value = "create_time", fill = FieldFill.INSERT)
    private LocalDateTime createTime;

    @TableField(value = "update_by", fill = FieldFill.INSERT_UPDATE)
    private Long updateBy;

    @TableField(value = "update_time", fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updateTime;

    @TableLogic(value = "0", delval = "2")
    @TableField(value = "del_flag", fill = FieldFill.INSERT)
    private String delFlag;
}
