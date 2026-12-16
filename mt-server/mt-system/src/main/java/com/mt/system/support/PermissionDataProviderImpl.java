package com.mt.system.support;

import com.mt.framework.spi.MenuItem;
import com.mt.framework.spi.PermissionDataProvider;
import com.mt.framework.spi.RoleScope;
import com.mt.framework.tenant.TenantContext;
import com.mt.system.entity.SysMenu;
import com.mt.system.entity.SysRole;
import com.mt.system.mapper.SysMenuMapper;
import com.mt.system.mapper.SysRoleDeptMapper;
import com.mt.system.mapper.SysRoleMapper;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 权限数据 SPI 实现。
 * <p>
 * 所有查询都在 {@code TenantContext.runAs(tenantId, userId)} 内执行
 * 保证租户拦截器注入的 {@code tenant_id} 与参数一致（平台管理员切换租户场景尤其重要）。
 *
 * @author shang
 */
@Service
public class PermissionDataProviderImpl implements PermissionDataProvider {

    private final SysMenuMapper menuMapper;
    private final SysRoleMapper roleMapper;
    private final SysRoleDeptMapper roleDeptMapper;

    public PermissionDataProviderImpl(SysMenuMapper menuMapper,
                                      SysRoleMapper roleMapper,
                                      SysRoleDeptMapper roleDeptMapper) {
        this.menuMapper = menuMapper;
        this.roleMapper = roleMapper;
        this.roleDeptMapper = roleDeptMapper;
    }

    @Override
    public Set<String> loadPermCodes(long tenantId, long userId) {
        List<String> perms = TenantContext.runAs(tenantId, userId,
                () -> menuMapper.selectPermsByUser(tenantId, userId));
        return new LinkedHashSet<>(perms == null ? List.of() : perms);
    }

    @Override
    public List<MenuItem> loadUserMenus(long tenantId, long userId) {
        List<SysMenu> menus = TenantContext.runAs(tenantId, userId,
                () -> menuMapper.selectMenusByUser(tenantId, userId));
        if (menus == null || menus.isEmpty()) {
            return List.of();
        }
        // BUG-UI-01（契约 A5 规范）：父级 M 未授权、子级 C 授权时，子节点会成为"孤儿根节点"。
        // 此时必须下发**绝对路径**（拼上未授权祖先的 path），否则前端把相对段当根路径
        // 解析成 /user 而不是 /system/user，直接 404/403。
        java.util.Set<Long> authorizedIds = menus.stream().map(SysMenu::getMenuId)
                .collect(java.util.stream.Collectors.toSet());
        java.util.Map<Long, SysMenu> allById = new java.util.HashMap<>();
        List<SysMenu> all = TenantContext.runAs(tenantId, 0L,
                () -> menuMapper.selectAllMenuNodes(tenantId));
        if (all != null) {
            for (SysMenu m : all) {
                allById.put(m.getMenuId(), m);
            }
        }
        return menus.stream().map(m -> new MenuItem(
                m.getMenuId(),
                m.getParentId() == null ? 0L : m.getParentId(),
                m.getMenuName(),
                m.getMenuType(),
                resolvePath(m, authorizedIds, allById),
                m.getComponent(),
                m.getPerms(),
                m.getIcon(),
                m.getOrderNum() == null ? 0 : m.getOrderNum(),
                "1".equals(m.getVisible())
        )).toList();
    }

    /**
     * 路由 path 解析（api-contract §2 A5 规范）：
     * 父节点已授权 → 下发**相对段**（嵌套路由由前端拼接）；
     * 父节点未授权（孤儿根节点）→ 下发**绝对路径**（拼上未授权祖先的 path）。
     */
    private static String resolvePath(SysMenu menu, java.util.Set<Long> authorizedIds,
                                      java.util.Map<Long, SysMenu> allById) {
        Long parentId = menu.getParentId();
        boolean orphan = parentId != null && parentId != 0L && !authorizedIds.contains(parentId);
        if (!orphan) {
            return menu.getPath();
        }
        java.util.LinkedList<String> segments = new java.util.LinkedList<>();
        SysMenu current = menu;
        int guard = 0;
        while (current != null && guard++ < 32) {
            String path = current.getPath();
            if (path != null && !path.isBlank()) {
                if (path.startsWith("/")) {
                    segments.addFirst(path);
                    break;
                }
                segments.addFirst("/" + path);
            }
            Long pid = current.getParentId();
            current = (pid == null || pid == 0L) ? null : allById.get(pid);
        }
        return String.join("", segments);
    }

    @Override
    public Set<String> loadAllPermCodes(long tenantId) {
        List<String> perms = TenantContext.runAs(tenantId, 0L,
                () -> menuMapper.selectAllPerms(tenantId));
        return new LinkedHashSet<>(perms == null ? List.of() : perms);
    }

    @Override
    public List<MenuItem> loadAllMenus(long tenantId) {
        List<SysMenu> menus = TenantContext.runAs(tenantId, 0L,
                () -> menuMapper.selectAllMenuNodes(tenantId));
        if (menus == null) {
            return List.of();
        }
        return menus.stream().map(m -> new MenuItem(
                m.getMenuId(),
                m.getParentId() == null ? 0L : m.getParentId(),
                m.getMenuName(),
                m.getMenuType(),
                m.getPath(),
                m.getComponent(),
                m.getPerms(),
                m.getIcon(),
                m.getOrderNum() == null ? 0 : m.getOrderNum(),
                "1".equals(m.getVisible())
        )).toList();
    }

    @Override
    public boolean isSuperAdmin(long tenantId, long userId) {
        return TenantContext.runAs(tenantId, userId,
                () -> roleMapper.countSuperAdminRole(tenantId, userId)) > 0;
    }

    @Override
    public List<RoleScope> loadRoleScopes(long tenantId, long userId) {
        List<SysRole> roles = TenantContext.runAs(tenantId, userId,
                () -> roleMapper.selectRolesByUser(tenantId, userId));
        if (roles == null || roles.isEmpty()) {
            return List.of();
        }
        List<RoleScope> scopes = new ArrayList<>(roles.size());
        for (SysRole role : roles) {
            List<Long> deptIds = "2".equals(role.getDataScope())
                    ? TenantContext.runAs(tenantId, userId,
                            () -> roleDeptMapper.selectDeptIdsByRole(tenantId, role.getRoleId()))
                    : List.of();
            scopes.add(new RoleScope(role.getRoleId(), role.getRoleName(), role.getRoleKey(),
                    role.getDataScope(), deptIds == null ? List.of() : deptIds));
        }
        return scopes;
    }
}
