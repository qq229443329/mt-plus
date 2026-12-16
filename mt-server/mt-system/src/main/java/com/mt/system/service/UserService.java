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
import com.mt.framework.security.OwnershipChecker;
import com.mt.framework.security.PermissionService;
import com.mt.framework.security.SessionService;
import com.mt.framework.tenant.TenantContext;
import com.mt.framework.tenant.TenantInfo;
import com.mt.system.dto.UserDtos;
import com.mt.system.dto.UserQuery;
import com.mt.system.entity.SysDept;
import com.mt.system.entity.SysRole;
import com.mt.system.entity.SysTenant;
import com.mt.system.entity.SysUser;
import com.mt.system.mapper.SysDeptMapper;
import com.mt.system.mapper.SysRoleMapper;
import com.mt.system.mapper.SysTenantMapper;
import com.mt.system.mapper.SysUserMapper;
import com.mt.system.mapper.SysUserRoleMapper;
import com.mt.system.support.PlatformQuerySupport;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 用户管理。
 * <p>
 * 归属校验（"先查后写"）统一走 {@link OwnershipChecker}：
 * ① 租户+数据范围命中 → 通过；② 跨租户 → {@code A0302}；③ 租户内超范围 → {@code A0304}；④ 不存在 → {@code A0203}。
 *
 * @author shang
 */
@Slf4j
@Service
public class UserService {

    private final SysUserMapper userMapper;
    private final SysRoleMapper roleMapper;
    private final SysUserRoleMapper userRoleMapper;
    private final SysDeptMapper deptMapper;
    private final SysTenantMapper tenantMapper;
    private final PlatformQuerySupport platformQuerySupport;
    private final OwnershipChecker ownershipChecker;
    private final PasswordEncoder passwordEncoder;
    private final SessionService sessionService;
    private final PermissionService permissionService;
    private final DataScopeService dataScopeService;

    public UserService(SysUserMapper userMapper,
                       SysRoleMapper roleMapper,
                       SysUserRoleMapper userRoleMapper,
                       SysDeptMapper deptMapper,
                       SysTenantMapper tenantMapper,
                       PlatformQuerySupport platformQuerySupport,
                       OwnershipChecker ownershipChecker,
                       PasswordEncoder passwordEncoder,
                       SessionService sessionService,
                       PermissionService permissionService,
                       DataScopeService dataScopeService) {
        this.userMapper = userMapper;
        this.roleMapper = roleMapper;
        this.userRoleMapper = userRoleMapper;
        this.deptMapper = deptMapper;
        this.tenantMapper = tenantMapper;
        this.platformQuerySupport = platformQuerySupport;
        this.ownershipChecker = ownershipChecker;
        this.passwordEncoder = passwordEncoder;
        this.sessionService = sessionService;
        this.permissionService = permissionService;
        this.dataScopeService = dataScopeService;
    }

    // ==================== F-21 分页 ====================
    public PageResult<UserDtos.Resp> page(UserQuery query) {
        query.validate();
        TenantInfo info = TenantContext.get();
        Page<SysUser> page = new Page<>(query.resolvePageNum(), query.resolvePageSize());

        IPage<SysUser> result;
        boolean platformScope = info.getCurrentTenantId() == MtConstants.PLATFORM_TENANT_ID;
        if (platformScope) {
            // 平台上下文：跨租户（F-21 规则 2），需 @IgnoreTenant 包裹
            result = platformQuerySupport.pageAllTenants(page, query);
        } else {
            result = userMapper.selectPageInScope(page, query);
        }

        List<SysUser> rows = result.getRecords();
        Map<Long, String> deptNames = loadDeptNames(rows);
        Map<Long, List<String>> roleNames = loadRoleNames(rows);
        Map<Long, String> tenantCodes = platformScope ? loadTenantCodes(rows) : Map.of();

        List<UserDtos.Resp> list = new ArrayList<>(rows.size());
        for (SysUser user : rows) {
            list.add(UserDtos.Resp.builder()
                    .userId(user.getUserId())
                    .username(user.getUsername())
                    .nickname(user.getNickname())
                    .deptName(user.getDeptId() == null ? null : deptNames.get(user.getDeptId()))
                    .roleNames(roleNames.getOrDefault(user.getUserId(), List.of()))
                    .phone(user.getPhone())
                    .status(user.getStatus())
                    .tenantCode(platformScope ? tenantCodes.get(user.getTenantId()) : null)
                    .createTime(user.getCreateTime())
                    .build());
        }
        return PageResult.of(result.getTotal(), query.resolvePageNum(), query.resolvePageSize(), list);
    }

    // ==================== F-28 详情 ====================
    public UserDtos.DetailResp detail(long userId) {
        SysUser user = assertOwned(userId);
        String deptName = user.getDeptId() == null ? null
                : TenantContext.runAs(user.getTenantId(), user.getUserId(),
                        () -> userMapper.selectDeptName(user.getDeptId()));
        List<UserDtos.RoleItem> roles = loadRoleItems(user.getTenantId(), userId);
        return UserDtos.DetailResp.builder()
                .userId(user.getUserId())
                .username(user.getUsername())
                .nickname(user.getNickname())
                .deptId(user.getDeptId())
                .deptName(deptName)
                .phone(user.getPhone())
                .email(user.getEmail())
                .gender(user.getGender())
                .avatar(user.getAvatar())
                .status(user.getStatus())
                .remark(user.getRemark())
                .loginIp(user.getLoginIp())
                .loginTime(user.getLoginTime())
                .createTime(user.getCreateTime())
                .roles(roles)
                .build();
    }

    // ==================== F-22 新增 ====================
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> create(UserDtos.CreateReq req) {
        long tenantId = TenantContext.requireTenantId();
        String username = req.username().trim();
        if (userMapper.selectByUsername(username) != null) {
            throw new BizException(ErrorCode.DUPLICATE_KEY, "账号");
        }
        validateDept(req.deptId());
        validateRoles(req.roleIds());

        SysUser user = new SysUser();
        user.setDeptId(req.deptId());
        user.setUsername(username);
        user.setNickname(req.nickname().trim());
        user.setPassword(passwordEncoder.encode(req.password()));
        user.setEmail(req.email());
        user.setPhone(req.phone());
        user.setGender(req.gender() == null ? "0" : req.gender());
        user.setStatus(req.status() == null ? MtConstants.STATUS_NORMAL : req.status());
        user.setRemark(req.remark());
        userMapper.insert(user);

        replaceRoles(tenantId, user.getUserId(), req.roleIds());

        Map<String, Object> data = new HashMap<>();
        data.put("userId", user.getUserId());
        return data;
    }

    // ==================== F-23 编辑 ====================
    @Transactional(rollbackFor = Exception.class)
    public void update(UserDtos.UpdateReq req) {
        if (req.userId() == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "用户ID不能为空");
        }
        if (req.username() != null) {
            throw new BizException(ErrorCode.FIELD_NOT_MODIFIABLE, "username");
        }
        SysUser existing = assertOwned(req.userId());
        if (existing.getUserId() == MtConstants.ADMIN_USER_ID && req.deptId() != null) {
            throw new BizException(ErrorCode.BUILTIN_PROTECTED);
        }
        validateDept(req.deptId());

        SysUser update = new SysUser();
        update.setUserId(existing.getUserId());
        update.setNickname(req.nickname().trim());
        update.setDeptId(req.deptId());
        update.setPhone(req.phone());
        update.setEmail(req.email());
        update.setGender(req.gender());
        update.setRemark(req.remark());
        userMapper.updateById(update);
    }

    // ==================== F-24 启停 ====================
    @Transactional(rollbackFor = Exception.class)
    public void updateStatus(UserDtos.StatusReq req) {
        if (req.userId() == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "用户ID不能为空");
        }
        long selfId = TenantContext.requireUserId();
        if (req.userId() == selfId) {
            throw new BizException(ErrorCode.STATE_NOT_ALLOWED, "不能停用自己");
        }
        if (req.userId() == MtConstants.ADMIN_USER_ID) {
            throw new BizException(ErrorCode.BUILTIN_PROTECTED);
        }
        SysUser existing = assertOwned(req.userId());
        String target = req.status().trim();

        SysUser update = new SysUser();
        update.setUserId(existing.getUserId());
        update.setStatus(target);
        userMapper.updateById(update);

        long tenantId = existing.getTenantId();
        if (MtConstants.STATUS_DISABLED.equals(target)) {
            // 停用后立即删除该用户全部会话（F-24 规则 1）+ 权限缓存失效
            sessionService.kickAllOfUser(tenantId, existing.getUserId());
            permissionService.invalidate(tenantId, existing.getUserId());
            dataScopeService.invalidate(tenantId, existing.getUserId());
        } else {
            permissionService.invalidate(tenantId, existing.getUserId());
            dataScopeService.invalidate(tenantId, existing.getUserId());
        }
    }

    // ==================== F-25 重置密码 ====================
    @Transactional(rollbackFor = Exception.class)
    public void resetPassword(long userId, UserDtos.ResetPwdReq req) {
        if (userId == MtConstants.ADMIN_USER_ID) {
            throw new BizException(ErrorCode.BUILTIN_PROTECTED);
        }
        SysUser existing = assertOwned(userId);
        SysUser update = new SysUser();
        update.setUserId(existing.getUserId());
        update.setPassword(passwordEncoder.encode(req.password()));
        userMapper.updateById(update);
        // 重置后强制重新登录：账号仍可用，只是会话失效 → 旧会话返回 A0230
        sessionService.kickAllOfUser(existing.getTenantId(), existing.getUserId(),
                com.mt.framework.security.SessionStore.REASON_CREDENTIALS);
    }

    // ==================== F-26 分配角色 ====================
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> assignRoles(long userId, UserDtos.AssignRoleReq req) {
        SysUser existing = assertOwned(userId);
        long tenantId = existing.getTenantId();
        List<Long> roleIds = req.roleIds() == null ? List.of() : req.roleIds();
        validateRoles(roleIds);
        if (existing.getUserId() == MtConstants.ADMIN_USER_ID && !roleIds.contains(1L)) {
            throw new BizException(ErrorCode.BUILTIN_PROTECTED);
        }
        replaceRoles(tenantId, existing.getUserId(), roleIds);
        // 变更后立即失效权限与数据范围缓存（≤5 秒生效，无需重新登录）
        permissionService.invalidate(tenantId, existing.getUserId());
        dataScopeService.invalidate(tenantId, existing.getUserId());

        Map<String, Object> data = new HashMap<>();
        data.put("userId", existing.getUserId());
        data.put("roleIds", roleIds);
        data.put("boundCount", roleIds.size());
        return data;
    }

    // ==================== F-27 逻辑删除 ====================
    @Transactional(rollbackFor = Exception.class)
    public void remove(long userId) {
        long selfId = TenantContext.requireUserId();
        if (userId == selfId) {
            throw new BizException(ErrorCode.STATE_NOT_ALLOWED, "不能删除自己");
        }
        if (userId == MtConstants.ADMIN_USER_ID) {
            throw new BizException(ErrorCode.BUILTIN_PROTECTED);
        }
        SysUser existing = assertOwned(userId);
        if (!MtConstants.STATUS_DISABLED.equals(existing.getStatus())) {
            throw new BizException(ErrorCode.STATE_NOT_ALLOWED, "请先停用该用户");
        }
        long tenantId = existing.getTenantId();
        userRoleMapper.deleteByUser(tenantId, existing.getUserId());
        // 删除用户 → 旧会话返回 A0236（账号已不存在/停用）
        sessionService.kickAllOfUser(tenantId, existing.getUserId(),
                com.mt.framework.security.SessionStore.REASON_DISABLED);
        permissionService.invalidate(tenantId, existing.getUserId());
        dataScopeService.invalidate(tenantId, existing.getUserId());

        String deletedUsername = LogicalDeleteHelper.deletedValue(existing.getUsername(),
                existing.getUserId(), LogicalDeleteHelper.MaxLen.USERNAME);
        userMapper.logicalDelete(existing.getUserId(), deletedUsername);
    }

    // ==================== 内部 ====================

    /** 归属校验（先查后写）：A0302 → A0304 → A0203 */
    private SysUser assertOwned(long userId) {
        long currentTenantId = TenantContext.requireTenantId();
        return ownershipChecker.assertOwned("sys_user", userId,
                userMapper::selectByIdInScope,
                id -> userMapper.selectByIdInTenant(id) != null,
                id -> {
                    SysUser any = platformQuerySupport.findUserAnyTenant(id);
                    return any != null && any.getTenantId() != null && any.getTenantId() != currentTenantId;
                });
    }

    /** 全量覆盖式角色绑定（复活式写入，tech-spec §12.2 规则 3） */
    private void replaceRoles(long tenantId, long userId, List<Long> roleIds) {
        Set<Long> target = new LinkedHashSet<>(roleIds == null ? List.of() : roleIds);
        List<Long> current = userRoleMapper.selectRoleIdsByUser(tenantId, userId);
        for (Long roleId : current) {
            if (!target.contains(roleId)) {
                // 仅移除不在目标集合中的
                userRoleMapper.deleteOne(tenantId, userId, roleId);
            }
        }
        long operatorId = TenantContext.requireUserId();
        for (Long roleId : target) {
            if (userRoleMapper.countDeleted(tenantId, userId, roleId) > 0) {
                userRoleMapper.reviveOne(tenantId, userId, roleId);
            } else if (!current.contains(roleId)) {
                userRoleMapper.insertOne(tenantId, userId, roleId, operatorId);
            }
        }
    }

    private void validateDept(Long deptId) {
        if (deptId == null) {
            return;
        }
        SysDept dept = deptMapper.selectById(deptId);
        if (dept == null) {
            throw new BizException(ErrorCode.NOT_FOUND);
        }
        if (!MtConstants.STATUS_NORMAL.equals(dept.getStatus())) {
            throw new BizException(ErrorCode.STATE_NOT_ALLOWED, "所属部门已停用");
        }
    }

    private void validateRoles(Collection<Long> roleIds) {
        if (roleIds == null || roleIds.isEmpty()) {
            return;
        }
        long tenantId = TenantContext.requireTenantId();
        List<SysRole> roles = roleMapper.selectList(Wrappers.<SysRole>lambdaQuery()
                .in(SysRole::getRoleId, roleIds));
        if (roles.size() != new LinkedHashSet<>(roleIds).size()) {
            // 跨租户或不存在：租户拦截器会过滤掉其它租户的角色
            throw new BizException(ErrorCode.TENANT_MISMATCH);
        }
        if (roles.stream().anyMatch(r -> !tenantIdEquals(r, tenantId))) {
            throw new BizException(ErrorCode.TENANT_MISMATCH);
        }
    }

    private boolean tenantIdEquals(SysRole role, long tenantId) {
        return role.getTenantId() != null && role.getTenantId() == tenantId;
    }

    private Map<Long, String> loadDeptNames(List<SysUser> rows) {
        Set<Long> deptIds = new LinkedHashSet<>();
        rows.forEach(u -> {
            if (u.getDeptId() != null) {
                deptIds.add(u.getDeptId());
            }
        });
        if (deptIds.isEmpty()) {
            return Map.of();
        }
        Map<Long, String> result = new HashMap<>();
        for (Map<String, Object> row : userMapper.selectDeptNames(deptIds)) {
            Object id = valueOf(row, "dept_id");
            Object name = valueOf(row, "dept_name");
            if (id instanceof Number n && name != null) {
                result.put(n.longValue(), String.valueOf(name));
            }
        }
        return result;
    }

    private Map<Long, List<String>> loadRoleNames(List<SysUser> rows) {
        if (rows.isEmpty()) {
            return Map.of();
        }
        Set<Long> userIds = new LinkedHashSet<>();
        rows.forEach(u -> userIds.add(u.getUserId()));
        Map<Long, List<String>> result = new HashMap<>();
        for (Map<String, Object> row : userMapper.selectRoleNamesByUserIds(userIds)) {
            Object id = valueOf(row, "user_id");
            Object name = valueOf(row, "role_name");
            if (id instanceof Number n && name != null) {
                result.computeIfAbsent(n.longValue(), k -> new ArrayList<>()).add(String.valueOf(name));
            }
        }
        return result;
    }

    private Map<Long, String> loadTenantCodes(List<SysUser> rows) {
        Set<Long> tenantIds = new LinkedHashSet<>();
        rows.forEach(u -> tenantIds.add(u.getTenantId()));
        if (tenantIds.isEmpty()) {
            return Map.of();
        }
        Map<Long, String> result = new HashMap<>();
        for (SysTenant tenant : tenantMapper.selectList(Wrappers.<SysTenant>lambdaQuery()
                .in(SysTenant::getTenantId, tenantIds))) {
            result.put(tenant.getTenantId(), tenant.getTenantCode());
        }
        return result;
    }

    private List<UserDtos.RoleItem> loadRoleItems(long tenantId, long userId) {
        List<Long> roleIds = TenantContext.runAs(tenantId, userId,
                () -> userRoleMapper.selectRoleIdsByUser(tenantId, userId));
        if (roleIds == null || roleIds.isEmpty()) {
            return List.of();
        }
        List<SysRole> roles = TenantContext.runAs(tenantId, userId,
                () -> roleMapper.selectList(Wrappers.<SysRole>lambdaQuery().in(SysRole::getRoleId, roleIds)));
        return roles.stream()
                .map(r -> new UserDtos.RoleItem(r.getRoleId(), r.getRoleName(), r.getRoleKey()))
                .toList();
    }

    private Object valueOf(Map<String, Object> row, String key) {
        for (Map.Entry<String, Object> entry : row.entrySet()) {
            if (entry.getKey().equalsIgnoreCase(key)) {
                return entry.getValue();
            }
        }
        return null;
    }
}
