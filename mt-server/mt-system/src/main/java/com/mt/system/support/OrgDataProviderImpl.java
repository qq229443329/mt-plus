package com.mt.system.support;

import com.mt.framework.spi.OrgDataProvider;
import com.mt.framework.tenant.TenantContext;
import com.mt.system.entity.SysDept;
import com.mt.system.mapper.SysDeptMapper;
import org.springframework.stereotype.Service;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 组织数据 SPI 实现：计算"本部门及以下"（data_scope=4）的部门集合。
 * <p>
 * 实现方式：一次查出该租户全部未删除部门（≤100 行，N-03），内存 BFS 展开子树。
 * 选它而不是 SQL 的 {@code FIND_IN_SET}/递归 CTE 的原因见 {@code SysDeptMapper#selectAllForTree}。
 *
 * @author shang
 */
@Service
public class OrgDataProviderImpl implements OrgDataProvider {

    private final SysDeptMapper deptMapper;

    public OrgDataProviderImpl(SysDeptMapper deptMapper) {
        this.deptMapper = deptMapper;
    }

    @Override
    public Set<Long> loadDeptAndDescendants(long tenantId, Long deptId) {
        if (deptId == null) {
            return Set.of();
        }
        List<SysDept> all = TenantContext.runAs(tenantId, 0L, () -> deptMapper.selectAllForTree(tenantId));
        if (all == null || all.isEmpty()) {
            return Set.of(deptId);
        }
        Map<Long, List<Long>> childrenByParent = new HashMap<>();
        for (SysDept dept : all) {
            Long parentId = dept.getParentId() == null ? 0L : dept.getParentId();
            childrenByParent.computeIfAbsent(parentId, k -> new ArrayList<>()).add(dept.getDeptId());
        }
        Set<Long> result = new LinkedHashSet<>();
        Deque<Long> queue = new ArrayDeque<>();
        Set<Long> visited = new HashSet<>();
        queue.add(deptId);
        while (!queue.isEmpty()) {
            Long current = queue.poll();
            if (current == null || !visited.add(current)) {
                continue;
            }
            result.add(current);
            for (Long child : childrenByParent.getOrDefault(current, List.of())) {
                queue.add(child);
            }
        }
        return result;
    }
}
