package com.mt.framework.security;

import java.time.Duration;
import java.util.List;

/**
 * 会话存储抽象。
 * <p>
 * 键结构（生产实现，前缀 {@code mtrbac:}）：
 * <ul>
 * <li>会话：{@code mt:sess:{ownerTenantId}:{sessionId}} —— String(JSON)</li>
 * <li>会话定位：{@code mt:sess:loc:{sessionId}} —— ownerTenantId（仅凭 sessionId 无法拼出会话键）</li>
 * <li>用户会话索引：{@code mt:sess:user:{ownerTenantId}:{userId}} —— ZSet，score=loginTimeMillis</li>
 * <li>下线墓碑：{@code mt:sess:killed:{sessionId}} —— 用于区分 与</li>
 * </ul>
 *
 * @author shang
 */
public interface SessionStore {

    void save(SessionInfo session, Duration ttl);

    /** 按 sessionId 查找；不存在返回 null（含"已过期"） */
    SessionInfo find(String sessionId);

    /** 滑动续期（会话键 + 定位键 + 索引键） */
    void touch(String sessionId, Duration ttl);

    /** 删除会话（登出） */
    void delete(String sessionId);

    /**
     * 写<b>会话墓碑</b>（D-QA-02）。
     * <p>
     * 键：{@code mt:sess:tomb:{sessionId}}，值：{@code reason|tenantId:userId}，
     * <b>TTL 必须有限</b>（默认 = 会话最大存活时长 1800s，见
     * {@code mt.auth.tombstone-seconds}），禁止永久键。
     * <p>
     * 作用：停用/删除用户时"立即删除全部会话键"与"旧 sessionId 返回 A0236"这两条需求
     * （AC-15-1 与 AC-15-2）本质互斥；墓碑让两者同时成立——会话键确实不存在，
     * 但墓碑仍能告诉鉴权链"这个会话是被停用销毁的"。
     * <p>
     * {@code reason} → 错误码：
     * <ul>
     *   <li>{@code disabled}（账号被停用/删除）→ {@code A0236}</li>
     *   <li>{@code kicked}（强制下线/被顶下线）→ {@code A0232}</li>
     *   <li>{@code credentials}（密码重置/修改）→ {@code A0230}</li>
     * </ul>
     * <b>用户重新启用后墓碑不清理</b>：会话确实已销毁，旧 sessionId 仍应返回 {@code A0236}
     * （必须重新登录），清理墓碑会让它变成 {@code A0230}，与需求不符。
     */
    void markTomb(String sessionId, Duration ttl, String reason, long ownerTenantId, long userId);

    /** 读墓碑原始值（{@code reason|tenantId:userId}）；无墓碑返回 null */
    String findTomb(String sessionId);

    default boolean isTombed(String sessionId) {
        return findTomb(sessionId) != null;
    }

    /** 强制下线 / 被顶下线 */
    String REASON_KICKED = "kicked";

    /** 账号被停用 / 删除 */
    String REASON_DISABLED = "disabled";

    /** 凭证变更（密码重置/修改）→ 会话失效但账号仍可用 */
    String REASON_CREDENTIALS = "credentials";

    void indexAdd(long ownerTenantId, long userId, String sessionId, long loginTimeMillis, Duration ttl);

    void indexRemove(long ownerTenantId, long userId, String sessionId);

    /** 按 loginTime 升序返回该用户的活跃会话（惰性清理已过期项） */
    List<SessionInfo> listByUser(long ownerTenantId, long userId);

    long indexSize(long ownerTenantId, long userId);

    /** 最早登录的 sessionId（并发登录淘汰用）；无则 null */
    String oldestSessionId(long ownerTenantId, long userId);

    void indexClear(long ownerTenantId, long userId);

    /**
     * 会话剩余存活秒数；-1 无过期时间、-2 不存在（与 Redis TTL 语义一致）。
     */
    long ttlSeconds(String sessionId);

    /**
     * 某租户下全部活跃会话（F-13 在线会话）。
     * <p>
     * 平台管理员在平台上下文可跨租户查看时用 {@link #listAll(int)}。
     */
    java.util.List<SessionInfo> listByTenant(long ownerTenantId, int limit);

    /**
     * 全部租户的活跃会话（仅平台上下文使用，调用方必须已通过 {@code @IgnoreTenant} 或平台校验）。
     */
    java.util.List<SessionInfo> listAll(int limit);
}
