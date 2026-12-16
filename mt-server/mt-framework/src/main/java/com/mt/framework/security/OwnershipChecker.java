package com.mt.framework.security;

import com.mt.framework.core.BizException;
import com.mt.framework.core.ErrorCode;
import com.mt.framework.tenant.TenantContext;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.function.Function;
import java.util.function.Predicate;

/**
 * "先查后写"归属校验。
 * <p>
 * 判定顺序<b>严格</b>为：① 租户+数据范围命中 → 通过；② 忽略租户命中 → 跨租户 {@code A0302}；
 * ③ 仅租户命中 → 范围外 {@code A0304}；④ 都不命中 → {@code A0203}。
 * <p>
 * 为什么 ② 在 ③ 之前：先判"这条数据是不是你的租户"（严重安全事件，需审计）
 * 再判"在你的租户内是否超出数据范围"（普通越权）。
 * <p>
 * 禁止"直接按主键 update/delete"：所有单条写接口必须先经本类读取目标记录。
 *
 * @author shang
 */
@Slf4j
@Component
public class OwnershipChecker {

    /**
     * @param bizName            业务名（日志/审计用）
     * @param id                 目标记录主键
     * @param inScopeLoader      按"租户 + 数据范围"读取（正常 Mapper 查询，拦截器自动注入条件）
     * @param existsInTenant     仅按"<b>当前</b>租户"判断是否存在（忽略数据范围）
     * @param existsInOtherTenant 判断是否存在且<b>属于其它租户</b>（跨租户探测，需 framework 内部权限）
     * @return 命中范围内的记录
     */
    public <T> T assertOwned(String bizName,
                             Long id,
                             Function<Long, T> inScopeLoader,
                             Predicate<Long> existsInTenant,
                             Predicate<Long> existsInOtherTenant) {
        if (id == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "主键不能为空");
        }
        // ① 租户 + 数据范围
        T row = inScopeLoader.apply(id);
        if (row != null) {
            return row;
        }
        // ② 跨租户（存在，但属于别的租户）
        if (existsInOtherTenant != null && existsInOtherTenant.test(id)) {
            log.warn("安全事件 A0302：跨租户访问 biz={}, id={}, tenant={}", bizName, id,
                    TenantContext.requireTenantId());
            throw new BizException(ErrorCode.TENANT_MISMATCH);
        }
        // ③ 本租户内但超出数据范围
        if (existsInTenant != null && existsInTenant.test(id)) {
            throw new BizException(ErrorCode.OUT_OF_DATA_SCOPE);
        }
        // ④ 不存在
        throw new BizException(ErrorCode.NOT_FOUND);
    }

    /**
     * 简化版：只做"租户 + 数据范围"读取，命中即返回，否则按 A0302/A0304/A0203 抛错。
     */
    public <T> T requireInScope(String bizName, Long id, Function<Long, T> inScopeLoader) {
        if (id == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "主键不能为空");
        }
        T row = inScopeLoader.apply(id);
        if (row == null) {
            log.debug("数据不存在或不在范围内：biz={}, id={}", bizName, id);
            throw new BizException(ErrorCode.NOT_FOUND);
        }
        return row;
    }
}
