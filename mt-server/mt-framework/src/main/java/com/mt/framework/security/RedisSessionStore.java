package com.mt.framework.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.mt.framework.core.MtConstants;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ZSetOperations;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Redis 会话存储。
 * <p>
 * 键结构：
 * <pre>
 * mt:sess:{ownerTenantId}:{sessionId} String(JSON) TTL = session.timeout.seconds
 * mt:sess:loc:{sessionId} String TTL 同上（仅凭 sessionId 定位会话键）
 * mt:sess:user:{ownerTenantId}:{userId} ZSet member=sessionId, score=loginTimeMillis
 * mt:sess:tomb:{sessionId} String TTL = tombstoneSeconds(默认 1800)
 * 值 = {reason}|{tenantId}:{userId}
 * </pre>
 * 键中的 {tenantId} 语义统一为"用户归属租户 ownerTenantId"。
 *
 * @author shang
 */
@Slf4j
@Component
@ConditionalOnProperty(name = "mt.session.store", havingValue = "redis", matchIfMissing = true)
public class RedisSessionStore implements SessionStore {

    private final StringRedisTemplate redis;
    private final ObjectMapper objectMapper;

    public RedisSessionStore(StringRedisTemplate redis, ObjectMapper objectMapper) {
        this.redis = redis;
        this.objectMapper = objectMapper;
    }

    private static String sessKey(long ownerTenantId, String sessionId) {
        return MtConstants.KEY_PREFIX + "sess:" + ownerTenantId + ":" + sessionId;
    }

    private static String locKey(String sessionId) {
        return MtConstants.KEY_PREFIX + "sess:loc:" + sessionId;
    }

    private static String userKey(long ownerTenantId, long userId) {
        return MtConstants.KEY_PREFIX + "sess:user:" + ownerTenantId + ":" + userId;
    }

    private static String tombKey(String sessionId) {
        return MtConstants.KEY_PREFIX + "sess:tomb:" + sessionId;
    }

    @Override
    public void save(SessionInfo session, Duration ttl) {
        try {
            String json = objectMapper.writeValueAsString(session);
            redis.opsForValue().set(sessKey(session.getOwnerTenantId(), session.getSessionId()), json, ttl);
            redis.opsForValue().set(locKey(session.getSessionId()),
                    String.valueOf(session.getOwnerTenantId()), ttl);
        } catch (Exception e) {
            throw new IllegalStateException("会话写入失败", e);
        }
    }

    @Override
    public SessionInfo find(String sessionId) {
        if (sessionId == null) {
            return null;
        }
        String owner = redis.opsForValue().get(locKey(sessionId));
        if (owner == null) {
            return null;
        }
        String json = redis.opsForValue().get(sessKey(Long.parseLong(owner), sessionId));
        if (json == null) {
            return null;
        }
        try {
            return objectMapper.readValue(json, SessionInfo.class);
        } catch (Exception e) {
            log.error("会话反序列化失败，sessionId={}", sessionId, e);
            return null;
        }
    }

    @Override
    public void touch(String sessionId, Duration ttl) {
        String owner = redis.opsForValue().get(locKey(sessionId));
        if (owner == null) {
            return;
        }
        long tenantId = Long.parseLong(owner);
        SessionInfo info = find(sessionId);
        redis.expire(sessKey(tenantId, sessionId), ttl);
        redis.expire(locKey(sessionId), ttl);
        if (info != null) {
            redis.expire(userKey(tenantId, info.getUserId()), ttl);
        }
    }

    @Override
    public void delete(String sessionId) {
        String owner = redis.opsForValue().get(locKey(sessionId));
        if (owner != null) {
            redis.delete(sessKey(Long.parseLong(owner), sessionId));
        }
        redis.delete(locKey(sessionId));
    }

    @Override
    public void markTomb(String sessionId, Duration ttl, String reason, long ownerTenantId, long userId) {
        // 键：mt:sess:tomb:{sessionId}；值：reason|tenantId:userId；TTL 有限（默认 1800s）
        redis.opsForValue().set(tombKey(sessionId),
                reason + "|" + ownerTenantId + ":" + userId, ttl);
    }

    @Override
    public String findTomb(String sessionId) {
        return redis.opsForValue().get(tombKey(sessionId));
    }

    @Override
    public void indexAdd(long ownerTenantId, long userId, String sessionId, long loginTimeMillis, Duration ttl) {
        String key = userKey(ownerTenantId, userId);
        redis.opsForZSet().add(key, sessionId, loginTimeMillis);
        redis.expire(key, ttl);
    }

    @Override
    public void indexRemove(long ownerTenantId, long userId, String sessionId) {
        redis.opsForZSet().remove(userKey(ownerTenantId, userId), sessionId);
    }

    @Override
    public List<SessionInfo> listByUser(long ownerTenantId, long userId) {
        Set<ZSetOperations.TypedTuple<String>> tuples =
                redis.opsForZSet().rangeWithScores(userKey(ownerTenantId, userId), 0, -1);
        if (tuples == null || tuples.isEmpty()) {
            return List.of();
        }
        List<SessionInfo> result = new ArrayList<>();
        for (ZSetOperations.TypedTuple<String> tuple : tuples) {
            String sessionId = tuple.getValue();
            if (sessionId == null) {
                continue;
            }
            SessionInfo info = find(sessionId);
            if (info == null) {
                // 惰性清理：索引项对应的会话已过期
                redis.opsForZSet().remove(userKey(ownerTenantId, userId), sessionId);
            } else {
                result.add(info);
            }
        }
        return result;
    }

    @Override
    public long indexSize(long ownerTenantId, long userId) {
        Long size = redis.opsForZSet().zCard(userKey(ownerTenantId, userId));
        return size == null ? 0L : size;
    }

    @Override
    public String oldestSessionId(long ownerTenantId, long userId) {
        Set<String> first = redis.opsForZSet().range(userKey(ownerTenantId, userId), 0, 0);
        if (first == null || first.isEmpty()) {
            return null;
        }
        return first.iterator().next();
    }

    @Override
    public void indexClear(long ownerTenantId, long userId) {
        redis.delete(userKey(ownerTenantId, userId));
    }

    @Override
    public long ttlSeconds(String sessionId) {
        String owner = redis.opsForValue().get(locKey(sessionId));
        if (owner == null) {
            return -2L;
        }
        Long ttl = redis.getExpire(sessKey(Long.parseLong(owner), sessionId), java.util.concurrent.TimeUnit.SECONDS);
        return ttl == null ? -2L : ttl;
    }

    /**
     * 某租户全部活跃会话。
     * <p>
     * 用 {@code KEYS} 而非 {@code SCAN}：在线会话是低频管理操作、且索引键数量等于"活跃用户数"
     * （生产量级可控）。若未来会话量级上万，改为 {@code SCAN} 游标 + 上限截断（接口已有 {@code limit}）。
     */
    @Override
    public List<SessionInfo> listByTenant(long ownerTenantId, int limit) {
        Set<String> keys = redis.keys(MtConstants.KEY_PREFIX + "sess:user:" + ownerTenantId + ":*");
        return collect(keys, limit);
    }

    @Override
    public List<SessionInfo> listAll(int limit) {
        Set<String> keys = redis.keys(MtConstants.KEY_PREFIX + "sess:user:*");
        return collect(keys, limit);
    }

    private List<SessionInfo> collect(Set<String> indexKeys, int limit) {
        List<SessionInfo> result = new ArrayList<>();
        if (indexKeys == null || indexKeys.isEmpty()) {
            return result;
        }
        for (String indexKey : indexKeys) {
            Set<String> sessionIds = redis.opsForZSet().range(indexKey, 0, -1);
            if (sessionIds == null) {
                continue;
            }
            for (String sessionId : sessionIds) {
                SessionInfo info = find(sessionId);
                if (info != null) {
                    result.add(info);
                    if (result.size() >= limit) {
                        result.sort(java.util.Comparator.comparingLong(SessionInfo::getLoginTimeMillis).reversed());
                        return result;
                    }
                } else {
                    redis.opsForZSet().remove(indexKey, sessionId);
                }
            }
        }
        result.sort(java.util.Comparator.comparingLong(SessionInfo::getLoginTimeMillis).reversed());
        return result;
    }
}
