package com.mt.system.support;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.mt.framework.core.BizException;
import com.mt.framework.core.ErrorCode;
import com.mt.framework.tenant.TenantContext;
import com.mt.system.dto.TenantDtos;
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
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * 平台菜单模板（{@code tenant_id=0}）与租户副本的比对与增量同步。
 *
 * @author shang
 */
@Slf4j
@Service
public class TenantMenuSynchronizer {

    public static final String STATUS_MISSING = "MISSING";
    public static final String STATUS_MATCHED = "MATCHED";
    public static final String STATUS_DRIFT = "DRIFT";

    private static final List<String> TEMPLATE_ROLE_KEYS =
            List.of("tenant_admin", "tenant_user", "auditor");

    private final SysMenuMapper menuMapper;
    private final SysRoleMapper roleMapper;
    private final SysRoleMenuMapper roleMenuMapper;

    public TenantMenuSynchronizer(SysMenuMapper menuMapper,
                                  SysRoleMapper roleMapper,
                                  SysRoleMenuMapper roleMenuMapper) {
        this.menuMapper = menuMapper;
        this.roleMapper = roleMapper;
        this.roleMenuMapper = roleMenuMapper;
    }

  /**
   * 同步结果统计。
   *
   * @param menusInserted 新增菜单节点数
   * @param menusUpdated  按模板更新的已有节点数
   * @param grantsAdded   新增的 {@code sys_role_menu} 行数（含复活）
   */
    public record Result(int menusInserted, int menusUpdated, int grantsAdded) {
    }

    private record MatchRow(
            SysMenu template,
            String matchStatus,
            Long tenantMenuId,
            List<String> driftFields
    ) {
    }

    /**
     * 比对平台模板与租户副本，返回可展示的扁平树节点与汇总。
     */
    public TenantDtos.MenuSyncPreviewResp preview(long tenantId, long operatorId) {
        assertBusinessTenant(tenantId);
        List<SysMenu> templates = loadTemplates(operatorId);
        return TenantContext.runAs(tenantId, operatorId, () -> buildPreview(tenantId, templates));
    }

    /**
     * 仅同步用户勾选的模板节点（自动补齐祖先）；可选覆盖差异字段、补齐模板角色授权。
     */
    @Transactional(rollbackFor = Exception.class)
    public Result syncSelected(long tenantId,
                               long operatorId,
                               List<Long> templateMenuIds,
                               boolean applyTemplateUpdates,
                               boolean syncRoleGrants) {
        assertBusinessTenant(tenantId);
        if (templateMenuIds == null || templateMenuIds.isEmpty()) {
            throw new BizException(ErrorCode.PARAM_INVALID, "请至少选择一项要同步的菜单");
        }
        List<SysMenu> templates = loadTemplates(operatorId);
        Set<Long> selected = expandWithAncestors(templateMenuIds, templates);
        List<SysRole> templateRoles = TenantContext.runAs(0L, operatorId,
                () -> roleMapper.selectList(Wrappers.<SysRole>lambdaQuery()
                        .in(SysRole::getRoleKey, TEMPLATE_ROLE_KEYS)));
        List<Map<String, Object>> templateGrants = TenantContext.runAs(0L, operatorId,
                roleMenuMapper::selectTemplateGrants);

        return TenantContext.runAs(tenantId, operatorId, () -> {
            Analysis analysis = analyze(templates, menuMapper.selectList(Wrappers.<SysMenu>lambdaQuery()
                    .eq(SysMenu::getDelFlag, "0")));

            int inserted = 0;
            int updated = 0;
            Map<String, SysMenu> index = indexByParentAndSignature(analysis.tenantMenus());
            Map<Long, Long> templateToTenant = new HashMap<>(analysis.templateToTenantMenuId());

            for (SysMenu template : analysis.orderedTemplates()) {
                if (!selected.contains(template.getMenuId())) {
                    continue;
                }
                MatchRow row = analysis.rows().get(template.getMenuId());
                String status = row.matchStatus();
                Long tenantParentId = resolveTenantParentId(template, templateToTenant);
                if (tenantParentId == null) {
                    throw new BizException(ErrorCode.DATA_PROCESS_ERROR,
                            "菜单同步失败：请先同步父级菜单，templateMenuId=" + template.getMenuId());
                }
                String slotKey = slotKey(tenantParentId, template);

                if (STATUS_MISSING.equals(status)) {
                    SysMenu copy = copyFields(template, tenantParentId);
                    menuMapper.insert(copy);
                    templateToTenant.put(template.getMenuId(), copy.getMenuId());
                    index.put(slotKey(tenantParentId, copy), copy);
                    inserted++;
                } else if (STATUS_DRIFT.equals(status) && applyTemplateUpdates) {
                    SysMenu matched = index.get(slotKey);
                    if (matched == null && row.tenantMenuId() != null) {
                        matched = menuMapper.selectById(row.tenantMenuId());
                    }
                    if (matched != null) {
                        applyTemplateFields(matched, template, tenantParentId);
                        menuMapper.updateById(matched);
                        templateToTenant.put(template.getMenuId(), matched.getMenuId());
                        updated++;
                    }
                } else {
                    templateToTenant.putIfAbsent(template.getMenuId(), row.tenantMenuId());
                }
            }

            int grantsAdded = 0;
            if (syncRoleGrants) {
                Map<Long, Long> roleIdMap = mapTemplateRoles(templateRoles);
                grantsAdded = syncGrantsForMenus(templateGrants, roleIdMap, templateToTenant, selected, operatorId);
            }

            log.info("租户菜单选择性同步：tenantId={}, selected={}, inserted={}, updated={}, grantsAdded={}",
                    tenantId, selected.size(), inserted, updated, grantsAdded);
            return new Result(inserted, updated, grantsAdded);
        });
    }

    private int syncGrantsForMenus(List<Map<String, Object>> templateGrants,
                                   Map<Long, Long> roleIdMap,
                                   Map<Long, Long> menuIdMap,
                                   Set<Long> templateMenuScope,
                                   long operatorId) {
        long tenantId = TenantContext.requireTenantId();
        int added = 0;
        for (Map<String, Object> grant : templateGrants) {
            Long oldRoleId = asLong(grant, "role_id");
            Long oldMenuId = asLong(grant, "menu_id");
            if (oldRoleId == null || oldMenuId == null || !templateMenuScope.contains(oldMenuId)) {
                continue;
            }
            Long newRoleId = roleIdMap.get(oldRoleId);
            Long newMenuId = menuIdMap.get(oldMenuId);
            if (newRoleId == null || newMenuId == null) {
                continue;
            }
            if (roleMenuMapper.countActive(tenantId, newRoleId, newMenuId) > 0) {
                continue;
            }
            if (roleMenuMapper.countDeleted(tenantId, newRoleId, newMenuId) > 0) {
                roleMenuMapper.reviveOne(tenantId, newRoleId, newMenuId);
            } else {
                roleMenuMapper.insertOne(tenantId, newRoleId, newMenuId, operatorId);
            }
            added++;
        }
        return added;
    }

    private TenantDtos.MenuSyncPreviewResp buildPreview(long tenantId, List<SysMenu> templates) {
        List<SysMenu> tenantMenus = menuMapper.selectList(Wrappers.<SysMenu>lambdaQuery()
                .eq(SysMenu::getDelFlag, "0"));
        Analysis analysis = analyze(templates, tenantMenus);

        int missing = 0;
        int matched = 0;
        int drift = 0;
        List<TenantDtos.MenuSyncPreviewItem> items = new ArrayList<>();
        for (SysMenu template : analysis.orderedTemplates()) {
            MatchRow row = analysis.rows().get(template.getMenuId());
            if (STATUS_MISSING.equals(row.matchStatus())) {
                missing++;
            } else if (STATUS_DRIFT.equals(row.matchStatus())) {
                drift++;
            } else {
                matched++;
            }
            items.add(TenantDtos.MenuSyncPreviewItem.builder()
                    .templateMenuId(template.getMenuId())
                    .parentTemplateMenuId(parentTemplateId(template))
                    .menuName(template.getMenuName())
                    .menuType(template.getMenuType())
                    .path(template.getPath())
                    .component(template.getComponent())
                    .perms(template.getPerms())
                    .orderNum(template.getOrderNum())
                    .matchStatus(row.matchStatus())
                    .tenantMenuId(row.tenantMenuId())
                    .driftFields(row.driftFields())
                    .build());
        }

        List<TenantDtos.MenuSyncTenantOnlyItem> tenantOnly = analysis.tenantOnlyMenus().stream()
                .map(m -> TenantDtos.MenuSyncTenantOnlyItem.builder()
                        .menuId(m.getMenuId())
                        .parentId(m.getParentId())
                        .menuName(m.getMenuName())
                        .menuType(m.getMenuType())
                        .perms(m.getPerms())
                        .path(m.getPath())
                        .build())
                .toList();

        TenantDtos.MenuSyncPreviewSummary summary = TenantDtos.MenuSyncPreviewSummary.builder()
                .tenantId(tenantId)
                .templateTotal(templates.size())
                .missingCount(missing)
                .matchedCount(matched)
                .driftCount(drift)
                .tenantOnlyCount(tenantOnly.size())
                .build();

        return TenantDtos.MenuSyncPreviewResp.builder()
                .summary(summary)
                .items(items)
                .tenantOnlyMenus(tenantOnly)
                .build();
    }

    private record Analysis(
            List<SysMenu> orderedTemplates,
            List<SysMenu> tenantMenus,
            Map<Long, MatchRow> rows,
            Map<Long, Long> templateToTenantMenuId,
            Set<Long> matchedTenantMenuIds
    ) {
        List<SysMenu> tenantOnlyMenus() {
            Set<Long> matched = matchedTenantMenuIds;
            List<SysMenu> only = new ArrayList<>();
            for (SysMenu menu : tenantMenus) {
                if (!matched.contains(menu.getMenuId())) {
                    only.add(menu);
                }
            }
            only.sort(Comparator.comparingInt(m -> m.getOrderNum() == null ? 0 : m.getOrderNum()));
            return only;
        }
    }

  /**
   * 按深度遍历模板，在租户树中解析匹配关系。
   */
    private Analysis analyze(List<SysMenu> templates, List<SysMenu> tenantMenus) {
        Map<String, SysMenu> index = indexByParentAndSignature(tenantMenus);
        Map<Long, Integer> depth = computeDepth(templates);
        List<SysMenu> ordered = new ArrayList<>(templates);
        ordered.sort(Comparator.comparingInt(m -> depth.getOrDefault(m.getMenuId(), 0)));

        Map<Long, Long> templateToTenant = new LinkedHashMap<>();
        Map<Long, MatchRow> rows = new LinkedHashMap<>();
        Set<Long> matchedTenantIds = new HashSet<>();

        for (SysMenu template : ordered) {
            Long tenantParentId = resolveTenantParentId(template, templateToTenant);
            if (tenantParentId == null) {
                rows.put(template.getMenuId(), new MatchRow(template, STATUS_MISSING, null, List.of()));
                continue;
            }
            String slotKey = slotKey(tenantParentId, template);
            SysMenu matched = index.get(slotKey);
            if (matched == null) {
                rows.put(template.getMenuId(), new MatchRow(template, STATUS_MISSING, null, List.of()));
            } else {
                templateToTenant.put(template.getMenuId(), matched.getMenuId());
                matchedTenantIds.add(matched.getMenuId());
                List<String> drift = diffFields(matched, template);
                if (drift.isEmpty()) {
                    rows.put(template.getMenuId(), new MatchRow(template, STATUS_MATCHED, matched.getMenuId(), List.of()));
                } else {
                    rows.put(template.getMenuId(), new MatchRow(template, STATUS_DRIFT, matched.getMenuId(), drift));
                }
            }
        }
        return new Analysis(ordered, tenantMenus, rows, templateToTenant, matchedTenantIds);
    }

    private static Long resolveTenantParentId(SysMenu template, Map<Long, Long> templateToTenant) {
        if (template.getParentId() == null || template.getParentId() == 0L) {
            return 0L;
        }
        return templateToTenant.get(template.getParentId());
    }

    private static Long parentTemplateId(SysMenu template) {
        Long parentId = template.getParentId();
        return parentId == null || parentId == 0L ? null : parentId;
    }

    private static Set<Long> expandWithAncestors(List<Long> templateMenuIds, List<SysMenu> templates) {
        Map<Long, SysMenu> byId = new HashMap<>();
        for (SysMenu menu : templates) {
            byId.put(menu.getMenuId(), menu);
        }
        Set<Long> expanded = new LinkedHashSet<>();
        for (Long id : templateMenuIds) {
            Long current = id;
            int guard = 0;
            while (current != null && guard++ < 64) {
                if (!expanded.add(current)) {
                    break;
                }
                SysMenu menu = byId.get(current);
                if (menu == null) {
                    break;
                }
                Long parent = menu.getParentId();
                current = (parent == null || parent == 0L) ? null : parent;
            }
        }
        return expanded;
    }

    private static List<String> diffFields(SysMenu tenant, SysMenu template) {
        List<String> fields = new ArrayList<>();
        if (!Objects.equals(normalize(tenant.getMenuName()), normalize(template.getMenuName()))) {
            fields.add("menuName");
        }
        if (!Objects.equals(normalize(tenant.getPath()), normalize(template.getPath()))) {
            fields.add("path");
        }
        if (!Objects.equals(normalize(tenant.getComponent()), normalize(template.getComponent()))) {
            fields.add("component");
        }
        if (!Objects.equals(normalize(tenant.getPerms()), normalize(template.getPerms()))) {
            fields.add("perms");
        }
        if (!Objects.equals(normalize(tenant.getIcon()), normalize(template.getIcon()))) {
            fields.add("icon");
        }
        if (!Objects.equals(tenant.getOrderNum(), template.getOrderNum())) {
            fields.add("orderNum");
        }
        if (!Objects.equals(normalize(tenant.getVisible()), normalize(template.getVisible()))) {
            fields.add("visible");
        }
        if (!Objects.equals(normalize(tenant.getStatus()), normalize(template.getStatus()))) {
            fields.add("status");
        }
        return fields;
    }

    private static String normalize(String value) {
        return value == null ? "" : value.trim();
    }

    private List<SysMenu> loadTemplates(long operatorId) {
        List<SysMenu> templates = TenantContext.runAs(0L, operatorId,
                () -> menuMapper.selectList(Wrappers.<SysMenu>lambdaQuery()
                        .orderByAsc(SysMenu::getParentId)
                        .orderByAsc(SysMenu::getOrderNum)));
        if (templates == null || templates.isEmpty()) {
            throw new BizException(ErrorCode.DATA_PROCESS_ERROR, "平台菜单模板为空，无法同步");
        }
        return templates;
    }

    private static void assertBusinessTenant(long tenantId) {
        if (tenantId <= 0) {
            throw new BizException(ErrorCode.BUILTIN_PROTECTED, "内置数据不允许该操作");
        }
    }

    private Map<Long, Long> mapTemplateRoles(List<SysRole> templateRoles) {
        Map<Long, Long> map = new HashMap<>();
        for (SysRole template : templateRoles) {
            SysRole tenantRole = roleMapper.selectOne(Wrappers.<SysRole>lambdaQuery()
                    .eq(SysRole::getRoleKey, template.getRoleKey())
                    .eq(SysRole::getDelFlag, "0")
                    .last("LIMIT 1"));
            if (tenantRole == null) {
                log.warn("租户缺少模板角色 {}，跳过该角色的授权同步", template.getRoleKey());
                continue;
            }
            map.put(template.getRoleId(), tenantRole.getRoleId());
        }
        return map;
    }

    private static Map<String, SysMenu> indexByParentAndSignature(List<SysMenu> menus) {
        Map<String, SysMenu> index = new HashMap<>();
        for (SysMenu menu : menus) {
            long parentId = menu.getParentId() == null ? 0L : menu.getParentId();
            index.put(slotKey(parentId, menu), menu);
        }
        return index;
    }

    private static String slotKey(long parentId, SysMenu menu) {
        return parentId + "\u0002" + menuSignature(menu);
    }

    private static String menuSignature(SysMenu menu) {
        return Objects.toString(menu.getMenuType(), "") + "\u0001"
                + Objects.toString(menu.getPerms(), "") + "\u0001"
                + Objects.toString(menu.getPath(), "") + "\u0001"
                + Objects.toString(menu.getMenuName(), "");
    }

    private static SysMenu copyFields(SysMenu template, long tenantParentId) {
        SysMenu copy = new SysMenu();
        applyTemplateFields(copy, template, tenantParentId);
        return copy;
    }

    private static void applyTemplateFields(SysMenu target, SysMenu template, long tenantParentId) {
        target.setParentId(tenantParentId);
        target.setMenuName(template.getMenuName());
        target.setMenuType(template.getMenuType());
        target.setPath(template.getPath());
        target.setComponent(template.getComponent());
        target.setPerms(template.getPerms());
        target.setIcon(template.getIcon());
        target.setOrderNum(template.getOrderNum());
        target.setVisible(template.getVisible());
        target.setStatus(template.getStatus());
        target.setRemark(template.getRemark());
    }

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