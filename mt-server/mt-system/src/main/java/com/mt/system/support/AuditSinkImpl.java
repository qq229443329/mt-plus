package com.mt.system.support;

import com.mt.framework.spi.AuditSink;
import com.mt.framework.spi.LoginLogRecord;
import com.mt.framework.spi.OperLogRecord;
import com.mt.framework.tenant.TenantContext;
import com.mt.framework.tenant.TenantInfo;
import com.mt.system.entity.SysLoginLog;
import com.mt.system.entity.SysOperLog;
import com.mt.system.mapper.SysLoginLogMapper;
import com.mt.system.mapper.SysOperLogMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

/**
 * 审计落库实现。
 * <p>
 * 两个方法都：① {@code @Async("mtLogExecutor")} 异步执行（租户上下文由
 * {@code TenantAwareTaskDecorator} 传递）；② <b>吞掉所有异常</b>只记 ERROR ——
 * 审计失败不得影响主流程。
 * <p>
 * 日志表<b>不豁免</b>租户拦截器，因此写入前必须有租户上下文；
 * 登录失败（租户未识别）场景由 {@code AuthService} 用 {@code runAs(0)} 包裹。
 *
 * @author shang
 */
@Slf4j
@Service
public class AuditSinkImpl implements AuditSink {

    private final SysOperLogMapper operLogMapper;
    private final SysLoginLogMapper loginLogMapper;

    public AuditSinkImpl(SysOperLogMapper operLogMapper, SysLoginLogMapper loginLogMapper) {
        this.operLogMapper = operLogMapper;
        this.loginLogMapper = loginLogMapper;
    }

    @Async("mtLogExecutor")
    @Override
    public void saveOperLogAsync(OperLogRecord record) {
        try {
            SysOperLog entity = new SysOperLog();
            entity.setTenantId(record.tenantId());
            entity.setTitle(record.title());
            entity.setBusinessType(record.businessType());
            entity.setMethod(record.method());
            entity.setRequestMethod(record.requestMethod());
            entity.setOperName(record.operName() == null ? "-" : record.operName());
            entity.setDeptName(record.deptName());
            entity.setOperUrl(record.operUrl());
            entity.setOperIp(record.operIp());
            entity.setOperParam(record.operParam());
            entity.setJsonResult(record.jsonResult());
            entity.setStatus(record.status());
            entity.setErrorMsg(record.errorMsg());
            entity.setCostTime(record.costTime());
            entity.setOperTime(record.operTime());
            TenantContext.runAs(record.tenantId(), 0L, () -> operLogMapper.insert(entity));
        } catch (Throwable t) {
            log.error("操作日志落库失败（已降级，不影响业务）：title={}, error={}",
                    record.title(), t.getMessage());
        }
    }

    @Async("mtLogExecutor")
    @Override
    public void saveLoginLogAsync(LoginLogRecord record) {
        try {
            SysLoginLog entity = new SysLoginLog();
            entity.setTenantId(record.tenantId());
            entity.setUsername(record.username());
            entity.setIpaddr(record.ipaddr());
            entity.setLoginLocation(record.loginLocation());
            entity.setBrowser(record.browser());
            entity.setOs(record.os());
            entity.setStatus(record.status());
            entity.setMsg(record.msg());
            entity.setLoginTime(record.loginTime());
            TenantInfo platform = TenantInfo.builder()
                    .ownerTenantId(record.tenantId()).currentTenantId(record.tenantId())
                    .userId(0L).username("system").build();
            TenantContext.runAs(platform, () -> loginLogMapper.insert(entity));
        } catch (Throwable t) {
            log.error("登录日志落库失败（已降级，不影响登录）：username={}, error={}",
                    record.username(), t.getMessage());
        }
    }
}
