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
 * 菜单模块 DTO。
 *
 * @author shang
 */
public final class MenuDtos {

    private MenuDtos() {
    }

    public record CreateReq(
            @NotNull(message = "上级菜单不能为空")
            Long parentId,

            @NotBlank(message = "菜单名称不能为空")
            @Size(min = 1, max = 50, message = "菜单名称长度需为 1–50 个字符")
            String menuName,

            @NotBlank(message = "菜单类型不能为空")
            @Pattern(regexp = "^[MCF]$", message = "菜单类型取值非法")
            String menuType,

            @Size(max = 200, message = "路由地址长度不能超过 200 个字符")
            String path,

            @Size(max = 255, message = "组件路径长度不能超过 255 个字符")
            String component,

            @Pattern(regexp = "^$|^[a-z][a-z0-9]*:[a-z][a-z0-9]*:[a-zA-Z][a-zA-Z0-9]*$",
                    message = "权限码格式需为 模块:对象:动作")
            String perms,

            @Size(max = 100, message = "图标标识长度不能超过 100 个字符")
            String icon,

            @NotNull(message = "显示顺序不能为空")
            @Min(value = 0, message = "显示顺序需为非负整数")
            Integer orderNum,

            @Pattern(regexp = "^[01]$", message = "显示状态取值非法")
            String visible,

            @Pattern(regexp = "^[01]$", message = "菜单状态取值非法")
            String status
    ) {
    }

    public record UpdateReq(
            Long menuId,
            @NotNull(message = "上级菜单不能为空")
            Long parentId,
            @NotBlank(message = "菜单名称不能为空")
            @Size(min = 1, max = 50, message = "菜单名称长度需为 1–50 个字符")
            String menuName,
            @NotBlank(message = "菜单类型不能为空")
            @Pattern(regexp = "^[MCF]$", message = "菜单类型取值非法")
            String menuType,
            @Size(max = 200, message = "路由地址长度不能超过 200 个字符")
            String path,
            @Size(max = 255, message = "组件路径长度不能超过 255 个字符")
            String component,
            @Pattern(regexp = "^$|^[a-z][a-z0-9]*:[a-z][a-z0-9]*:[a-zA-Z][a-zA-Z0-9]*$",
                    message = "权限码格式需为 模块:对象:动作")
            String perms,
            @Size(max = 100, message = "图标标识长度不能超过 100 个字符")
            String icon,
            @NotNull(message = "显示顺序不能为空")
            @Min(value = 0, message = "显示顺序需为非负整数")
            Integer orderNum,
            @Pattern(regexp = "^[01]$", message = "显示状态取值非法")
            String visible,
            @Pattern(regexp = "^[01]$", message = "菜单状态取值非法")
            String status
    ) {
    }

    /**
     * 菜单树节点（F-36）。
     * <p>
     * <b>含 {@code tenantId}</b>（v1.2 依 Lead 追加）：平台上下文下 {@code tenantId=0}
     * 表示<b>平台模板节点</b>，前端据此隐藏"删除/编辑"按钮（不要只靠后端 {@code A0305} 兜底）。
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class NodeResp {
        private Long tenantId;
        private Long menuId;
        private Long parentId;
        private String menuName;
        private String menuType;
        private String path;
        private String component;
        private String perms;
        private String icon;
        private Integer orderNum;
        private String visible;
        private String status;
        private LocalDateTime createTime;
        private List<NodeResp> children;
    }
}
