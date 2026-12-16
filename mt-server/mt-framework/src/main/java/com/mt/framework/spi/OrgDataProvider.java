package com.mt.framework.spi;

import java.util.Set;

/**
 * 组织数据 SPI（数据权限 scope=4「本部门及以下」需要部门子树）。
 * <p>
 * framework 不依赖 system 的部门实体，通过本接口取纯 ID 集合。
 *
 * @author shang
 */
public interface OrgDataProvider {

    /**
     * 返回 {@code deptId} 自身 + 全部子孙部门 ID（同租户、{@code del_flag=0}）。
     * {@code deptId} 为 null 时返回空集。
     */
    Set<Long> loadDeptAndDescendants(long tenantId, Long deptId);
}
