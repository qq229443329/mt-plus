package com.mt.demo.dto;

import com.mt.framework.core.PageQuery;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 示例商品 DTO。
 *
 * @author shang
 */
public final class DemoProductDtos {

    private DemoProductDtos() {
    }

    @Data
    @EqualsAndHashCode(callSuper = true)
    public static class Query extends PageQuery {
        private static final long serialVersionUID = 1L;
        private String productCode;
        private String productName;
        private String status;
    }

    public record CreateReq(
            @NotBlank(message = "商品编码不能为空")
            @Size(min = 3, max = 30, message = "商品编码长度需为 3–30 个字符")
            String productCode,
            @NotBlank(message = "商品名称不能为空")
            @Size(min = 2, max = 100, message = "商品名称长度需为 2–100 个字符")
            String productName,
            Long deptId,
            @NotNull(message = "单价不能为空")
            @DecimalMin(value = "0", message = "单价需大于等于 0")
            BigDecimal price,
            @NotNull(message = "库存不能为空")
            @Min(value = 0, message = "库存需为非负整数")
            Integer stock,
            @Pattern(regexp = "^[01]$", message = "商品状态取值非法")
            String status,
            @Size(max = 500, message = "备注长度不能超过 500 个字符")
            String remark
    ) {
    }

    public record UpdateReq(
            Long productId,
            @NotBlank(message = "商品名称不能为空")
            @Size(min = 2, max = 100, message = "商品名称长度需为 2–100 个字符")
            String productName,
            Long deptId,
            @NotNull(message = "单价不能为空")
            @DecimalMin(value = "0", message = "单价需大于等于 0")
            BigDecimal price,
            @NotNull(message = "库存不能为空")
            @Min(value = 0, message = "库存需为非负整数")
            Integer stock,
            @Pattern(regexp = "^[01]$", message = "商品状态取值非法")
            String status,
            @Size(max = 500, message = "备注长度不能超过 500 个字符")
            String remark,
            /** 仅用于检测"提交了不可改字段" */
            String productCode
    ) {
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Resp {
        private Long productId;
        private String productCode;
        private String productName;
        private Long deptId;
        private String deptName;
        private BigDecimal price;
        private Integer stock;
        private String status;
        private Long createBy;
        private LocalDateTime createTime;
    }
}
