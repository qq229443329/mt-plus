package com.mt.system.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.mt.framework.core.BizException;
import com.mt.framework.core.ErrorCode;
import com.mt.framework.core.MtConstants;
import com.mt.framework.mybatis.LogicalDeleteHelper;
import com.mt.framework.security.PermissionService;
import com.mt.framework.tenant.TenantContext;
import com.mt.system.dto.MenuDtos;
import com.mt.system.entity.SysMenu;
import com.mt.system.entity.SysRole;
import com.mt.system.mapper.SysMenuMapper;
import com.mt.system.mapper.SysRoleMapper;
import com.mt.system.mapper.SysRoleMenuMapper;
import com.mt.system.mapper.SysUserRoleMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 菜单管理。
 *
 * @author shang
 */
@Slf4j
@Service
public class MenuService {

    private final SysMenuMapper menuMapper;
    private final SysRoleMapper roleMapper;
    private final SysRoleMenuMapper roleMenuMapper;
    private final SysUserRoleMapper userRoleMapper;
    private final PermissionService permissionService;
    private final com.mt.system.support.PlatformQuerySupport platformQuerySupport;

    public MenuService(SysMenuMapper menuMapper,
                       SysRoleMapper roleMapper,
                       SysRoleMenuMapper roleMenuMapper,
                       SysUserRoleMapper userRoleMapper,
                       PermissionService permissionService,
                       com.mt.system.support.PlatformQuerySupport platformQuerySupport) {
        this.menuMapper = menuMapper;
        this.roleMapper = roleMapper;
        this.roleMenuMapper = roleMenuMapper;
        this.userRoleMapper = userRoleMapper;
        this.permissionService = permissionService;
        this.platformQuerySupport = platformQuerySupport;
    }

    // ==================== F-36 菜单树 ====================
    /**
     * 菜单树（含 F 按钮节点）。
     * <p>
     * <b>每个节点返回 {@code tenantId}</b>（v1.2 依 Lead 追加）：平台上下文下
     * {@code tenantId=0} 即平台模板节点，前端据此隐藏删除/编辑按钮。
     */
    public List<MenuDtos.NodeResp> tree(String menuName, String status) {
        var wrapper = Wrappers.<SysMenu>lambdaQuery()
                .orderByAsc(SysMenu::getParentId)
                .orderByAsc(SysMenu::getOrderNum)
                .orderByAsc(SysMenu::getMenuId);
        if (status != null && !status.isBlank()) {
            wrapper.eq(SysMenu::getStatus, status.trim());
        }
        List<SysMenu> all = menuMapper.selectList(wrapper);

        Set<Long> visible = new HashSet<>();
        if (menuName != null && !menuName.isBlank()) {
            String keyword = menuName.trim();
            for (SysMenu menu : all) {
                if (menu.getMenuName() != null && menu.getMenuName().contains(keyword)) {
                    visible.add(menu.getMenuId());
                    // 命中节点 + 祖先链
                    Long parentId = menu.getParentId();
                    int guard = 0;
                    while (parentId != null && parentId != 0L && guard++ < 32) {
                        visible.add(parentId);
                        SysMenu parent = all.stream()
                                .filter(m -> m.getMenuId().equals(menu.getParentId()))
                                .findFirst().orElse(null);
                        parentId = parent == null ? 0L : parent.getParentId();
                    }
                }
            }
        } else {
            all.forEach(m -> visible.add(m.getMenuId()));
        }

        Map<Long, MenuDtos.NodeResp> nodeById = new HashMap<>();
        for (SysMenu menu : all) {
            if (!visible.contains(menu.getMenuId())) {
                continue;
            }
            nodeById.put(menu.getMenuId(), toNode(menu));
        }
        List<MenuDtos.NodeResp> roots = new ArrayList<>();
        for (MenuDtos.NodeResp node : nodeById.values()) {
            Long parentId = node.getParentId();
            if (parentId == null || parentId == 0L || !nodeById.containsKey(parentId)) {
                roots.add(node);
            } else {
                nodeById.get(parentId).getChildren().add(node);
            }
        }
        sortRecursively(roots);
        return roots;
    }

    private void sortRecursively(List<MenuDtos.NodeResp> nodes) {
        nodes.sort(Comparator.comparing(n -> n.getOrderNum() == null ? 0 : n.getOrderNum()));
        for (MenuDtos.NodeResp node : nodes) {
            if (!node.getChildren().isEmpty()) {
                sortRecursively(node.getChildren());
            }
        }
    }

    private MenuDtos.NodeResp toNode(SysMenu menu) {
        return MenuDtos.NodeResp.builder()
                .tenantId(menu.getTenantId())
                .menuId(menu.getMenuId())
                .parentId(menu.getParentId())
                .menuName(menu.getMenuName())
                .menuType(menu.getMenuType())
                .path(menu.getPath())
                .component(menu.getComponent())
                .perms(menu.getPerms())
                .icon(menu.getIcon())
                .orderNum(menu.getOrderNum())
                .visible(menu.getVisible())
                .status(menu.getStatus())
                .createTime(menu.getCreateTime())
                .children(new ArrayList<>())
                .build();
    }

    // ==================== 详情 ====================
    public MenuDtos.NodeResp detail(long menuId) {
        SysMenu menu = requireMenu(menuId);
        MenuDtos.NodeResp node = toNode(menu);
        node.setChildren(null);
        return node;
    }

    // ==================== F-37 新增 ====================
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> create(MenuDtos.CreateReq req) {
        String menuType = req.menuType();
        validateShape(menuType, req.path(), req.component(), req.perms());
        validateParent(req.parentId());
        ensureNameUnique(req.parentId(), req.menuName().trim(), null);
        ensurePermsUnique(req.perms(), null);

        SysMenu menu = new SysMenu();
        menu.setParentId(req.parentId());
        menu.setMenuName(req.menuName().trim());
        menu.setMenuType(menuType);
        menu.setPath(req.path());
        menu.setComponent(req.component());
        menu.setPerms(blankToNull(req.perms()));
        menu.setIcon(req.icon());
        menu.setOrderNum(req.orderNum());
        menu.setVisible(req.visible() == null ? "0" : req.visible());
        menu.setStatus(req.status() == null ? MtConstants.STATUS_NORMAL : req.status());
        menuMapper.insert(menu);

        Map<String, Object> data = new HashMap<>();
        data.put("menuId", menu.getMenuId());
        return data;
    }

    // ==================== F-38 编辑 ====================
    @Transactional(rollbackFor = Exception.class)
    public void update(MenuDtos.UpdateReq req) {
        if (req.menuId() == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "菜单ID不能为空");
        }
        SysMenu existing = requireMenu(req.menuId());
        String menuType = req.menuType();
        validateShape(menuType, req.path(), req.component(), req.perms());

        if (!menuType.equals(existing.getMenuType()) && menuMapper.countChildren(existing.getMenuId()) > 0) {
            throw new BizException(ErrorCode.HAS_RELATION, "该菜单下存在子节点，不允许修改类型");
        }
        if (req.parentId() == existing.getMenuId()) {
            throw new BizException(ErrorCode.PARAM_INVALID, "上级菜单不能为自身");
        }
        validateParent(req.parentId());
        // 防环：新父节点不能是自身子孙
        Long parentId = req.parentId();
        int guard = 0;
        while (parentId != null && parentId != 0L && guard++ < 32) {
            if (parentId.equals(existing.getMenuId())) {
                throw new BizException(ErrorCode.PARAM_INVALID, "上级菜单不能为自身的子节点");
            }
            SysMenu parent = menuMapper.selectById(parentId);
            parentId = parent == null ? 0L : parent.getParentId();
        }
        ensureNameUnique(req.parentId(), req.menuName().trim(), existing.getMenuId());
        boolean permsChanged = !java.util.Objects.equals(blankToNull(req.perms()), existing.getPerms());
        ensurePermsUnique(req.perms(), existing.getMenuId());

        SysMenu update = new SysMenu();
        update.setMenuId(existing.getMenuId());
        update.setParentId(req.parentId());
        update.setMenuName(req.menuName().trim());
        update.setMenuType(menuType);
        update.setPath(req.path());
        update.setComponent(req.component());
        update.setPerms(blankToNull(req.perms()));
        update.setIcon(req.icon());
        update.setOrderNum(req.orderNum());
        update.setVisible(req.visible());
        update.setStatus(req.status());
        menuMapper.updateById(update);

        if (permsChanged) {
            invalidateByMenu(existing.getMenuId());
        }
    }

    // ==================== F-39 删除 ====================
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> remove(long menuId) {
        SysMenu existing = requireMenu(menuId);
        if (existing.getTenantId() != null
                && existing.getTenantId() == MtConstants.PLATFORM_TENANT_ID) {
            throw new BizException(ErrorCode.BUILTIN_PROTECTED);
        }
        if (menuMapper.countChildren(menuId) > 0) {
            throw new BizException(ErrorCode.HAS_RELATION, "该菜单下存在子节点");
        }
        int affected = invalidateByMenu(menuId);
        menuMapper.deleteRoleMenuRefs(menuId);
        String deletedName = LogicalDeleteHelper.deletedValue(existing.getMenuName(), menuId,
                LogicalDeleteHelper.MaxLen.MENU_NAME);
        menuMapper.logicalDelete(menuId, deletedName);

        Map<String, Object> data = new HashMap<>();
        data.put("menuId", menuId);
        data.put("affectedUserCount", affected);
        return data;
    }

    /** 权限码/状态变更后，失效所有引用该菜单的用户权限缓存 */
    private int invalidateByMenu(long menuId) {
        List<Long> roleIds = roleMenuMapper.selectRoleIdsByMenu(menuId);
        int count = 0;
        for (Long roleId : roleIds) {
            SysRole role = roleMapper.selectById(roleId);
            if (role == null) {
                continue;
            }
            List<Long> userIds = userRoleMapper.selectUserIdsByRole(role.getTenantId(), role.getRoleId());
            permissionService.invalidate(role.getTenantId(), userIds);
            count += userIds.size();
        }
        return count;
    }

    // ==================== 内部 ====================
    private void validateShape(String menuType, String path, String component, String perms) {
        switch (menuType) {
            case "M" -> {
                if (path == null || path.isBlank()) {
                    throw new BizException(ErrorCode.PARAM_INVALID, "目录必须填写路由地址");
                }
                if (perms != null && !perms.isBlank()) {
                    throw new BizException(ErrorCode.PARAM_INVALID, "目录不允许填写权限码");
                }
            }
            case "C" -> {
                if (path == null || path.isBlank()) {
                    throw new BizException(ErrorCode.PARAM_INVALID, "菜单必须填写路由地址");
                }
                if (component == null || component.isBlank()) {
                    throw new BizException(ErrorCode.PARAM_INVALID, "菜单必须填写组件路径");
                }
            }
            case "F" -> {
                if (perms == null || perms.isBlank()) {
                    throw new BizException(ErrorCode.PARAM_INVALID, "按钮必须填写权限码");
                }
            }
            default -> throw new BizException(ErrorCode.PARAM_INVALID, "菜单类型取值非法");
        }
    }

    private void validateParent(long parentId) {
        if (parentId == 0L) {
            return;
        }
        SysMenu parent = menuMapper.selectById(parentId);
        if (parent == null) {
            throw new BizException(ErrorCode.NOT_FOUND);
        }
        if ("F".equals(parent.getMenuType())) {
            throw new BizException(ErrorCode.PARAM_INVALID, "按钮节点不能有子节点");
        }
    }

    private void ensureNameUnique(long parentId, String menuName, Long excludeMenuId) {
        var wrapper = Wrappers.<SysMenu>lambdaQuery()
                .eq(SysMenu::getParentId, parentId)
                .eq(SysMenu::getMenuName, menuName);
        if (excludeMenuId != null) {
            wrapper.ne(SysMenu::getMenuId, excludeMenuId);
        }
        if (menuMapper.selectCount(wrapper) > 0) {
            throw new BizException(ErrorCode.DUPLICATE_KEY, "同级菜单名称");
        }
    }

    private void ensurePermsUnique(String perms, Long excludeMenuId) {
        if (perms == null || perms.isBlank()) {
            return;
        }
        var wrapper = Wrappers.<SysMenu>lambdaQuery().eq(SysMenu::getPerms, perms.trim());
        if (excludeMenuId != null) {
            wrapper.ne(SysMenu::getMenuId, excludeMenuId);
        }
        if (menuMapper.selectCount(wrapper) > 0) {
            throw new BizException(ErrorCode.DUPLICATE_KEY, "权限码");
        }
    }

    /** 按主键取菜单：跨租户 → A0302；不存在 → A0203（BUG-003 统一口径） */
    private SysMenu requireMenu(long menuId) {
        SysMenu menu = menuMapper.selectById(menuId);
        if (menu != null) {
            return menu;
        }
        if (platformQuerySupport.findMenuAnyTenant(menuId) != null) {
            log.warn("安全事件 A0302：跨租户访问菜单 menuId={}, currentTenant={}",
                    menuId, TenantContext.requireTenantId());
            throw new BizException(ErrorCode.TENANT_MISMATCH);
        }
        throw new BizException(ErrorCode.NOT_FOUND);
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    /** 供角色授权校验复用 */
    public Set<Long> existingMenuIds(List<Long> menuIds) {
        if (menuIds == null || menuIds.isEmpty()) {
            return Set.of();
        }
        List<SysMenu> menus = menuMapper.selectList(Wrappers.<SysMenu>lambdaQuery()
                .in(SysMenu::getMenuId, menuIds));
        Set<Long> ids = new LinkedHashSet<>();
        menus.forEach(m -> ids.add(m.getMenuId()));
        return ids;
    }

    /** 当前租户 ID（供控制器日志用） */
    public long currentTenant() {
        return TenantContext.requireTenantId();
    }
}
