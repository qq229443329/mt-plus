package com.mt.admin.testsupport;

import com.mt.demo.mapper.ScopeProbeMapper;
import com.mt.framework.core.R;
import com.mt.framework.tenant.TenantContext;
import com.mt.framework.tenant.TenantInfo;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 测试探针 Controller。
 * <p>
 * 路径刻意放在 {@code /test/**}（不在 {@code /api/**} 下）→ 不进鉴权链
 * 便于在无会话条件下单独验证数据权限 SQL 与数据源降级行为。
 * <p>
 * <b>注意</b>：不进鉴权链就没有租户上下文，而租户拦截器会因此直接抛异常；
 * 所以 {@code /demo-probe} 显式用 {@code TenantContext.runAs} 构造平台上下文
 * 把"数据源缺失"与"上下文缺失"两个失败原因隔离开。
 *
 * @author shang
 */
@RestController
@RequestMapping("/test")
public class ProbeController {

    private final ScopeProbeMapper scopeProbeMapper;
    private final DemoProbeService demoProbeService;
    private final DbProbeService dbProbeService;

    public ProbeController(ScopeProbeMapper scopeProbeMapper, DemoProbeService demoProbeService,
                           DbProbeService dbProbeService) {
        this.scopeProbeMapper = scopeProbeMapper;
        this.demoProbeService = demoProbeService;
        this.dbProbeService = dbProbeService;
    }

    /** 连接级断言：纯读 → 期望落在从库（返回从库的 catalog 名） */
    @GetMapping("/db-read")
    public R<Map<String, Object>> dbRead() {
        return R.ok(Map.of("catalog", String.valueOf(dbProbeService.readCatalog())));
    }

    /** 连接级断言：同一请求内先写后读 → 期望强制主库 */
    @GetMapping("/db-read-after-write")
    public R<Map<String, Object>> dbReadAfterWrite() {
        return R.ok(Map.of("catalog", String.valueOf(dbProbeService.readCatalogAfterWrite())));
    }

    /** 连接级断言：事务内读 → 期望强制主库 */
    @GetMapping("/db-read-in-tx")
    public R<Map<String, Object>> dbReadInTx() {
        return R.ok(Map.of("catalog", String.valueOf(dbProbeService.readCatalogInTx())));
    }

    @GetMapping("/scope-sql")
    public R<Map<String, Object>> scopeSql() {
        SqlCapture.INSTANCE.clear();
        int rows = scopeProbeMapper.selectUsersInScope().size();
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("rows", rows);
        data.put("sql", SqlCapture.INSTANCE.lastNormalized());
        return R.ok(data);
    }

    @GetMapping("/demo-probe")
    public R<Map<String, Object>> demoProbe() {
        TenantInfo platform = TenantInfo.builder()
                .ownerTenantId(0L)
                .currentTenantId(0L)
                .userId(1L)
                .username("probe")
                .platformAdmin(true)
                .build();
        return TenantContext.runAs(platform,
                () -> R.ok(Map.of("count", demoProbeService.countProducts())));
    }
}
