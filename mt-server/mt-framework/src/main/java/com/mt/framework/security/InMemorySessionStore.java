package com.mt.framework.security;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 内存会话存储（单测或显式 mt.session.store=memory）。
 * <p>
 * <b>仅限单实例</b>。多实例部署必须切到 {@link RedisSessionStore}
 * （{@code mt.session.store=redis}），否则会话与并发登录淘汰在不同实例间不一致。
 *
 * @author shang
 */
@Component
@ConditionalOnProperty(name = "mt.session.store", havingValue = "memory")
public class InMemorySessionStore implements SessionStore {

    private record Entry(SessionInfo info, long expireAtMillis) {
        boolean expired(long now) {
            return expireAtMillis > 0 && now >= expireAtMillis;
        }
    }

    private final Map<String, Entry> sessions = new ConcurrentHashMap<>();

    /** sessionId -> ownerTenantId（仅凭 sessionId 无法拼出会话键） */
    private final Map<String, Long> location = new ConcurrentHashMap<>();

    /** sessionId -> (原因|tenantId:userId, 墓碑到期时间) */
    private final Map<String, TombEntry> tombs = new ConcurrentHashMap<>();

    private record TombEntry(String value, long expireAtMillis) {
    }

    /** "tenantId:userId" -> (sessionId -> loginTimeMillis) */
    private final Map<String, Map<String, Long>> index = new ConcurrentHashMap<>();

    private static String userKey(long tenantId, long userId) {
        return tenantId + ":" + userId;
    }

    @Override
    public void save(SessionInfo session, Duration ttl) {
        long expireAt = System.currentTimeMillis() + ttl.toMillis();
        sessions.put(session.getSessionId(), new Entry(session, expireAt));
        location.put(session.getSessionId(), session.getOwnerTenantId());
    }

    @Override
    public SessionInfo find(String sessionId) {
        if (sessionId == null) {
            return null;
        }
        Entry entry = sessions.get(sessionId);
        if (entry == null) {
            return null;
        }
        if (entry.expired(System.currentTimeMillis())) {
            sessions.remove(sessionId);
            location.remove(sessionId);
            return null;
        }
        return entry.info();
    }

    @Override
    public void touch(String sessionId, Duration ttl) {
        Entry entry = sessions.get(sessionId);
        if (entry == null) {
            return;
        }
        sessions.put(sessionId, new Entry(entry.info(), System.currentTimeMillis() + ttl.toMillis()));
    }

    @Override
    public void delete(String sessionId) {
        sessions.remove(sessionId);
        location.remove(sessionId);
    }

    @Override
    public void markTomb(String sessionId, Duration ttl, String reason, long ownerTenantId, long userId) {
        tombs.put(sessionId, new TombEntry(reason + "|" + ownerTenantId + ":" + userId,
                System.currentTimeMillis() + ttl.toMillis()));
    }

    @Override
    public String findTomb(String sessionId) {
        TombEntry entry = tombs.get(sessionId);
        if (entry == null) {
            return null;
        }
        if (System.currentTimeMillis() >= entry.expireAtMillis()) {
            tombs.remove(sessionId);
            return null;
        }
        return entry.value();
    }

    @Override
    public void indexAdd(long ownerTenantId, long userId, String sessionId, long loginTimeMillis, Duration ttl) {
        index.computeIfAbsent(userKey(ownerTenantId, userId), k -> new ConcurrentHashMap<>())
                .put(sessionId, loginTimeMillis);
    }

    @Override
    public void indexRemove(long ownerTenantId, long userId, String sessionId) {
        Map<String, Long> map = index.get(userKey(ownerTenantId, userId));
        if (map != null) {
            map.remove(sessionId);
        }
    }

    @Override
    public List<SessionInfo> listByUser(long ownerTenantId, long userId) {
        Map<String, Long> map = index.get(userKey(ownerTenantId, userId));
        if (map == null || map.isEmpty()) {
            return List.of();
        }
        List<Map.Entry<String, Long>> entries = new ArrayList<>(map.entrySet());
        entries.sort(Comparator.comparingLong(Map.Entry::getValue));
        List<SessionInfo> result = new ArrayList<>();
        for (Map.Entry<String, Long> e : entries) {
            SessionInfo info = find(e.getKey());
            if (info == null) {
                map.remove(e.getKey());
            } else {
                result.add(info);
            }
        }
        return result;
    }

    @Override
    public long indexSize(long ownerTenantId, long userId) {
        Map<String, Long> map = index.get(userKey(ownerTenantId, userId));
        if (map == null) {
            return 0L;
        }
        // 惰性清理后再计数
        listByUser(ownerTenantId, userId);
        return map.size();
    }

    @Override
    public String oldestSessionId(long ownerTenantId, long userId) {
        Map<String, Long> map = index.get(userKey(ownerTenantId, userId));
        if (map == null || map.isEmpty()) {
            return null;
        }
        return map.entrySet().stream()
                .min(Comparator.comparingLong(Map.Entry::getValue))
                .map(Map.Entry::getKey)
                .orElse(null);
    }

    @Override
    public void indexClear(long ownerTenantId, long userId) {
        index.remove(userKey(ownerTenantId, userId));
    }

    @Override
    public long ttlSeconds(String sessionId) {
        Entry entry = sessions.get(sessionId);
        if (entry == null) {
            return -2L;
        }
        long remain = entry.expireAtMillis() - System.currentTimeMillis();
        if (remain <= 0) {
            sessions.remove(sessionId);
            location.remove(sessionId);
            return -2L;
        }
        return Math.max(1L, remain / 1000L);
    }

    @Override
    public List<SessionInfo> listByTenant(long ownerTenantId, int limit) {
        String prefix = ownerTenantId + ":";
        List<SessionInfo> result = new ArrayList<>();
        for (Map.Entry<String, Map<String, Long>> entry : index.entrySet()) {
            if (!entry.getKey().startsWith(prefix)) {
                continue;
            }
            for (String sessionId : new ArrayList<>(entry.getValue().keySet())) {
                SessionInfo info = find(sessionId);
                if (info != null) {
                    result.add(info);
                    if (result.size() >= limit) {
                        return result;
                    }
                } else {
                    entry.getValue().remove(sessionId);
                }
            }
        }
        result.sort(Comparator.comparingLong(SessionInfo::getLoginTimeMillis).reversed());
        return result;
    }

    @Override
    public List<SessionInfo> listAll(int limit) {
        List<SessionInfo> result = new ArrayList<>();
        for (Map<String, Long> sessions : index.values()) {
            for (String sessionId : new ArrayList<>(sessions.keySet())) {
                SessionInfo info = find(sessionId);
                if (info != null) {
                    result.add(info);
                    if (result.size() >= limit) {
                        result.sort(Comparator.comparingLong(SessionInfo::getLoginTimeMillis).reversed());
                        return result;
                    }
                } else {
                    sessions.remove(sessionId);
                }
            }
        }
        result.sort(Comparator.comparingLong(SessionInfo::getLoginTimeMillis).reversed());
        return result;
    }

    /** 测试辅助：清空全部会话数据 */
    public void clearAll() {
        sessions.clear();
        location.clear();
        tombs.clear();
        index.clear();
    }

    /** 测试辅助：当前墓碑数量 */
    public int tombCount() {
        return tombs.size();
    }

    /** 测试辅助：当前会话键数量 */
    public int size() {
        return sessions.size();
    }

    /** 测试辅助：索引中的会话 ID 集合 */
    public Set<String> indexedSessions(long ownerTenantId, long userId) {
        Map<String, Long> map = index.get(userKey(ownerTenantId, userId));
        return map == null ? Set.of() : Set.copyOf(map.keySet());
    }
}
