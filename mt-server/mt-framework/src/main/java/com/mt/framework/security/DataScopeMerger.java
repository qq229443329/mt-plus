package com.mt.framework.security;

import com.mt.framework.spi.RoleScope;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 数据范围合并：为 {@code /auth/me} 展示与数据权限 SQL 过滤提供同一套并集算法，避免展示与查询口径不一致。
 *
 * @author shang
 */
public final class DataScopeMerger {

    private DataScopeMerger() {
    }

    /**
     * 合并后的代表性范围码（用于前端展示"数据可见范围"）：
     * <ul>
     *   <li>无任何启用角色 → {@code null}（空集）</li>
     *   <li>任一角色为 1 → "1"（全部数据，短路）</li>
     *   <li>否则按"最宽"取：4 &gt; 3 &gt; 2 &gt; 5</li>
     * </ul>
     * 注意：多个角色并存时真实可见范围是<b>并集</b>（例如 2∪3），单个码无法完整表达，
     * 因此该字段仅用于展示；判定永远以拦截器生成的并集条件为准。
     */
    public static String representativeScope(List<RoleScope> scopes) {
        if (scopes == null || scopes.isEmpty()) {
            return null;
        }
        for (RoleScope scope : scopes) {
            if ("1".equals(scope.dataScope())) {
                return "1";
            }
        }
        String best = "5";
        int bestRank = 0;
        for (RoleScope scope : scopes) {
            int rank = rank(scope.dataScope());
            if (rank > bestRank) {
                bestRank = rank;
                best = scope.dataScope();
            }
        }
        return best;
    }

    private static int rank(String dataScope) {
        if (dataScope == null) {
            return 0;
        }
        return switch (dataScope) {
            case "4" -> 4;
            case "3" -> 3;
            case "2" -> 2;
            case "5" -> 1;
            default -> 0;
        };
    }

    /** 角色名称去重（保持顺序） */
    public static List<String> roleNames(List<RoleScope> scopes) {
        if (scopes == null || scopes.isEmpty()) {
            return List.of();
        }
        Set<String> names = new LinkedHashSet<>();
        for (RoleScope scope : scopes) {
            if (scope.roleName() != null && !scope.roleName().isBlank()) {
                names.add(scope.roleName());
            }
        }
        return List.copyOf(names);
    }

    /** 部门维度并集（dataScope=2 的配置部门；3/4 由调用方按用户部门补齐） */
    public static Set<Long> configuredDeptIds(List<RoleScope> scopes) {
        Set<Long> result = new LinkedHashSet<>();
        if (scopes == null) {
            return result;
        }
        for (RoleScope scope : scopes) {
            if ("2".equals(scope.dataScope()) && scope.deptIds() != null) {
                result.addAll(scope.deptIds());
            }
        }
        return result;
    }

    /** 是否存在"仅本人"维度（dataScope=5） */
    public static boolean includeSelf(List<RoleScope> scopes) {
        if (scopes == null) {
            return false;
        }
        return scopes.stream().anyMatch(s -> "5".equals(s.dataScope()));
    }
}
