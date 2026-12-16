package com.mt.system.service;

import com.mt.framework.spi.MenuItem;
import com.mt.system.dto.RouterNode;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 动态路由组装。
 * <p>
 * 输入：用户可见菜单（仅 M/C，已按 parent_id + order_num 排序）。
 * 输出：树；父节点不在结果集中的节点按根节点处理（避免"有子无父"导致前端丢菜单）。
 *
 * @author shang
 */
public final class RouterAssembler {

    private RouterAssembler() {
    }

    public static List<RouterNode> assemble(List<MenuItem> menus) {
        if (menus == null || menus.isEmpty()) {
            return List.of();
        }
        Map<Long, RouterNode> nodeById = new LinkedHashMap<>();
        for (MenuItem menu : menus) {
            nodeById.put(menu.menuId(), toNode(menu));
        }
        Set<Long> ids = nodeById.keySet();
        List<RouterNode> roots = new ArrayList<>();
        for (RouterNode node : nodeById.values()) {
            Long parentId = node.getParentId();
            if (parentId == null || parentId == 0L || !ids.contains(parentId)) {
                roots.add(node);
            } else {
                nodeById.get(parentId).getChildren().add(node);
            }
        }
        sortRecursively(roots);
        return roots;
    }

    private static void sortRecursively(List<RouterNode> nodes) {
        nodes.sort(Comparator.comparingInt(n -> n.getMeta().getOrderNum()));
        for (RouterNode node : nodes) {
            if (!node.getChildren().isEmpty()) {
                sortRecursively(node.getChildren());
            }
        }
    }

    private static RouterNode toNode(MenuItem menu) {
        RouterNode node = new RouterNode();
        node.setMenuId(menu.menuId());
        node.setParentId(menu.parentId());
        node.setName(toRouteName(menu.path(), menu.menuName()));
        node.setPath(menu.path());
        node.setComponent(menu.component());
        node.setMeta(new RouterNode.Meta(menu.menuName(), menu.icon(), menu.hidden(), menu.orderNum()));
        return node;
    }

    /** path 派生路由 name：取最后一段并驼峰化（/system → System，user → User） */
    static String toRouteName(String path, String fallback) {
        String source = (path == null || path.isBlank()) ? fallback : path;
        if (source == null || source.isBlank()) {
            return "Route";
        }
        String cleaned = source.replaceAll("^/+", "").replaceAll("/+$", "");
        int idx = cleaned.lastIndexOf('/');
        if (idx >= 0) {
            cleaned = cleaned.substring(idx + 1);
        }
        String name = cleaned.replaceAll("[^A-Za-z0-9]", "");
        if (name.isEmpty()) {
            return "Route";
        }
        return Character.toUpperCase(name.charAt(0)) + name.substring(1);
    }

    /** 便捷：把权限码集合转为有序 List（/auth/perms 返回） */
    public static List<String> sortedCodes(Set<String> codes) {
        return codes == null ? List.of() : codes.stream().sorted().collect(Collectors.toList());
    }
}
