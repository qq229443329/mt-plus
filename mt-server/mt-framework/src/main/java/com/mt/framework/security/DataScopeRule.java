package com.mt.framework.security;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * 合并后的数据范围规则。
 *
 * @param all 是否"全部数据"（任一启用角色 data_scope=1 即短路）
 * @param deptIds 部门维度并集（scope 2 的配置部门 + scope 3 的本部门 + scope 4 的本部门及子孙）
 * @param includeSelf 是否存在"仅本人"维度（scope 5）
 * @param userId 当前用户 ID（includeSelf 时用于 create_by 判定）
 *
 * @author shang
 */
public record DataScopeRule(boolean all, Set<Long> deptIds, boolean includeSelf, long userId) {

    public DataScopeRule {
        deptIds = deptIds == null ? Set.of() : Collections.unmodifiableSet(new LinkedHashSet<>(deptIds));
    }

    public static DataScopeRule all(long userId) {
        return new DataScopeRule(true, Set.of(), false, userId);
    }

    /** 空集：无任何启用角色 → 列表返回空、详情 A0304 */
    public static DataScopeRule empty(long userId) {
        return new DataScopeRule(false, Set.of(), false, userId);
    }

    public static DataScopeRule of(Set<Long> deptIds, boolean includeSelf, long userId) {
        return new DataScopeRule(false, deptIds, includeSelf, userId);
    }

    /** 是否为"空集"（既无部门维度也无本人维度）→ 生成 {@code 1 = 2} */
    public boolean isEmpty() {
        return !all && deptIds.isEmpty() && !includeSelf;
    }

    /** 缓存编码：{@code all|1,2,3|self} */
    public String encode() {
        return (all ? "1" : "0") + "|"
                + String.join(",", deptIds.stream().map(String::valueOf).toList())
                + "|" + (includeSelf ? "1" : "0");
    }

    public static DataScopeRule decode(String raw, long userId) {
        if (raw == null || raw.isBlank()) {
            return empty(userId);
        }
        String[] parts = raw.split("\\|", -1);
        boolean all = parts.length > 0 && "1".equals(parts[0]);
        Set<Long> deptIds = new LinkedHashSet<>();
        if (parts.length > 1 && !parts[1].isBlank()) {
            for (String id : parts[1].split(",")) {
                if (!id.isBlank()) {
                    deptIds.add(Long.parseLong(id.trim()));
                }
            }
        }
        boolean includeSelf = parts.length > 2 && "1".equals(parts[2]);
        return new DataScopeRule(all, deptIds, includeSelf, userId);
    }
}
