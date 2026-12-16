package com.mt.framework.tenant;

import com.mt.framework.datasource.RwContext;
import org.springframework.core.task.TaskDecorator;

/**
 * 租户上下文 + 读写意图的跨线程传递。
 * <p>
 * 语义：<b>提交时快照 → 执行时恢复 → 执行后清理</b>；子线程对上下文的修改不回流父线程。
 * <p>
 * 必须挂到 {@code ThreadPoolTaskExecutor#setTaskDecorator}；
 * {@code new Thread} / {@code CompletableFuture.supplyAsync}（无 executor 参数）/
 * {@code parallelStream} 不走此路径，<b>禁止使用</b>。
 *
 * @author shang
 */
public class TenantAwareTaskDecorator implements TaskDecorator {

    @Override
    public Runnable decorate(Runnable runnable) {
        TenantInfo tenantSnapshot = TenantContext.get();
        RwContext.Snapshot rwSnapshot = RwContext.snapshot();
        return () -> {
            TenantInfo previousTenant = TenantContext.get();
            RwContext.Snapshot previousRw = RwContext.snapshot();
            TenantContext.set(tenantSnapshot);
            RwContext.restore(rwSnapshot);
            try {
                runnable.run();
            } finally {
                if (previousTenant == null) {
                    TenantContext.clear();
                } else {
                    TenantContext.set(previousTenant);
                }
                RwContext.restore(previousRw == null || previousRw.intent() == null ? null : previousRw);
            }
        };
    }
}
