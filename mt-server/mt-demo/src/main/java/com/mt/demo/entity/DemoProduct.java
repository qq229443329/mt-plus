package com.mt.demo.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.mt.framework.mybatis.TenantBaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;

/**
 * 示例商品。
 * <p>
 * 数据权限字段口径：{@code dept_id} 只用于 scope 2/3/4，{@code create_by} 只用于 scope 5
 * 两者不互推。
 *
 * @author shang
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("demo_product")
public class DemoProduct extends TenantBaseEntity {

    private static final long serialVersionUID = 1L;

    @TableId(value = "product_id", type = IdType.AUTO)
    private Long productId;

    private String productCode;

    private String productName;

    private Long deptId;

    private BigDecimal price;

    private Integer stock;

    /** 0=上架、1=下架 */
    private String status;

    private String remark;
}
