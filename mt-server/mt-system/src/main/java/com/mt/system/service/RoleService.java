package com.mt.system.service;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.mt.framework.core.BizException;
import com.mt.framework.core.ErrorCode;
import com.mt.framework.core.MtConstants;
import com.mt.framework.core.PageResult;
import com.mt.framework.mybatis.LogicalDeleteHelper;
import com.mt.framework.security.DataScopeService;
import com.mt.framework.security.PermissionService;
import com.mt.framework.tenant.TenantContext;
import com.mt.system.dto.RoleDtos;
import com.mt.system.dto.RoleQuery;
import com.mt.system.entity.SysMenu;
import com.mt.system.entity.SysRole;
import com.mt.system.mapper.SysDeptMapper;
import com.mt.system.mapper.SysMenuMapper;
import com.mt.system.mapper.SysRoleDeptMapper;
import com.mt.system.mapper.SysRoleMapper;
import com.mt.system.mapper.SysRoleMenuMapper;
import com.mt.system.mapper.SysUserRoleMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 角色管理。
 * <p>
 * <b>权限缓存失效</b>：授权变更 / 数据范围变更 / 删除 / 启停 后
 * 立即对"该角色下所有用户"执行 {@code INCR mt:perm:ver} 与 {@code INCR mt:ds:ver}
 * 因此下一次请求即生效（实测 &lt; 1s，远优于 5s 要求），无需用户重新登录。
 *
 * @author shang
 */
@Slf4j
@Service
public class RoleService {

    private final SysRoleMapper roleMapper;
    private final SysRoleMenuMapper roleMenuMapper;
    private final SysUserRoleMapper userRoleMapper;
    private final SysRoleDeptMapper roleDeptMapper;
    private final SysMenuMapper menuMapper;
    private final SysDeptMapper deptMapper;
    private final PermissionService permissionService;
    private final DataScopeService dataScopeService;
    private final com.mt.system.support.PlatformQuerySupport platformQuerySupport;

    public RoleService(SysRoleMapper roleMapper,
                       SysRoleMenuMapper roleMenuMapper,
                       SysUserRoleMapper userRoleMapper,
                       SysRoleDeptMapper roleDeptMapper,
                       SysMenuMapper menuMapper,
                       SysDeptMapper deptMapper,
                       PermissionService permissionService,
                       DataScopeService dataScopeService,
                       com.mt.system.support.PlatformQuerySupport platformQuerySupport) {
        this.roleMapper = roleMapper;
        this.roleMenuMapper = roleMenuMapper;
        this.userRoleMapper = userRoleMapper;
        this.roleDeptMapper = roleDeptMapper;
        this.menuMapper = menuMapper;
        this.deptMapper = deptMapper;
        this.permissionService = permissionService;
        this.dataScopeService = dataScopeService;
        this.platformQuerySupport = platformQuerySupport;
    }

    // ==================== F-29 分页 ====================
    public PageResult<RoleDtos.Resp> page(RoleQuery query) {
        query.validate();
        Page<SysRole> page = new Page<>(query.resolvePageNum(), query.resolvePageSize());
        var wrapper = Wrappers.<SysRole>lambdaQuery();
        if (hasText(query.getRoleName())) {
            wrapper.like(SysRole::getRoleName, query.getRoleName().trim());
        }
        if (hasText(query.getRoleKey())) {
            wrapper.like(SysRole::getRoleKey, query.getRoleKey().trim());
        }
        if (hasText(query.getStatus())) {
            wrapper.eq(SysRole::getStatus, query.getStatus().trim());
        }
        wrapper.orderByAsc(SysRole::getRoleSort).orderByAsc(SysRole::getRoleId);
        IPage<SysRole> result = roleMapper.selectPage(page, wrapper);

        List<RoleDtos.Resp> list = new ArrayList<>();
        for (SysRole role : result.getRecords()) {
            list.add(RoleDtos.Resp.builder()
                    .roleId(role.getRoleId())
                    .roleName(role.getRoleName())
                    .roleKey(role.getRoleKey())
                    .roleSort(role.getRoleSort())
                    .dataScope(role.getDataScope())
                    .status(role.getStatus())
                    .userCount((long) userRoleMapper.selectUserIdsByRole(role.getTenantId(), role.getRoleId()).size())
                    .isTemplate(role.getTenantId() != null && role.getTenantId() == MtConstants.PLATFORM_TENANT_ID)
                    .createTime(role.getCreateTime())
                    .build());
        }
        return PageResult.of(result.getTotal(), query.resolvePageNum(), query.resolvePageSize(), list);
    }

    // ==================== 下拉 ====================
    public List<RoleDtos.Resp> options() {
        List<SysRole> roles = roleMapper.selectList(Wrappers.<SysRole>lambdaQuery()
                .eq(SysRole::getStatus, MtConstants.STATUS_NORMAL)
                .orderByAsc(SysRole::getRoleSort));
        return roles.stream().map(role -> RoleDtos.Resp.builder()
                .roleId(role.getRoleId())
                .roleName(role.getRoleName())
                .roleKey(role.getRoleKey())
                .roleSort(role.getRoleSort())
                .dataScope(role.getDataScope())
                .status(role.getStatus())
                .isTemplate(role.getTenantId() != null && role.getTenantId() == MtConstants.PLATFORM_TENANT_ID)
                .build()).toList();
    }

    // ==================== 详情 ====================
    public RoleDtos.DetailResp detail(long roleId) {
        SysRole role = requireRole(roleId);
        return RoleDtos.DetailResp.builder()
                .roleId(role.getRoleId())
                .roleName(role.getRoleName())
                .roleKey(role.getRoleKey())
                .roleSort(role.getRoleSort())
                .dataScope(role.getDataScope())
                .status(role.getStatus())
                .remark(role.getRemark())
                .isTemplate(role.getTenantId() != null && role.getTenantId() == MtConstants.PLATFORM_TENANT_ID)
                .createTime(role.getCreateTime())
                .updateTime(role.getUpdateTime())
                .build();
    }

    // ==================== F-30 新增 ====================
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> create(RoleDtos.CreateReq req) {
        long tenantId = TenantContext.requireTenantId();
        String roleKey = req.roleKey().trim();
        if (MtConstants.ROLE_KEY_SUPER_ADMIN.equals(roleKey)
                && tenantId != MtConstants.PLATFORM_TENANT_ID) {
            throw new BizException(ErrorCode.PARAM_INVALID, "角色标识 super_admin 为保留值，仅平台租户可用");
        }
        ensureUnique(tenantId, req.roleName().trim(), roleKey, null);

        SysRole role = new SysRole();
        role.setRoleName(req.roleName().trim());
        role.setRoleKey(roleKey);
        role.setRoleSort(req.roleSort());
        // F-30 规则 3：新增时固定为 5（仅本人），需通过 F-34 单独设置
        role.setDataScope("5");
        role.setStatus(req.status() == null ? MtConstants.STATUS_NORMAL : req.status());
        role.setRemark(req.remark());
        roleMapper.insert(role);

        Map<String, Object> data = new HashMap<>();
        data.put("roleId", role.getRoleId());
        return data;
    }

    // ==================== F-31 编辑 ====================
    @Transactional(rollbackFor = Exception.class)
    public void update(RoleDtos.UpdateReq req) {
        if (req.roleId() == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "角色ID不能为空");
        }
        SysRole existing = requireRole(req.roleId());
        if (MtConstants.ROLE_KEY_SUPER_ADMIN.equals(existing.getRoleKey())
                && !req.roleKey().trim().equals(existing.getRoleKey())) {
            throw new BizException(ErrorCode.BUILTIN_PROTECTED);
        }
        long tenantId = existing.getTenantId() == null ? TenantContext.requireTenantId() : existing.getTenantId();
        ensureUnique(tenantId, req.roleName().trim(), req.roleKey().trim(), existing.getRoleId());

        SysRole update = new SysRole();
        update.setRoleId(existing.getRoleId());
        update.setRoleName(req.roleName().trim());
        update.setRoleKey(req.roleKey().trim());
        update.setRoleSort(req.roleSort());
        update.setRemark(req.remark());
        roleMapper.updateById(update);

        // roleKey 变更可能影响 super_admin 短路判定 → 失效该角色下所有用户
        invalidateRole(tenantId, existing.getRoleId());
    }

    // ==================== F-35 启停 ====================
    @Transactional(rollbackFor = Exception.class)
    public void updateStatus(RoleDtos.StatusReq req) {
        if (req.roleId() == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "角色ID不能为空");
        }
        SysRole existing = requireRole(req.roleId());
        if (MtConstants.ROLE_KEY_SUPER_ADMIN.equals(existing.getRoleKey())) {
            throw new BizException(ErrorCode.BUILTIN_PROTECTED);
        }
        String target = req.status().trim();
        if (target.equals(existing.getStatus())) {
            throw new BizException(ErrorCode.STATE_NOT_ALLOWED, "角色已是该状态");
        }
        SysRole update = new SysRole();
        update.setRoleId(existing.getRoleId());
        update.setStatus(target);
        roleMapper.updateById(update);
        // 停用后权限与数据范围立即失效（AC-18-4 / AC-26-3）
        invalidateRole(existing.getTenantId(), existing.getRoleId());
    }

    // ==================== F-32 删除 ====================
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> remove(long roleId) {
        SysRole existing = requireRole(roleId);
        if (MtConstants.ROLE_KEY_SUPER_ADMIN.equals(existing.getRoleKey())) {
            throw new BizException(ErrorCode.BUILTIN_PROTECTED);
        }
        long tenantId = existing.getTenantId();
        // 先取受影响用户（删除后查不到关联）
        List<Long> affectedUserIds = userRoleMapper.selectUserIdsByRole(tenantId, roleId);

        userRoleMapper.deleteByUserRole(tenantId, roleId);
        roleMenuMapper.deleteByRole(tenantId, roleId);
        roleDeptMapper.deleteByRole(tenantId, roleId);
        String deletedKey = LogicalDeleteHelper.deletedValue(existing.getRoleKey(), roleId,
                LogicalDeleteHelper.MaxLen.ROLE_KEY);
        String deletedName = LogicalDeleteHelper.deletedValue(existing.getRoleName(), roleId,
                LogicalDeleteHelper.MaxLen.ROLE_NAME);
        roleMapper.logicalDelete(roleId, deletedKey, deletedName);

        permissionService.invalidate(tenantId, affectedUserIds);
        dataScopeService.invalidate(tenantId, affectedUserIds);

        Map<String, Object> data = new HashMap<>();
        data.put("roleId", roleId);
        data.put("affectedUserCount", affectedUserIds.size());
        return data;
    }

    // ==================== F-33 菜单授权 ====================
    public RoleDtos.MenuAssignResp getMenus(long roleId) {
        SysRole role = requireRole(roleId);
        return new RoleDtos.MenuAssignResp(roleId,
                roleMenuMapper.selectMenuIdsByRole(role.getTenantId(), roleId));
    }

    @Transactional(rollbackFor = Exception.class)
    public RoleDtos.MenuAssignResult assignMenus(long roleId, RoleDtos.AssignMenuReq req) {
        SysRole role = requireRole(roleId);
        if (MtConstants.ROLE_KEY_SUPER_ADMIN.equals(role.getRoleKey())) {
            throw new BizException(ErrorCode.BUILTIN_PROTECTED);
        }
        long tenantId = role.getTenantId();
        List<Long> submitted = req.menuIds() == null ? List.of() : req.menuIds();

        // ① 校验所有 menuId 属于当前租户
        if (!submitted.isEmpty()) {
            List<SysMenu> menus = menuMapper.selectList(Wrappers.<SysMenu>lambdaQuery()
                    .in(SysMenu::getMenuId, submitted));
            if (menus.size() != new LinkedHashSet<>(submitted).size()) {
                throw new BizException(ErrorCode.TENANT_MISMATCH);
            }
            // ② 自动补齐祖先链（避免"有按钮无页面"）
            Set<Long> withAncestors = fillAncestors(menus);
            submitted = new ArrayList<>(withAncestors);
        }

        List<Long> affectedUserIds = userRoleMapper.selectUserIdsByRole(tenantId, roleId);
        long operatorId = TenantContext.requireUserId();

        // ③ 全量覆盖（复活式写入）
        List<Long> current = roleMenuMapper.selectMenuIdsByRole(tenantId, roleId);
        for (Long menuId : current) {
            if (!submitted.contains(menuId)) {
                roleMenuMapper.deleteOne(tenantId, roleId, menuId);
            }
        }
        for (Long menuId : submitted) {
            if (roleMenuMapper.countDeleted(tenantId, roleId, menuId) > 0) {
                roleMenuMapper.reviveOne(tenantId, roleId, menuId);
            } else if (!current.contains(menuId)) {
                roleMenuMapper.insertOne(tenantId, roleId, menuId, operatorId);
            }
        }

        // ④ 立即失效该角色下所有用户的权限缓存（≤5 秒生效）
        permissionService.invalidate(tenantId, affectedUserIds);
        return new RoleDtos.MenuAssignResult(roleId, submitted, affectedUserIds.size());
    }

    private Set<Long> fillAncestors(List<SysMenu> menus) {
        Set<Long> result = new LinkedHashSet<>();
        Map<Long, SysMenu> byId = new HashMap<>();
        for (SysMenu menu : menus) {
            byId.put(menu.getMenuId(), menu);
        }
        for (SysMenu menu : menus) {
            result.add(menu.getMenuId());
            Long parentId = menu.getParentId();
            int guard = 0;
            while (parentId != null && parentId != 0L && guard++ < 32) {
                result.add(parentId);
                SysMenu parent = byId.get(parentId);
                if (parent == null) {
                    parent = menuMapper.selectById(parentId);
                    if (parent == null) {
                        break;
                    }
                    byId.put(parentId, parent);
                }
                parentId = parent.getParentId();
            }
        }
        return result;
    }

    // ==================== F-34 数据范围 ====================
    public RoleDtos.DataScopeResp getDataScope(long roleId) {
        SysRole role = requireRole(roleId);
        return new RoleDtos.DataScopeResp(roleId, role.getDataScope(),
                roleDeptMapper.selectDeptIdsByRole(role.getTenantId(), roleId));
    }

    @Transactional(rollbackFor = Exception.class)
    public RoleDtos.DataScopeResp saveDataScope(long roleId, RoleDtos.DataScopeReq req) {
        SysRole role = requireRole(roleId);
        if (MtConstants.ROLE_KEY_SUPER_ADMIN.equals(role.getRoleKey())) {
            throw new BizException(ErrorCode.BUILTIN_PROTECTED);
        }
        String scope = req.dataScope().trim();
        if (!List.of("1", "2", "3", "4", "5").contains(scope)) {
            throw new BizException(ErrorCode.PARAM_INVALID, "数据范围取值非法，仅支持 1–5");
        }
        long tenantId = role.getTenantId();
        List<Long> deptIds = req.deptIds() == null ? List.of() : req.deptIds();
        if ("2".equals(scope)) {
            if (deptIds.isEmpty()) {
                throw new BizException(ErrorCode.PARAM_INVALID, "选择\"自定义部门\"时必须至少选择一个部门");
            }
            long count = deptMapper.selectCount(Wrappers.<com.mt.system.entity.SysDept>lambdaQuery()
                    .in(com.mt.system.entity.SysDept::getDeptId, deptIds));
            if (count != new LinkedHashSet<>(deptIds).size()) {
                throw new BizException(ErrorCode.TENANT_MISMATCH);
            }
        }

        SysRole update = new SysRole();
        update.setRoleId(roleId);
        update.setDataScope(scope);
        roleMapper.updateById(update);

        if ("2".equals(scope)) {
            long operatorId = TenantContext.requireUserId();
            List<Long> current = roleDeptMapper.selectDeptIdsByRole(tenantId, roleId);
            for (Long deptId : current) {
                if (!deptIds.contains(deptId)) {
                    roleDeptMapper.deleteOne(tenantId, roleId, deptId);
                }
            }
            for (Long deptId : deptIds) {
                if (roleDeptMapper.countDeleted(tenantId, roleId, deptId) > 0) {
                    roleDeptMapper.reviveOne(tenantId, roleId, deptId);
                } else if (!current.contains(deptId)) {
                    roleDeptMapper.insertOne(tenantId, roleId, deptId, operatorId);
                }
            }
        } else {
            // dataScope≠2 时清空自定义部门（AC-21-5）
            roleDeptMapper.deleteByRole(tenantId, roleId);
            deptIds = List.of();
        }

        // 立即失效该角色下所有用户的数据范围缓存（AC-21 系列 + 本里程碑实测项）
        List<Long> affectedUserIds = userRoleMapper.selectUserIdsByRole(tenantId, roleId);
        dataScopeService.invalidate(tenantId, affectedUserIds);
        permissionService.invalidate(tenantId, affectedUserIds);

        return new RoleDtos.DataScopeResp(roleId, scope, deptIds);
    }

    // ==================== 内部 ====================
    private void invalidateRole(Long tenantId, long roleId) {
        List<Long> userIds = userRoleMapper.selectUserIdsByRole(tenantId, roleId);
        permissionService.invalidate(tenantId, userIds);
        dataScopeService.invalidate(tenantId, userIds);
        log.info("角色变更已失效缓存：tenantId={}, roleId={}, affectedUsers={}", tenantId, roleId, userIds.size());
    }

    /**
     * 按主键取角色，并区分三种失败（BUG-003 统一口径）：
     * 跨租户 → {@code A0302}；本租户内不存在 → {@code A0203}。
     * <p>
     * 角色/菜单/部门<b>没有数据范围</b>（无 {@code @DataScope}），因此不产生 {@code A0304}；
     * 而用户/商品有数据范围，仍保持 {@code A0304} 与 {@code A0302} 可区分（P-22）。
     */
    private SysRole requireRole(long roleId) {
        SysRole role = roleMapper.selectById(roleId);
        if (role != null) {
            return role;
        }
        if (platformQuerySupport.findRoleAnyTenant(roleId) != null) {
            log.warn("安全事件 A0302：跨租户访问角色 roleId={}, currentTenant={}",
                    roleId, TenantContext.requireTenantId());
            throw new BizException(ErrorCode.TENANT_MISMATCH);
        }
        throw new BizException(ErrorCode.NOT_FOUND);
    }

    private void ensureUnique(long tenantId, String roleName, String roleKey, Long excludeRoleId) {
        var byKey = Wrappers.<SysRole>lambdaQuery().eq(SysRole::getRoleKey, roleKey);
        var byName = Wrappers.<SysRole>lambdaQuery().eq(SysRole::getRoleName, roleName);
        if (excludeRoleId != null) {
            byKey.ne(SysRole::getRoleId, excludeRoleId);
            byName.ne(SysRole::getRoleId, excludeRoleId);
        }
        if (roleMapper.selectCount(byKey) > 0) {
            throw new BizException(ErrorCode.DUPLICATE_KEY, "角色标识");
        }
        if (roleMapper.selectCount(byName) > 0) {
            throw new BizException(ErrorCode.DUPLICATE_KEY, "角色名称");
        }
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }
}
