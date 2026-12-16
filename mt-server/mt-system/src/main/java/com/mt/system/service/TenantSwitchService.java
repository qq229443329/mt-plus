package com.mt.system.service;

import com.mt.framework.core.BizException;
import com.mt.framework.core.ErrorCode;
import com.mt.framework.core.MtConstants;
import com.mt.framework.security.SessionInfo;
import com.mt.framework.security.SessionService;
import com.mt.framework.security.TenantRuntimeConfig;
import com.mt.framework.tenant.TenantContext;
import com.mt.framework.tenant.TenantInfo;
import com.mt.system.entity.SysTenant;
import com.mt.system.mapper.SysTenantMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 跨租户切换。
 * <p>
 * 语义：
 * <ul>
 * <li>只改会话里的 {@code currentTenantId}（数据过滤维度）
 * <b>会话存储键与 {@code ownerTenantId} 不变</b>（仍按用户归属租户定位）；</li>
 * <li>权限与数据范围缓存键含 {@code tenantId}，因此切换后天然按<b>新租户</b>重新计算
 * （{@code /auth/routers} 返回新租户的菜单副本，而不是平台模板树）；</li>
 * <li>切换后 {@code TenantIdGuardAdvice} 比对的"当前租户"也随之变化
 * （它每次请求都从会话重建 {@code TenantContext}），不会误报 {@code A0220}；</li>
 * <li>切回平台（{@code currentTenantId=0}）后，平台视角的跨租户聚合列表自动恢复
 * 。</li>
 * </ul>
 * 权限：仅平台管理员（{@code system:tenant:switch}），租户管理员由 {@code @RequiresPerm} 拦成 {@code A0301}。
 *
 * @author shang
 */
@Slf4j
@Service
public class TenantSwitchService {

    private final SysTenantMapper tenantMapper;
    private final SessionService sessionService;
    private final TenantRuntimeConfig tenantRuntimeConfig;

    public TenantSwitchService(SysTenantMapper tenantMapper,
                               SessionService sessionService,
                               TenantRuntimeConfig tenantRuntimeConfig) {
        this.tenantMapper = tenantMapper;
        this.sessionService = sessionService;
        this.tenantRuntimeConfig = tenantRuntimeConfig;
    }

    /** A7：切换到目标租户 */
    public Map<String, Object> switchTo(long targetTenantId) {
        TenantInfo info = requireContext();
        if (targetTenantId == info.getCurrentTenantId()) {
            throw new BizException(ErrorCode.STATE_NOT_ALLOWED, "当前已在该租户上下文");
        }
        SysTenant tenant = tenantMapper.selectById(targetTenantId);
        if (tenant == null) {
            throw new BizException(ErrorCode.NOT_FOUND);
        }
        if (!MtConstants.STATUS_NORMAL.equals(tenant.getStatus())) {
            throw new BizException(ErrorCode.STATE_NOT_ALLOWED, "目标租户已停用");
        }
        SessionInfo session = sessionService.switchTenant(
                info.getSessionId(), targetTenantId, tenant.getTenantCode(), tenant.getTenantName(),
                tenantRuntimeConfig.sessionTimeoutSeconds(targetTenantId));
        log.info("租户切换：operator={}, ownerTenant={}, {} -> {}, sessionId={}",
                info.getUsername(), info.getOwnerTenantId(), info.getCurrentTenantId(),
                targetTenantId, info.getSessionId());
        return result(session);
    }

    /** A8：退出切换，回到平台上下文 */
    public Map<String, Object> exitToPlatform() {
        TenantInfo info = requireContext();
        if (info.getCurrentTenantId() == MtConstants.PLATFORM_TENANT_ID) {
            throw new BizException(ErrorCode.STATE_NOT_ALLOWED, "当前已在平台上下文");
        }
        SysTenant platform = tenantMapper.selectById(MtConstants.PLATFORM_TENANT_ID);
        String code = platform == null ? "platform" : platform.getTenantCode();
        String name = platform == null ? "平台租户" : platform.getTenantName();
        SessionInfo session = sessionService.switchTenant(
                info.getSessionId(), MtConstants.PLATFORM_TENANT_ID, code, name,
                tenantRuntimeConfig.sessionTimeoutSeconds(MtConstants.PLATFORM_TENANT_ID));
        log.info("退出租户切换：operator={}, {} -> 0（平台）, sessionId={}",
                info.getUsername(), info.getCurrentTenantId(), info.getSessionId());
        return result(session);
    }

    private Map<String, Object> result(SessionInfo session) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("ownerTenantId", session.getOwnerTenantId());
        data.put("currentTenantId", session.getCurrentTenantId());
        data.put("tenantCode", session.getTenantCode());
        data.put("tenantName", session.getTenantName());
        // 前端必须重新拉取 /auth/routers 与 /auth/perms
        data.put("needReloadRouter", true);
        return data;
    }

    private TenantInfo requireContext() {
        TenantInfo info = TenantContext.get();
        if (info == null || info.getSessionId() == null) {
            throw new BizException(ErrorCode.UNAUTHENTICATED);
        }
        return info;
    }
}
