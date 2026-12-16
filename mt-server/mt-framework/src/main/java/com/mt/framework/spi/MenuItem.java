package com.mt.framework.spi;

/**
 * 动态路由节点。
 * <p>
 * {@code hidden=true} 对应 {@code visible='1'}：仍下发路由，只是不出现在侧边栏。
 *
 * @author shang
 */
public record MenuItem(
        long menuId,
        long parentId,
        String menuName,
        /** M=目录、C=菜单 */
        String menuType,
        String path,
        String component,
        String perms,
        String icon,
        int orderNum,
        boolean hidden
) {
}
