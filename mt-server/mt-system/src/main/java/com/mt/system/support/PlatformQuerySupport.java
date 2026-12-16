package com.mt.system.support;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.mt.framework.tenant.IgnoreTenant;
import com.mt.system.dto.UserQuery;
import com.mt.system.entity.SysUser;
import com.mt.system.mapper.SysUserMapper;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 平台视角（跨租户）查询支持。
 * <p>
 * 单独成类的原因：{@code @IgnoreTenant} 是 AOP 注解，**同类自调用不会生效**；
 * 必须由另一个 Bean 调用，切面才会织入。
 * <p>
 * 切面强制校验 {@code platformAdmin == true}，非平台管理员调用 → {@code A0301}。
 *
 * @author shang
 */
@Service
public class PlatformQuerySupport {

    private final SysUserMapper userMapper;
    private final com.mt.system.mapper.SysLoginLogMapper loginLogMapper;
    private final com.mt.system.mapper.SysOperLogMapper operLogMapper;
    private final com.mt.system.mapper.SysRoleMapper roleMapper;
    private final com.mt.system.mapper.SysMenuMapper menuMapper;
    private final com.mt.system.mapper.SysDeptMapper deptMapper;

    public PlatformQuerySupport(SysUserMapper userMapper,
                                com.mt.system.mapper.SysLoginLogMapper loginLogMapper,
                                com.mt.system.mapper.SysOperLogMapper operLogMapper,
                                com.mt.system.mapper.SysRoleMapper roleMapper,
                                com.mt.system.mapper.SysMenuMapper menuMapper,
                                com.mt.system.mapper.SysDeptMapper deptMapper) {
        this.userMapper = userMapper;
        this.loginLogMapper = loginLogMapper;
        this.operLogMapper = operLogMapper;
        this.roleMapper = roleMapper;
        this.menuMapper = menuMapper;
        this.deptMapper = deptMapper;
    }

    /** 各租户用户数（F-01 的 userCount），跨租户聚合 */
    @IgnoreTenant
    public Map<Long, Long> countUsersByTenant() {
        List<Map<String, Object>> rows = userMapper.countUsersGroupByTenant();
        Map<Long, Long> result = new HashMap<>();
        for (Map<String, Object> row : rows) {
            Object tenantId = valueOf(row, "tenant_id");
            Object count = valueOf(row, "user_count");
            if (tenantId instanceof Number t && count instanceof Number c) {
                result.put(t.longValue(), c.longValue());
            }
        }
        return result;
    }

    /** 平台上下文跨租户用户分页（F-21 规则 2） */
    @IgnoreTenant
    public IPage<SysUser> pageAllTenants(IPage<SysUser> page, UserQuery query) {
        return userMapper.selectPageAllTenants(page, query);
    }

    /**
     * 跨租户存在性探测（OwnershipChecker 步骤 ②：判定 A0302）。
     * <p>
     * {@code internalProbe = true}：不做 platformAdmin 门槛（否则普通租户管理员越权会被错报成 A0301）；
     * <b>返回值只用于抛 A0302，绝不回给客户端</b>。
     */
    @IgnoreTenant(internalProbe = true)
    public SysUser findUserAnyTenant(long userId) {
        return userMapper.selectByIdIgnoreTenant(userId);
    }

    /** 角色跨租户存在性探测（BUG-003：R3 详情要返回 A0302 而非 A0203） */
    @IgnoreTenant(internalProbe = true)
    public com.mt.system.entity.SysRole findRoleAnyTenant(long roleId) {
        return roleMapper.selectByIdIgnoreTenant(roleId);
    }

    /** 菜单跨租户存在性探测（BUG-003：M2 详情） */
    @IgnoreTenant(internalProbe = true)
    public com.mt.system.entity.SysMenu findMenuAnyTenant(long menuId) {
        return menuMapper.selectByIdIgnoreTenant(menuId);
    }

    /** 部门跨租户存在性探测（BUG-003：D2 详情） */
    @IgnoreTenant(internalProbe = true)
    public com.mt.system.entity.SysDept findDeptAnyTenant(long deptId) {
        return deptMapper.selectByIdIgnoreTenant(deptId);
    }

    /** 平台上下文跨租户登录日志分页（F-52） */
    @IgnoreTenant
    public com.baomidou.mybatisplus.core.metadata.IPage<com.mt.system.entity.SysLoginLog> loginLogPageAllTenants(
            com.baomidou.mybatisplus.core.metadata.IPage<com.mt.system.entity.SysLoginLog> page,
            com.mt.system.dto.MonitorDtos.LogQuery query,
            java.time.LocalDateTime begin,
            java.time.LocalDateTime end) {
        return loginLogMapper.selectPageAllTenants(page, query.getUsername(), query.getStatus(),
                query.getIpaddr(), begin, end);
    }

    /** 平台上下文跨租户操作日志分页（F-52） */
    @IgnoreTenant
    public com.baomidou.mybatisplus.core.metadata.IPage<com.mt.system.entity.SysOperLog> operLogPageAllTenants(
            com.baomidou.mybatisplus.core.metadata.IPage<com.mt.system.entity.SysOperLog> page,
            com.mt.system.dto.MonitorDtos.LogQuery query,
            java.time.LocalDateTime begin,
            java.time.LocalDateTime end) {
        return operLogMapper.selectPageAllTenants(page, query.getTitle(), query.getOperName(),
                query.getBusinessType(), query.getStatus(), begin, end);
    }

    /** 忽略列名大小写取值（兼容不同驱动/库返回的列名形式） */
    private Object valueOf(Map<String, Object> row, String key) {
        for (Map.Entry<String, Object> entry : row.entrySet()) {
            if (entry.getKey().equalsIgnoreCase(key)) {
                return entry.getValue();
            }
        }
        return null;
    }
}
