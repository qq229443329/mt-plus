package com.mt.framework.mybatis;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableLogic;
import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 业务实体基类（R-03 强制基类）。
 * <p>
 * 所有业务实体必须继承本类，从而自动获得：
 * <ul>
 * <li>{@code tenant_id} 自动填充 + <b>禁止更新</b>（{@code FieldStrategy.NEVER}）
 * 请求体无法篡改；</li>
 * <li>5 个审计字段的自动填充与逻辑删除（{@code 0}/{@code 2}）。</li>
 * </ul>
 *
 * @author shang
 */
@Data
public abstract class TenantBaseEntity implements Serializable {

    private static final long serialVersionUID = 1L;

    /**
     * 数据所属租户；由会话强制填充，新增后不可修改。
     * {@code updateStrategy = NEVER} 保证任何 UPDATE 语句都不含该列 → 无法被篡改。
     */
    @TableField(value = "tenant_id", fill = FieldFill.INSERT, updateStrategy = FieldStrategy.NEVER)
    private Long tenantId;

    @TableField(value = "create_by", fill = FieldFill.INSERT)
    private Long createBy;

    @TableField(value = "create_time", fill = FieldFill.INSERT)
    private LocalDateTime createTime;

    @TableField(value = "update_by", fill = FieldFill.INSERT_UPDATE)
    private Long updateBy;

    @TableField(value = "update_time", fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updateTime;

    /** 删除标记：0=正常、2=已删除（不使用 1） */
    @TableLogic(value = "0", delval = "2")
    @TableField(value = "del_flag", fill = FieldFill.INSERT)
    private String delFlag;
}
