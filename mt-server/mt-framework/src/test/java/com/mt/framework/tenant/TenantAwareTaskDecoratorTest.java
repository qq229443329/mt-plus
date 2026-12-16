package com.mt.framework.tenant;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 租户上下文跨线程传递。
 * <p>
 * 这是"串租户"最高风险点的守门测试：提交时快照 → 执行时恢复 → 执行后清理。
 *
 * @author shang
 */
class TenantAwareTaskDecoratorTest {

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    private static TenantInfo info(long tenantId) {
        return TenantInfo.builder()
                .ownerTenantId(tenantId)
                .currentTenantId(tenantId)
                .userId(tenantId * 10)
                .username("u" + tenantId)
                .build();
    }

    @Test
    @DisplayName("子线程能读到提交线程的租户上下文")
    void propagatesToChildThread() throws Exception {
        TenantContext.set(info(1L));
        AtomicReference<Long> seen = new AtomicReference<>();
        Runnable decorated = new TenantAwareTaskDecorator().decorate(() -> seen.set(TenantContext.requireTenantId()));

        ExecutorService pool = Executors.newSingleThreadExecutor();
        try {
            pool.submit(decorated).get(5, TimeUnit.SECONDS);
        } finally {
            pool.shutdownNow();
        }
        assertThat(seen.get()).isEqualTo(1L);
    }

    @Test
    @DisplayName("子线程执行结束后上下文被清理，不残留到线程池线程")
    void clearsAfterRun() throws Exception {
        TenantContext.set(info(1L));
        AtomicReference<Boolean> insideHasContext = new AtomicReference<>();
        AtomicReference<Boolean> afterHasContext = new AtomicReference<>();

        Runnable decorated = new TenantAwareTaskDecorator().decorate(
                () -> insideHasContext.set(TenantContext.isPresent()));

        ExecutorService pool = Executors.newSingleThreadExecutor();
        try {
            pool.submit(decorated).get(5, TimeUnit.SECONDS);
            // 复用同一线程执行一个未装饰任务，验证上下文已被清理
            pool.submit(() -> afterHasContext.set(TenantContext.isPresent())).get(5, TimeUnit.SECONDS);
        } finally {
            pool.shutdownNow();
        }
        assertThat(insideHasContext.get()).isTrue();
        assertThat(afterHasContext.get()).isFalse();
    }

    @Test
    @DisplayName("两个租户交替提交时互不串租户（AC-31-4）")
    void noCrossTenantLeak() throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(2);
        TenantAwareTaskDecorator decorator = new TenantAwareTaskDecorator();
        try {
            for (int i = 0; i < 100; i++) {
                long tenantId = (i % 2) + 1;
                TenantContext.set(info(tenantId));
                final long expected = tenantId;
                Runnable decorated = decorator.decorate(() -> {
                    long actual = TenantContext.requireTenantId();
                    if (actual != expected) {
                        throw new IllegalStateException("串租户：expected=" + expected + " actual=" + actual);
                    }
                });
                pool.submit(decorated).get(5, TimeUnit.SECONDS);
            }
        } finally {
            pool.shutdownNow();
        }
        // 走到这里说明 100 次交替均未串租户
        assertThat(true).isTrue();
    }

    @Test
    @DisplayName("提交线程无上下文时，子线程也为空（不得伪造 tenantId=0）")
    void nullContextStaysNull() throws Exception {
        AtomicReference<Boolean> hasContext = new AtomicReference<>();
        Runnable decorated = new TenantAwareTaskDecorator().decorate(
                () -> hasContext.set(TenantContext.isPresent()));
        ExecutorService pool = Executors.newSingleThreadExecutor();
        try {
            pool.submit(decorated).get(5, TimeUnit.SECONDS);
        } finally {
            pool.shutdownNow();
        }
        assertThat(hasContext.get()).isFalse();
    }
}
