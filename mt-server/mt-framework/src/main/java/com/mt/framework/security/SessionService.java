package com.mt.framework.security;

import com.mt.framework.core.AuthException;
import com.mt.framework.core.ErrorCode;
import com.mt.framework.core.MtConstants;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.List;
import java.util.UUID;

/**
 * 会话服务。
 * <p>
 * 会话 ID 传递（定死）：请求头 {@code Authorization: Session <sessionId>} 优先
 * Cookie {@code MT_SID} 兜底；<b>不支持</b> URL 参数传递（N-05）。
 *
 * @author shang
 */
@Slf4j
@Service
public class SessionService {

    private final SessionStore store;
    private final AuthProperties props;

    public SessionService(SessionStore store, AuthProperties props) {
        this.store = store;
        this.props = props;
    }

    /**
     * 从请求解析 sessionId（请求头优先，Cookie 兜底）。
     */
    public String resolveSessionId(HttpServletRequest request) {
        String header = request.getHeader(props.getHeaderName());
        if (header != null && !header.isBlank()) {
            String prefix = props.getHeaderPrefix();
            String value = header.trim();
            if (value.regionMatches(true, 0, prefix, 0, prefix.length())) {
                return value.substring(prefix.length()).trim();
            }
            // 兼容直接传裸 sessionId
            if (!value.contains(" ")) {
                return value;
            }
        }
        Cookie[] cookies = request.getCookies();
        if (cookies != null) {
            for (Cookie cookie : cookies) {
                if (props.getCookieName().equals(cookie.getName())) {
                    String value = cookie.getValue();
                    return value == null || value.isBlank() ? null : value.trim();
                }
            }
        }
        return null;
    }

    /**
     * 创建会话：写会话键 + 定位键 + 用户索引；随后按并发上限淘汰最早会话。
     *
     * @return 实际生效的会话（含 sessionId）
     */
    public SessionInfo create(SessionInfo session, int timeoutSeconds, int maxConcurrent) {
        long now = System.currentTimeMillis();
        session.setSessionId(UUID.randomUUID().toString());
        session.setLoginTimeMillis(now);
        session.setLastAccessTimeMillis(now);
        Duration ttl = Duration.ofSeconds(timeoutSeconds);

        store.save(session, ttl);
        store.indexAdd(session.getOwnerTenantId(), session.getUserId(), session.getSessionId(), now, ttl);

        // 并发登录上限：超出则淘汰最早会话（被淘汰者下次请求返回 A0232）
        int limit = Math.max(1, maxConcurrent);
        int guard = 0;
        while (store.indexSize(session.getOwnerTenantId(), session.getUserId()) > limit && guard++ < limit + 5) {
            String oldest = store.oldestSessionId(session.getOwnerTenantId(), session.getUserId());
            if (oldest == null || oldest.equals(session.getSessionId())) {
                break;
            }
            log.info("并发登录超限，淘汰最早会话：tenantId={}, userId={}, evicted={}",
                    session.getOwnerTenantId(), session.getUserId(), oldest);
            kick(oldest);
        }
        return session;
    }

    /**
     * 校验并返回会话。失败语义（permission-model §6.1 步骤 1）：
     * 无会话/已过期/已登出 → {@code A0230}；被强制下线/被顶下线 → {@code A0232}；
     * 账号被停用/删除 → {@code A0236}（AC-15-2 要求停用后旧会话返回 A0236，而非 A0230）。
     */
    public SessionInfo require(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) {
            throw new AuthException(ErrorCode.UNAUTHENTICATED);
        }
        SessionInfo session = store.find(sessionId);
        if (session == null) {
            String tomb = store.findTomb(sessionId);
            String reason = tomb == null ? null : tomb.substring(0, Math.max(0, tomb.indexOf('|')));
            if (SessionStore.REASON_KICKED.equals(reason)) {
                throw new AuthException(ErrorCode.SESSION_KICKED);
            }
            if (SessionStore.REASON_DISABLED.equals(reason)) {
                throw new AuthException(ErrorCode.ACCOUNT_DISABLED);
            }
            throw new AuthException(ErrorCode.UNAUTHENTICATED);
        }
        return session;
    }

    /** 墓碑原因（测试/诊断用）；无墓碑返回 null */
    public String tombReason(String sessionId) {
        String tomb = store.findTomb(sessionId);
        if (tomb == null) {
            return null;
        }
        int idx = tomb.indexOf('|');
        return idx < 0 ? tomb : tomb.substring(0, idx);
    }

    /**
     * 滑动续期（F-11）：每次通过鉴权后 TTL 重置为当前配置值；
     * lastAccessTime 按节流间隔回写，避免每请求一次 SET。
     */
    public void touch(SessionInfo session, int timeoutSeconds) {
        Duration ttl = Duration.ofSeconds(timeoutSeconds);
        long now = System.currentTimeMillis();
        long interval = Math.max(0, props.getLastAccessWriteIntervalSeconds()) * 1000L;
        if (now - session.getLastAccessTimeMillis() >= interval) {
            session.setLastAccessTimeMillis(now);
            store.save(session, ttl);
        } else {
            store.touch(session.getSessionId(), ttl);
        }
    }

    /** 登出（F-12）：删除会话键 + 移出索引；<b>不写墓碑</b>（再请求返回 A0230）；幂等。 */
    public void logout(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) {
            return;
        }
        SessionInfo session = store.find(sessionId);
        if (session != null) {
            store.indexRemove(session.getOwnerTenantId(), session.getUserId(), sessionId);
        }
        store.delete(sessionId);
    }

    /** 强制下线 / 顶下线：删会话 + 写墓碑 + 移出索引（被下线者下次请求 A0232）。 */
    public boolean kick(String sessionId) {
        return kick(sessionId, SessionStore.REASON_KICKED);
    }

    /** 按原因下线（决定旧 sessionId 下次请求返回 A0232 / A0236 / A0230）。 */
    public boolean kick(String sessionId, String reason) {
        SessionInfo session = store.find(sessionId);
        if (session == null) {
            return false;
        }
        store.indexRemove(session.getOwnerTenantId(), session.getUserId(), sessionId);
        store.delete(sessionId);
        // 墓碑：mt:sess:tomb:{sessionId}，TTL = 会话最大存活时长（有限，D-QA-02）
        store.markTomb(sessionId, Duration.ofSeconds(props.getTombstoneSeconds()), reason,
                session.getOwnerTenantId(), session.getUserId());
        return true;
    }

    /** 删除某用户全部会话（停用用户 F-24 / 删除用户 F-27）→ 旧会话下次请求 A0236。 */
    public int kickAllOfUser(long ownerTenantId, long userId) {
        return kickAllOfUser(ownerTenantId, userId, SessionStore.REASON_DISABLED);
    }

    /** 删除某用户全部会话（指定原因）。 */
    public int kickAllOfUser(long ownerTenantId, long userId, String reason) {
        List<SessionInfo> sessions = store.listByUser(ownerTenantId, userId);
        int count = 0;
        for (SessionInfo session : sessions) {
            if (kick(session.getSessionId(), reason)) {
                count++;
            }
        }
        store.indexClear(ownerTenantId, userId);
        return count;
    }

    /** 删除除当前会话外的全部会话（修改本人密码 F-16 规则 3）。 */
    public int kickOthers(long ownerTenantId, long userId, String keepSessionId) {
        return kickOthers(ownerTenantId, userId, keepSessionId, SessionStore.REASON_KICKED);
    }

    /**
     * 下线该用户除指定会话外的全部会话，并写入指定原因的墓碑
     * （F-16 规则 3：本人改密后其它端会话失效 → 原因 {@code credentials} → {@code A0230}）。
     */
    public int kickOthers(long ownerTenantId, long userId, String keepSessionId, String reason) {
        List<SessionInfo> sessions = store.listByUser(ownerTenantId, userId);
        int count = 0;
        for (SessionInfo session : sessions) {
            if (session.getSessionId().equals(keepSessionId)) {
                continue;
            }
            if (kick(session.getSessionId(), reason)) {
                count++;
            }
        }
        return count;
    }
    /**
     * 跨租户切换（F-07）：只改会话里的 {@code currentTenantId}（及用于展示的 tenantCode/Name），
     * <b>存储键与 ownerTenantId 不变</b>。
     */
    public SessionInfo switchTenant(String sessionId, long targetTenantId, String tenantCode,
                                    String tenantName, int timeoutSeconds) {
        SessionInfo session = require(sessionId);
        session.setCurrentTenantId(targetTenantId);
        session.setTenantCode(tenantCode);
        session.setTenantName(tenantName);
        store.save(session, Duration.ofSeconds(timeoutSeconds));
        return session;
    }

    public List<SessionInfo> listOnline(long ownerTenantId, long userId) {
        return store.listByUser(ownerTenantId, userId);
    }

    /** 在线会话（F-13）：租户维度 */
    public List<SessionInfo> listByTenant(long ownerTenantId, int limit) {
        return store.listByTenant(ownerTenantId, limit);
    }

    /** 在线会话（F-13）：跨租户（仅平台上下文） */
    public List<SessionInfo> listAll(int limit) {
        return store.listAll(limit);
    }

    public SessionInfo find(String sessionId) {
        return store.find(sessionId);
    }

    /** 会话剩余存活秒数（/auth/me 的 expireSeconds） */
    public long ttlSeconds(String sessionId) {
        return store.ttlSeconds(sessionId);
    }

    /** 会话 ID 脱敏展示：前 8 位 + ****（F-13） */
    public static String maskSessionId(String sessionId) {
        if (sessionId == null || sessionId.length() <= 8) {
            return "****";
        }
        return sessionId.substring(0, 8) + "****";
    }

    public AuthProperties properties() {
        return props;
    }

    public String cookieName() {
        return props.getCookieName();
    }

    public String sessionHeaderName() {
        return MtConstants.HEADER_SESSION_ID;
    }
}
