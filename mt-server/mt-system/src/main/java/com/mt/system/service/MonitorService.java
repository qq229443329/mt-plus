package com.mt.system.service;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.mt.framework.core.BizException;
import com.mt.framework.core.ErrorCode;
import com.mt.framework.core.MtConstants;
import com.mt.framework.core.PageResult;
import com.mt.framework.security.SessionInfo;
import com.mt.framework.security.SessionService;
import com.mt.framework.tenant.TenantContext;
import com.mt.framework.tenant.TenantInfo;
import com.mt.system.dto.MonitorDtos;
import com.mt.system.entity.SysLoginLog;
import com.mt.system.entity.SysOperLog;
import com.mt.system.entity.SysTenant;
import com.mt.system.mapper.SysLoginLogMapper;
import com.mt.system.mapper.SysOperLogMapper;
import com.mt.system.mapper.SysTenantMapper;
import com.mt.system.support.PlatformQuerySupport;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 监控。
 *
 * @author shang
 */
@Slf4j
@Service
public class MonitorService {

    /** 在线会话单次返回上限（防 Redis KEYS 扫描过大） */
    private static final int SESSION_SCAN_LIMIT = 1000;

    /** 审计日志默认/最大时间跨度（天） */
    private static final int DEFAULT_RANGE_DAYS = 7;
    private static final int MAX_RANGE_DAYS = 90;

    private final SessionService sessionService;
    private final SysLoginLogMapper loginLogMapper;
    private final SysOperLogMapper operLogMapper;
    private final SysTenantMapper tenantMapper;
    private final PlatformQuerySupport platformQuerySupport;

    public MonitorService(SessionService sessionService,
                          SysLoginLogMapper loginLogMapper,
                          SysOperLogMapper operLogMapper,
                          SysTenantMapper tenantMapper,
                          PlatformQuerySupport platformQuerySupport) {
        this.sessionService = sessionService;
        this.loginLogMapper = loginLogMapper;
        this.operLogMapper = operLogMapper;
        this.tenantMapper = tenantMapper;
        this.platformQuerySupport = platformQuerySupport;
    }

    // ==================== F-13 在线会话 ====================
    /**
     * @param canForceLogout 当前用户是否持有 {@code monitor:session:forceLogout}
     *                       （决定是否返回完整 {@code sessionKey}，D-15）
     */
    public PageResult<MonitorDtos.SessionResp> sessionPage(MonitorDtos.SessionQuery query,
                                                           boolean canForceLogout) {
        query.validate();
        TenantInfo info = TenantContext.get();
        boolean platformScope = info.getCurrentTenantId() == MtConstants.PLATFORM_TENANT_ID;

        List<SessionInfo> sessions = platformScope
                ? sessionService.listAll(SESSION_SCAN_LIMIT)
                : sessionService.listByTenant(info.getCurrentTenantId(), SESSION_SCAN_LIMIT);

        String keyword = query.getUsername() == null ? null : query.getUsername().trim();
        List<SessionInfo> filtered = new ArrayList<>();
        for (SessionInfo session : sessions) {
            if (keyword != null && !keyword.isEmpty()
                    && (session.getUsername() == null || !session.getUsername().contains(keyword))) {
                continue;
            }
            filtered.add(session);
        }

        Map<Long, String> tenantCodes = platformScope ? tenantCodes(filtered) : Map.of();

        int pageNum = query.resolvePageNum();
        int pageSize = query.resolvePageSize();
        int from = Math.min((pageNum - 1) * pageSize, filtered.size());
        int to = Math.min(from + pageSize, filtered.size());

        List<MonitorDtos.SessionResp> list = new ArrayList<>();
        for (SessionInfo session : filtered.subList(from, to)) {
            long ttl = sessionService.ttlSeconds(session.getSessionId());
            list.add(MonitorDtos.SessionResp.builder()
                    // 脱敏：前 8 位 + ****（F-13 规则 3）
                    .sessionId(SessionService.maskSessionId(session.getSessionId()))
                    // 完整 ID 仅在持有强制下线权限时返回（D-15）
                    .sessionKey(canForceLogout ? session.getSessionId() : null)
                    .username(session.getUsername())
                    .nickname(session.getNickname())
                    .tenantCode(platformScope ? tenantCodes.get(session.getOwnerTenantId()) : null)
                    .loginIp(session.getLoginIp())
                    .loginTime(session.loginTimeText())
                    .lastAccessTime(session.lastAccessTimeText())
                    .expireSeconds(ttl < 0 ? null : ttl)
                    .current(session.getSessionId().equals(info.getSessionId()))
                    .build());
        }
        return PageResult.of(filtered.size(), pageNum, pageSize, list);
    }

    private Map<Long, String> tenantCodes(List<SessionInfo> sessions) {
        Map<Long, String> result = new HashMap<>();
        for (SessionInfo session : sessions) {
            long tenantId = session.getOwnerTenantId();
            if (!result.containsKey(tenantId)) {
                SysTenant tenant = tenantMapper.selectById(tenantId);
                if (tenant != null) {
                    result.put(tenantId, tenant.getTenantCode());
                }
            }
        }
        return result;
    }

    // ==================== F-14 强制下线 ====================
    public Map<String, Object> forceLogout(String sessionKey) {
        TenantInfo info = TenantContext.get();
        SessionInfo target = sessionService.find(sessionKey);
        if (target == null) {
            throw new BizException(ErrorCode.NOT_FOUND);
        }
        if (target.getOwnerTenantId() != info.getCurrentTenantId()) {
            log.warn("安全事件 A0302：尝试强制下线其它租户会话。operator={}, targetTenant={}, currentTenant={}",
                    info.getUsername(), target.getOwnerTenantId(), info.getCurrentTenantId());
            throw new BizException(ErrorCode.TENANT_MISMATCH);
        }
        if (sessionKey.equals(info.getSessionId())) {
            throw new BizException(ErrorCode.STATE_NOT_ALLOWED, "不能强制下线自己的当前会话");
        }
        sessionService.kick(sessionKey);
        Map<String, Object> data = new HashMap<>();
        data.put("sessionKey", sessionKey);
        data.put("username", target.getUsername());
        return data;
    }

    // ==================== F-52 登录日志 ====================
    public PageResult<MonitorDtos.LoginLogResp> loginLogPage(MonitorDtos.LogQuery query) {
        query.validate();
        LocalDateTime[] range = resolveRange(query);
        Page<SysLoginLog> page = new Page<>(query.resolvePageNum(), query.resolvePageSize());
        TenantInfo info = TenantContext.get();
        boolean platformScope = info.getCurrentTenantId() == MtConstants.PLATFORM_TENANT_ID;

        IPage<SysLoginLog> result = platformScope
                ? platformQuerySupport.loginLogPageAllTenants(page, query, range[0], range[1])
                : loginLogMapper.selectPageByCondition(page, query.getUsername(), query.getStatus(),
                query.getIpaddr(), range[0], range[1]);

        Map<Long, String> tenantCodes = platformScope ? tenantCodesOfLogs(result.getRecords()) : Map.of();
        List<MonitorDtos.LoginLogResp> list = new ArrayList<>();
        for (SysLoginLog row : result.getRecords()) {
            list.add(MonitorDtos.LoginLogResp.builder()
                    .infoId(row.getInfoId())
                    .tenantId(row.getTenantId())
                    .tenantCode(platformScope ? tenantCodes.get(row.getTenantId()) : null)
                    .username(row.getUsername())
                    .ipaddr(row.getIpaddr())
                    .loginLocation(row.getLoginLocation())
                    .browser(row.getBrowser())
                    .os(row.getOs())
                    .status(row.getStatus())
                    .msg(row.getMsg())
                    .loginTime(row.getLoginTime())
                    .build());
        }
        return PageResult.of(result.getTotal(), query.resolvePageNum(), query.resolvePageSize(), list);
    }

    private Map<Long, String> tenantCodesOfLogs(List<SysLoginLog> rows) {
        Map<Long, String> result = new HashMap<>();
        for (SysLoginLog row : rows) {
            result.computeIfAbsent(row.getTenantId(), id -> {
                SysTenant tenant = tenantMapper.selectById(id);
                return tenant == null ? null : tenant.getTenantCode();
            });
        }
        return result;
    }

    // ==================== F-52 操作日志 ====================
    public PageResult<MonitorDtos.OperLogResp> operLogPage(MonitorDtos.LogQuery query) {
        query.validate();
        LocalDateTime[] range = resolveRange(query);
        Page<SysOperLog> page = new Page<>(query.resolvePageNum(), query.resolvePageSize());
        TenantInfo info = TenantContext.get();
        boolean platformScope = info.getCurrentTenantId() == MtConstants.PLATFORM_TENANT_ID;

        IPage<SysOperLog> result = platformScope
                ? platformQuerySupport.operLogPageAllTenants(page, query, range[0], range[1])
                : operLogMapper.selectPageByCondition(page, query.getTitle(), query.getOperName(),
                query.getBusinessType(), query.getStatus(), range[0], range[1]);

        Map<Long, String> tenantCodes = platformScope ? tenantCodesOfOperLogs(result.getRecords()) : Map.of();
        List<MonitorDtos.OperLogResp> list = new ArrayList<>();
        for (SysOperLog row : result.getRecords()) {
            list.add(MonitorDtos.OperLogResp.builder()
                    .operId(row.getOperId())
                    .tenantId(row.getTenantId())
                    .tenantCode(platformScope ? tenantCodes.get(row.getTenantId()) : null)
                    .title(row.getTitle())
                    .businessType(row.getBusinessType())
                    .method(row.getMethod())
                    .requestMethod(row.getRequestMethod())
                    .operName(row.getOperName())
                    .deptName(row.getDeptName())
                    .operUrl(row.getOperUrl())
                    .operIp(row.getOperIp())
                    .operParam(row.getOperParam())
                    .jsonResult(row.getJsonResult())
                    .status(row.getStatus())
                    .errorMsg(row.getErrorMsg())
                    .costTime(row.getCostTime())
                    .operTime(row.getOperTime())
                    .build());
        }
        return PageResult.of(result.getTotal(), query.resolvePageNum(), query.resolvePageSize(), list);
    }

    private Map<Long, String> tenantCodesOfOperLogs(List<SysOperLog> rows) {
        Map<Long, String> result = new HashMap<>();
        for (SysOperLog row : rows) {
            result.computeIfAbsent(row.getTenantId(), id -> {
                SysTenant tenant = tenantMapper.selectById(id);
                return tenant == null ? null : tenant.getTenantCode();
            });
        }
        return result;
    }

    // ==================== 内部 ====================
    /** 时间范围：默认最近 7 天，最大跨度 90 天，超出 A0200（F-52 规则 3） */
    private LocalDateTime[] resolveRange(MonitorDtos.LogQuery query) {
        LocalDateTime end = query.getEndTime() == null ? LocalDateTime.now() : query.getEndTime();
        LocalDateTime begin = query.getBeginTime() == null ? end.minusDays(DEFAULT_RANGE_DAYS) : query.getBeginTime();
        if (begin.isAfter(end)) {
            throw new BizException(ErrorCode.PARAM_INVALID, "开始时间不能晚于结束时间");
        }
        if (java.time.Duration.between(begin, end).toDays() > MAX_RANGE_DAYS) {
            throw new BizException(ErrorCode.PARAM_INVALID, "查询时间跨度不能超过 90 天");
        }
        return new LocalDateTime[]{begin, end};
    }
}
