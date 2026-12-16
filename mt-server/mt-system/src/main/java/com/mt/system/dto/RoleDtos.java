package com.mt.system.dto;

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
 * 角色模块 DTO。
 *
 * @author shang
 */
public final class RoleDtos {

    private RoleDtos() {
    }

    public record CreateReq(
            @NotBlank(message = "角色名称不能为空")
            @Size(min = 2, max = 30, message = "角色名称长度需为 2–30 个字符")
            String roleName,

            @NotBlank(message = "角色标识不能为空")
            @Pattern(regexp = "^[a-z][a-z0-9_]{1,99}$", message = "角色标识需为小写字母开头的字母、数字或下划线")
            String roleKey,

            @NotNull(message = "显示顺序不能为空")
            @Min(value = 0, message = "显示顺序需为非负整数")
            Integer roleSort,

            @Pattern(regexp = "^[01]$", message = "角色状态取值非法")
            String status,

            @Size(max = 500, message = "备注长度不能超过 500 个字符")
            String remark
    ) {
    }

    public record UpdateReq(
            Long roleId,
            @NotBlank(message = "角色名称不能为空")
            @Size(min = 2, max = 30, message = "角色名称长度需为 2–30 个字符")
            String roleName,
            @NotBlank(message = "角色标识不能为空")
            @Pattern(regexp = "^[a-z][a-z0-9_]{1,99}$", message = "角色标识需为小写字母开头的字母、数字或下划线")
            String roleKey,
            @NotNull(message = "显示顺序不能为空")
            @Min(value = 0, message = "显示顺序需为非负整数")
            Integer roleSort,
            @Size(max = 500, message = "备注长度不能超过 500 个字符")
            String remark
    ) {
    }

    public record StatusReq(
            Long roleId,
            @Pattern(regexp = "^[01]$", message = "角色状态取值非法")
            String status
    ) {
    }

    /** 全量覆盖式菜单与按钮授权（F-33），可为空数组 */
    public record AssignMenuReq(List<Long> menuIds) {
    }

    /** 数据范围设置（F-34） */
    public record DataScopeReq(
            @NotBlank(message = "数据范围不能为空")
            String dataScope,
            List<Long> deptIds
    ) {
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Resp {
        private Long roleId;
        private String roleName;
        private String roleKey;
        private Integer roleSort;
        private String dataScope;
        private String status;
        private Long userCount;
        /** tenant_id=0 的模板角色为 true */
        private Boolean isTemplate;
        private LocalDateTime createTime;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class DetailResp {
        private Long roleId;
        private String roleName;
        private String roleKey;
        private Integer roleSort;
        private String dataScope;
        private String status;
        private String remark;
        private Boolean isTemplate;
        private LocalDateTime createTime;
        private LocalDateTime updateTime;
    }

    /** R8 回显：角色已授权的菜单 ID */
    public record MenuAssignResp(Long roleId, List<Long> menuIds) {
    }

    /**
     * R9 授权结果（<b>字段名与 api-contract 严格一致</b>：savedMenuIds + affectedUserCount）。
     * <p>
     * BUG-002 根因：此前复用 R8 的 {@code menuIds} 字段名，导致 QA 读 {@code data.savedMenuIds}
     * 得到 undefined，误判成"只保存了 1 条且未补祖先"。
     */
    public record MenuAssignResult(Long roleId, List<Long> savedMenuIds, Integer affectedUserCount) {
    }

    public record DataScopeResp(Long roleId, String dataScope, List<Long> deptIds) {
    }
}
