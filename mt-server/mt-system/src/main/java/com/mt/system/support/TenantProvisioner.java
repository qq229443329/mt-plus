package com.mt.system.support;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.mt.framework.tenant.TenantContext;
import com.mt.system.entity.SysMenu;
import com.mt.system.entity.SysRole;
import com.mt.system.mapper.SysMenuMapper;
import com.mt.system.mapper.SysRoleMapper;
import com.mt.system.mapper.SysRoleMenuMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 租户开通：菜单副本 + 模板角色副本 + 授权副本。
 * <p>
 * 处理步骤：
 * <ol>
 * <li>读 {@code tenant_id=0} 的模板菜单与模板角色（{@code tenant_admin/tenant_user/auditor}）；</li>
 * <li>把菜单按<b>深度升序</b>插入新租户，插入时用 {@code old→new} 映射回填 {@code parent_id}，
 * 一次成型（避免二次 UPDATE）；</li>
 * <li>插入角色副本，同样建立 {@code oldRoleId→newRoleId} 映射；</li>
 * <li>按两张映射把模板授权转换成新租户的 {@code sys_role_menu}。</li>
 * </ol>
 * 副本 {@code menu_id} 由数据库自增生成（模板 1000–1913，副本从 10000 起），{@code perms} 原样复制。
 * <p>
 * 整个流程在<b>同一事务</b>内，任一步失败整体回滚。
 *
 * @author shang
 */
@Slf4j
@Service
public class TenantProvisioner {

    private static final List<String> TEMPLATE_ROLE_KEYS =
            List.of("tenant_admin", "tenant_user", "auditor");

    private final SysMenuMapper menuMapper;
    private final SysRoleMapper roleMapper;
    private final SysRoleMenuMapper roleMenuMapper;

    public TenantProvisioner(SysMenuMapper menuMapper,
                             SysRoleMapper roleMapper,
                             SysRoleMenuMapper roleMenuMapper) {
        this.menuMapper = menuMapper;
        this.roleMapper = roleMapper;
        this.roleMenuMapper = roleMenuMapper;
    }

    public record Result(int menuCount, int roleCount, int roleMenuCount) {
    }

    @Transactional(rollbackFor = Exception.class)
    public Result provision(long tenantId, long operatorId) {
        // ---------- 1. 读模板（tenant_id = 0） ----------
        List<SysMenu> templates = TenantContext.runAs(0L, operatorId,
                () -> menuMapper.selectList(Wrappers.<SysMenu>lambdaQuery()
                        .orderByAsc(SysMenu::getParentId)
                        .orderByAsc(SysMenu::getOrderNum)));
        List<SysRole> roleTemplates = TenantContext.runAs(0L, operatorId,
                () -> roleMapper.selectList(Wrappers.<SysRole>lambdaQuery()
                        .in(SysRole::getRoleKey, TEMPLATE_ROLE_KEYS)
                        .orderByAsc(SysRole::getRoleSort)));
        List<Map<String, Object>> grants = TenantContext.runAs(0L, operatorId,
                roleMenuMapper::selectTemplateGrants);

        if (templates == null || templates.isEmpty()) {
            throw new IllegalStateException("租户开通失败：平台菜单模板为空（tenant_id=0 无数据）");
        }

        // ---------- 2. 切到新租户，复制菜单（按深度升序一次成型） ----------
        return TenantContext.runAs(tenantId, operatorId, () -> {
            Map<Long, Integer> depth = computeDepth(templates);
            List<SysMenu> ordered = new ArrayList<>(templates);
            ordered.sort(Comparator.comparingInt(m -> depth.getOrDefault(m.getMenuId(), 0)));

            Map<Long, Long> menuIdMap = new HashMap<>();
            for (SysMenu template : ordered) {
                SysMenu copy = new SysMenu();
                copy.setParentId(template.getParentId() == null || template.getParentId() == 0L
                        ? 0L : menuIdMap.get(template.getParentId()));
                copy.setMenuName(template.getMenuName());
                copy.setMenuType(template.getMenuType());
                copy.setPath(template.getPath());
                copy.setComponent(template.getComponent());
                copy.setPerms(template.getPerms());
                copy.setIcon(template.getIcon());
                copy.setOrderNum(template.getOrderNum());
                copy.setVisible(template.getVisible());
                copy.setStatus(template.getStatus());
                copy.setRemark(template.getRemark());
                menuMapper.insert(copy);
                menuIdMap.put(template.getMenuId(), copy.getMenuId());
            }

            // ---------- 3. 复制模板角色 ----------
            Map<Long, Long> roleIdMap = new HashMap<>();
            for (SysRole template : roleTemplates) {
                SysRole copy = new SysRole();
                copy.setRoleName(template.getRoleName());
                copy.setRoleKey(template.getRoleKey());
                copy.setRoleSort(template.getRoleSort());
                copy.setDataScope(template.getDataScope());
                copy.setStatus(template.getStatus());
                copy.setRemark(template.getRemark());
                roleMapper.insert(copy);
                roleIdMap.put(template.getRoleId(), copy.getRoleId());
            }

            // ---------- 4. 复制授权（old role/menu → new role/menu） ----------
            int grantCount = 0;
            for (Map<String, Object> grant : grants) {
                Long oldRoleId = asLong(grant, "role_id");
                Long oldMenuId = asLong(grant, "menu_id");
                if (oldRoleId == null || oldMenuId == null) {
                    continue;
                }
                Long newRoleId = roleIdMap.get(oldRoleId);
                Long newMenuId = menuIdMap.get(oldMenuId);
                if (newRoleId == null || newMenuId == null) {
                    continue;
                }
                roleMenuMapper.insertOne(tenantId, newRoleId, newMenuId, operatorId);
                grantCount++;
            }

            log.info("租户开通完成：tenantId={}, 菜单副本={}, 角色副本={}, 授权副本={}",
                    tenantId, ordered.size(), roleTemplates.size(), grantCount);
            return new Result(ordered.size(), roleTemplates.size(), grantCount);
        });
    }

    /** 计算每个节点的深度（根为 0），用于"父节点先插入" */
    private Map<Long, Integer> computeDepth(List<SysMenu> menus) {
        Map<Long, SysMenu> byId = new HashMap<>();
        for (SysMenu menu : menus) {
            byId.put(menu.getMenuId(), menu);
        }
        Map<Long, Integer> depth = new HashMap<>();
        for (SysMenu menu : menus) {
            depth.put(menu.getMenuId(), depthOf(menu, byId, depth, 0));
        }
        return depth;
    }

    private int depthOf(SysMenu menu, Map<Long, SysMenu> byId, Map<Long, Integer> memo, int guard) {
        Long id = menu.getMenuId();
        Integer cached = memo.get(id);
        if (cached != null) {
            return cached;
        }
        Long parentId = menu.getParentId();
        if (parentId == null || parentId == 0L || guard > 32) {
            memo.put(id, 0);
            return 0;
        }
        SysMenu parent = byId.get(parentId);
        if (parent == null) {
            memo.put(id, 0);
            return 0;
        }
        int value = depthOf(parent, byId, memo, guard + 1) + 1;
        memo.put(id, value);
        return value;
    }

    private Long asLong(Map<String, Object> row, String key) {
        for (Map.Entry<String, Object> entry : row.entrySet()) {
            if (entry.getKey().equalsIgnoreCase(key) && entry.getValue() instanceof Number number) {
                return number.longValue();
            }
        }
        return null;
    }
}
