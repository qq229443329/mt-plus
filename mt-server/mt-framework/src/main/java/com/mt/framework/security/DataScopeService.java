package com.mt.framework.security;

import com.mt.framework.cache.CacheStore;
import com.mt.framework.core.MtConstants;
import com.mt.framework.spi.OrgDataProvider;
import com.mt.framework.spi.PermissionDataProvider;
import com.mt.framework.spi.RoleScope;
import com.mt.framework.tenant.TenantContext;
import com.mt.framework.tenant.TenantInfo;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 数据范围计算与合并。
 * <p>
 * 合并算法（严格按需求）：
 * <ol>
 * <li>取用户所有<b>启用</b>角色（{@code sys_role.status='0'}）；</li>
 * <li>无任何角色 → 空集（列表空、详情 A0304）；</li>
 * <li>任一角色为 {@code 1} → {@code all=true} 短路；</li>
 * <li>否则按维度合并：部门集合取并集（2 贡献配置部门、3 贡献本部门、4 贡献本部门及子孙）
 * 存在 {@code 5} 则追加"创建人=本人"。</li>
 * </ol>
 * 缓存沿用 的版本号方案：{@code mt:ds:{t}:{u}:v{ver}}，变更即 {@code INCR mt:ds:ver:{t}:{u}}。
 *
 * @author shang
 */
@Slf4j
@Service
public class DataScopeService {

    private static final Duration CACHE_TTL = Duration.ofSeconds(300);
    private static final Duration VERSION_TTL = Duration.ofDays(7);

    private final PermissionDataProvider permissionDataProvider;
    private final OrgDataProvider orgDataProvider;
    private final CacheStore cache;

    public DataScopeService(PermissionDataProvider permissionDataProvider,
                            OrgDataProvider orgDataProvider,
                            CacheStore cache) {
        this.permissionDataProvider = permissionDataProvider;
        this.orgDataProvider = orgDataProvider;
        this.cache = cache;
    }

    private static String versionKey(long tenantId, long userId) {
        return MtConstants.KEY_PREFIX + "ds:ver:" + tenantId + ":" + userId;
    }

    private static String dataKey(long tenantId, long userId, long version) {
        return MtConstants.KEY_PREFIX + "ds:" + tenantId + ":" + userId + ":v" + version;
    }

    /**
     * 计算当前上下文用户的数据范围规则（带缓存）。
     */
    public DataScopeRule resolveCurrent() {
        TenantInfo info = TenantContext.get();
        if (info == null) {
            return DataScopeRule.empty(0L);
        }
        // permission-model §2：平台管理员进入某租户上下文后按"该租户全部数据"处理（等价 data_scope=1），
        // 否则切换进租户后会因"在目标租户没有角色"而被判成空集，D-08 的开通流程直接断链。
        if (info.isPlatformAdmin()) {
            return DataScopeRule.all(info.getUserId());
        }
        return resolve(info.getCurrentTenantId(), info.getUserId(), info.getDeptId());
    }

    public DataScopeRule resolve(long tenantId, long userId, Long deptId) {
        String raw = cache.get(dataKey(tenantId, userId, currentVersion(tenantId, userId)));
        if (raw != null) {
            return DataScopeRule.decode(raw, userId);
        }
        DataScopeRule rule = compute(tenantId, userId, deptId);
        cache.set(dataKey(tenantId, userId, currentVersion(tenantId, userId)),
                rule.encode(), CACHE_TTL);
        return rule;
    }

    /** 纯计算（无缓存，便于单测直接断言） */
    public DataScopeRule compute(long tenantId, long userId, Long deptId) {
        // DS-3：本方法会在 @DS("demo") 作用域内被数据权限拦截器调用，
        // 而 sys_* 表只在 master 库 —— 必须显式切回 master，否则 demo 库找不到 sys_user_role
        List<RoleScope> scopes = com.mt.framework.datasource.SystemDs.call(
                () -> permissionDataProvider.loadRoleScopes(tenantId, userId));
        if (scopes == null || scopes.isEmpty()) {
            return DataScopeRule.empty(userId);
        }
        // 短路：任一角色为"全部数据"
        for (RoleScope scope : scopes) {
            if ("1".equals(scope.dataScope())) {
                return DataScopeRule.all(userId);
            }
        }
        Set<Long> deptIds = new LinkedHashSet<>();
        boolean includeSelf = false;
        for (RoleScope scope : scopes) {
            String ds = scope.dataScope();
            if (ds == null) {
                continue;
            }
            switch (ds) {
                case "2" -> {
                    if (scope.deptIds() != null) {
                        deptIds.addAll(scope.deptIds());
                    }
                }
                case "3" -> {
                    if (deptId != null) {
                        deptIds.add(deptId);
                    }
                }
                case "4" -> {
                    if (deptId != null) {
                        deptIds.addAll(com.mt.framework.datasource.SystemDs.call(
                                () -> orgDataProvider.loadDeptAndDescendants(tenantId, deptId)));
                    }
                }
                case "5" -> includeSelf = true;
                default -> log.warn("未知 data_scope 值，已忽略：roleKey={}, dataScope={}",
                        scope.roleKey(), ds);
            }
        }
        return DataScopeRule.of(deptIds, includeSelf, userId);
    }

    public long currentVersion(long tenantId, long userId) {
        String raw = cache.get(versionKey(tenantId, userId));
        if (raw == null || raw.isBlank()) {
            return 0L;
        }
        try {
            return Long.parseLong(raw);
        } catch (NumberFormatException e) {
            return 0L;
        }
    }

    /** 失效数据范围缓存（必须在事务 afterCommit 中调用） */
    public void invalidate(long tenantId, Collection<Long> userIds) {
        if (userIds == null || userIds.isEmpty()) {
            return;
        }
        for (Long userId : userIds) {
            if (userId != null) {
                cache.increment(versionKey(tenantId, userId), VERSION_TTL);
            }
        }
    }

    public void invalidate(long tenantId, long userId) {
        invalidate(tenantId, List.of(userId));
    }

    /** 部门树变更后清空该租户的部门子树缓存（键含版本，无需 SCAN） */
    public void evictDeptTree(long tenantId) {
        cache.increment(MtConstants.KEY_PREFIX + "ds:deptver:" + tenantId, VERSION_TTL);
    }
}
