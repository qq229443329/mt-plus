package com.mt.system.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 部门模块 DTO。
 *
 * @author shang
 */
public final class DeptDtos {

    private DeptDtos() {
    }

    public record CreateReq(
            @NotNull(message = "上级部门不能为空")
            Long parentId,

            @NotBlank(message = "部门名称不能为空")
            @Size(min = 2, max = 30, message = "部门名称长度需为 2–30 个字符")
            String deptName,

            @NotNull(message = "显示顺序不能为空")
            @Min(value = 0, message = "显示顺序需为非负整数")
            Integer orderNum,

            @Size(max = 30, message = "负责人长度不能超过 30 个字符")
            String leader,

            @Size(max = 20, message = "联系电话长度不能超过 20 个字符")
            String phone,

            @Email(message = "请输入正确的邮箱地址")
            @Size(max = 50, message = "邮箱长度不能超过 50 个字符")
            String email,

            @Pattern(regexp = "^[01]$", message = "部门状态取值非法")
            String status
    ) {
    }

    public record UpdateReq(
            Long deptId,
            @NotNull(message = "上级部门不能为空")
            Long parentId,
            @NotBlank(message = "部门名称不能为空")
            @Size(min = 2, max = 30, message = "部门名称长度需为 2–30 个字符")
            String deptName,
            @NotNull(message = "显示顺序不能为空")
            @Min(value = 0, message = "显示顺序需为非负整数")
            Integer orderNum,
            @Size(max = 30, message = "负责人长度不能超过 30 个字符")
            String leader,
            @Size(max = 20, message = "联系电话长度不能超过 20 个字符")
            String phone,
            @Email(message = "请输入正确的邮箱地址")
            @Size(max = 50, message = "邮箱长度不能超过 50 个字符")
            String email,
            @Pattern(regexp = "^[01]$", message = "部门状态取值非法")
            String status
    ) {
    }

    /** 部门树节点（F-18）：停用节点仍返回，用 disabled 标记灰显 */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class NodeResp {
        private Long deptId;
        private Long parentId;
        private String deptName;
        private Integer orderNum;
        private String leader;
        private String phone;
        private String status;
        private Boolean disabled;
        private List<NodeResp> children;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class DetailResp {
        private Long deptId;
        private Long parentId;
        private String ancestors;
        private String deptName;
        private Integer orderNum;
        private String leader;
        private String phone;
        private String email;
        private String status;
        private LocalDateTime createTime;
    }
}
