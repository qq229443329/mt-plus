package com.mt.system.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

/**
 * 动态路由节点。<b>只含 M/C，绝不含 F</b>。
 *
 * @author shang
 */
@Data
@NoArgsConstructor
public class RouterNode {

    private Long menuId;

    private Long parentId;

    /** 路由 name（由 path 派生，驼峰化） */
    private String name;

    /** M 为绝对路径（/system）；C 为相对路径（user） */
    private String path;

    /** C 为组件路径（system/user/index）；M 为 null */
    private String component;

    private Meta meta;

    private List<RouterNode> children = new ArrayList<>();

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Meta {
        private String title;
        private String icon;
        /** visible='1' → true：仍下发路由，但不出现在侧边栏（AC-23-5） */
        private boolean hidden;
        private int orderNum;
    }
}
