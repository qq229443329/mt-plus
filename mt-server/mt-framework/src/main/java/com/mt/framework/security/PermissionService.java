package com.mt.framework.security;

import com.mt.framework.spi.PermissionDataProvider;
import com.mt.framework.tenant.TenantInfo;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.Collection;
import java.util.List;
import java.util.Set;

/**
 * 权限计算服务。
 * <p>
 * 计算口径：用户所有<b>启用角色</b>的
 * {@code sys_role_menu → sys_menu.perms}（非空且 status=0）去重集合；
 * {@code super_admin} 短路为该租户菜单副本全量权限码。
 *
 * @author shang
 */
@Slf4j
@Service
public class PermissionService {

    private final PermissionDataProvider provider;
    private final PermissionCache permissionCache;

    public PermissionService(PermissionDataProvider provider, PermissionCache permissionCache) {
        this.provider = provider;
        this.permissionCache = permissionCache;
    }

    /**
     * 当前用户的权限码集合（按 currentTenantId 计算）。
     */
    public Set<String> codes(TenantInfo info) {
        long tenantId = info.getCurrentTenantId();
        long userId = info.getUserId();
        // permission-model §2：平台管理员（L1）进入某租户上下文后，默认拥有该租户的全部菜单权限。
        // 实现为"短路返回该租户菜单副本的全量权限码"，不落库展开。
        if (info.isPlatformAdmin()) {
            return permissionCache.getOrLoad(tenantId, userId,
                    () -> com.mt.framework.datasource.SystemDs.call(
                            () -> provider.loadAllPermCodes(tenantId)));
        }
        return permissionCache.getOrLoad(tenantId, userId, () ->
                // DS-3：权限计算读 sys_*，必须在 master 库执行（可能在 @DS 作用域内被调用）
                com.mt.framework.datasource.SystemDs.call(() -> {
                    if (provider.isSuperAdmin(tenantId, userId)) {
                        return provider.loadAllPermCodes(tenantId);
                    }
                    return provider.loadPermCodes(tenantId, userId);
                }));
    }

    public boolean has(TenantInfo info, String perm) {
        if (perm == null || perm.isBlank()) {
            return true;
        }
        return codes(info).contains(perm);
    }

    /**
     * 失效权限缓存。必须在事务提交后调用（tech-spec §8.4）。
     */
    public void invalidate(long tenantId, Collection<Long> userIds) {
        permissionCache.invalidate(tenantId, userIds);
    }

    public void invalidate(long tenantId, long userId) {
        permissionCache.invalidate(tenantId, List.of(userId));
    }
}
