package com.mt.system.dto;

import com.mt.framework.core.PageQuery;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 数据字典 DTO。
 *
 * @author shang
 */
public final class DictDtos {

    private DictDtos() {
    }

    /** 字典类型分页条件 */
    @Data
    @EqualsAndHashCode(callSuper = true)
    public static class TypeQuery extends PageQuery {
        private static final long serialVersionUID = 1L;
        private String dictType;
        private String dictName;
        private String status;
    }

    /** 字典项分页条件（C9，v1.3 新增） */
    @Data
    @EqualsAndHashCode(callSuper = true)
    public static class DataQuery extends PageQuery {
        private static final long serialVersionUID = 1L;
        @NotBlank(message = "字典类型不能为空")
        private String dictType;
        private String dictLabel;
        private String status;
    }

    public record TypeCreateReq(
            @NotBlank(message = "字典类型不能为空")
            @Pattern(regexp = "^[a-z][a-z0-9_]*$", message = "字典类型需为小写字母开头的字母、数字或下划线")
            @Size(max = 100, message = "字典类型长度不能超过 100 个字符")
            String dictType,
            @NotBlank(message = "字典名称不能为空")
            @Size(min = 2, max = 100, message = "字典名称长度需为 2–100 个字符")
            String dictName,
            @Pattern(regexp = "^[01]$", message = "字典状态取值非法")
            String status,
            @Size(max = 500, message = "备注长度不能超过 500 个字符")
            String remark
    ) {
    }

    public record TypeUpdateReq(
            Long dictTypeId,
            @NotBlank(message = "字典名称不能为空")
            @Size(min = 2, max = 100, message = "字典名称长度需为 2–100 个字符")
            String dictName,
            @Pattern(regexp = "^[01]$", message = "字典状态取值非法")
            String status,
            @Size(max = 500, message = "备注长度不能超过 500 个字符")
            String remark,
            /** 仅用于检测"提交了不可改字段" */
            String dictType
    ) {
    }

    public record DataCreateReq(
            @NotBlank(message = "字典类型不能为空")
            String dictType,
            @NotBlank(message = "字典标签不能为空")
            @Size(max = 100, message = "字典标签长度不能超过 100 个字符")
            String dictLabel,
            @NotBlank(message = "字典值不能为空")
            @Size(max = 100, message = "字典值长度不能超过 100 个字符")
            String dictValue,
            @NotNull(message = "显示顺序不能为空")
            @Min(value = 0, message = "显示顺序需为非负整数")
            Integer sort,
            @Pattern(regexp = "^[01]$", message = "字典状态取值非法")
            String status,
            @Size(max = 500, message = "备注长度不能超过 500 个字符")
            String remark
    ) {
    }

    public record DataUpdateReq(
            Long dictDataId,
            @NotBlank(message = "字典标签不能为空")
            @Size(max = 100, message = "字典标签长度不能超过 100 个字符")
            String dictLabel,
            @NotBlank(message = "字典值不能为空")
            @Size(max = 100, message = "字典值长度不能超过 100 个字符")
            String dictValue,
            @NotNull(message = "显示顺序不能为空")
            @Min(value = 0, message = "显示顺序需为非负整数")
            Integer sort,
            @Pattern(regexp = "^[01]$", message = "字典状态取值非法")
            String status,
            @Size(max = 500, message = "备注长度不能超过 500 个字符")
            String remark
    ) {
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class TypeResp {
        private Long dictTypeId;
        private String dictType;
        private String dictName;
        private String status;
        private String remark;
        private LocalDateTime createTime;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class DataResp {
        private Long dictDataId;
        private Long tenantId;
        private String dictType;
        private String dictLabel;
        private String dictValue;
        private Integer sort;
        private String status;
        private String remark;
        private LocalDateTime createTime;
        private LocalDateTime updateTime;
    }

    /** 前端下拉用（仅启用项） */
    public record DataOptionResp(String dictLabel, String dictValue, Integer sort) {
    }

    /** 供 OpenAPI 文档示例引用 */
    public record DataListResp(String dictType, List<DataOptionResp> items) {
    }
}
