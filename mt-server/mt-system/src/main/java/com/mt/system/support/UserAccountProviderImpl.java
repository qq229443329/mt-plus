package com.mt.system.support;

import com.mt.framework.spi.AccountStatus;
import com.mt.framework.spi.LoginAccount;
import com.mt.framework.spi.UserAccountProvider;
import com.mt.framework.tenant.TenantContext;
import com.mt.system.entity.SysTenant;
import com.mt.system.entity.SysUser;
import com.mt.system.mapper.SysRoleMapper;
import com.mt.system.mapper.SysTenantMapper;
import com.mt.system.mapper.SysUserMapper;
import org.springframework.stereotype.Service;

/**
 * 用户账号 SPI 实现。
 * <p>
 * <b>关键</b>：查询 {@code sys_user}/{@code sys_dept} 前必须把租户上下文切到目标租户
 * （{@code TenantContext.runAs}），否则租户拦截器会按当前上下文（平台管理员切换租户时可能是
 * 别的租户）注入错误的 {@code tenant_id}。
 *
 * @author shang
 */
@Service
public class UserAccountProviderImpl implements UserAccountProvider {

    private final SysTenantMapper tenantMapper;
    private final SysUserMapper userMapper;
    private final SysRoleMapper roleMapper;

    public UserAccountProviderImpl(SysTenantMapper tenantMapper,
                                   SysUserMapper userMapper,
                                   SysRoleMapper roleMapper) {
        this.tenantMapper = tenantMapper;
        this.userMapper = userMapper;
        this.roleMapper = roleMapper;
    }

    @Override
    public LoginAccount loadForLogin(String tenantCode, String username) {
        SysTenant tenant = tenantMapper.selectByCode(tenantCode);
        if (tenant == null) {
            return LoginAccount.tenantNotFound(tenantCode);
        }
        long tenantId = tenant.getTenantId();
        SysUser user = TenantContext.runAs(tenantId, 0L, () -> userMapper.selectByUsername(username));
        if (user == null) {
            return new LoginAccount(true, tenantId, tenant.getTenantCode(), tenant.getTenantName(),
                    tenant.getStatus(), false, 0L, username, null, null, null, null, null, null);
        }
        String deptName = user.getDeptId() == null ? null
                : TenantContext.runAs(tenantId, user.getUserId(),
                        () -> userMapper.selectDeptName(user.getDeptId()));
        return new LoginAccount(true, tenantId, tenant.getTenantCode(), tenant.getTenantName(),
                tenant.getStatus(),
                true, user.getUserId(), user.getUsername(), user.getNickname(), user.getPassword(),
                user.getStatus(), user.getDeptId(), deptName, user.getAvatar());
    }

    @Override
    public AccountStatus loadStatus(long tenantId, long userId) {
        SysUser user = TenantContext.runAs(tenantId, userId, () -> userMapper.selectById(userId));
        if (user == null) {
            return AccountStatus.missing();
        }
        return new AccountStatus(true, user.getStatus(), user.getDelFlag());
    }

    @Override
    public boolean isPlatformSuperAdmin(long tenantId, long userId) {
        return TenantContext.runAs(tenantId, userId,
                () -> roleMapper.countSuperAdminRole(tenantId, userId)) > 0;
    }
}
