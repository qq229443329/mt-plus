package com.mt.framework.datasource;

import com.baomidou.dynamic.datasource.DynamicRoutingDataSource;
import com.baomidou.dynamic.datasource.exception.CannotFindDataSourceException;
import com.baomidou.dynamic.datasource.toolkit.DynamicDataSourceContextHolder;
import com.mt.framework.core.DependencyUnavailableException;
import com.mt.framework.core.ErrorCode;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import javax.sql.DataSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 模块库未配置的降级语义。
 * <p>
 * 核心断言：{@code @DS("demo")} 且 demo 库未配置时，必须抛
 * {@link DependencyUnavailableException}（→ 503 {@code A0110}）
 * <b>不能</b>是原始的 {@code CannotFindDataSourceException}（会被兜底成 500 A0100）。
 *
 * @author shang
 */
class SafeRoutingDataSourceTest {

    @AfterEach
    void tearDown() {
        DynamicDataSourceContextHolder.clear();
    }

    @Test
    @DisplayName("逻辑库键不存在 → DependencyUnavailableException（A0110）")
    void missingKeyBecomes503() {
        DynamicRoutingDataSource delegate = mock(DynamicRoutingDataSource.class);
        when(delegate.determineDataSource()).thenThrow(new CannotFindDataSourceException("demo"));
        SafeRoutingDataSource safe = new SafeRoutingDataSource(delegate);

        DynamicDataSourceContextHolder.push("demo");
        assertThatThrownBy(safe::determineDataSource)
                .isInstanceOf(DependencyUnavailableException.class)
                .extracting(e -> ((DependencyUnavailableException) e).getErrorCode())
                .isEqualTo(ErrorCode.DEPENDENCY_UNAVAILABLE);
    }

    @Test
    @DisplayName("异常消息带出缺失的逻辑库键，便于定位")
    void messageContainsKey() {
        DynamicRoutingDataSource delegate = mock(DynamicRoutingDataSource.class);
        when(delegate.determineDataSource()).thenThrow(new CannotFindDataSourceException("demo"));
        SafeRoutingDataSource safe = new SafeRoutingDataSource(delegate);

        DynamicDataSourceContextHolder.push("demo");
        assertThatThrownBy(safe::determineDataSource)
                .hasMessageContaining("demo");
    }

    @Test
    @DisplayName("键存在时正常返回目标数据源，行为与原始实例一致")
    void normalPathDelegates() {
        DynamicRoutingDataSource delegate = mock(DynamicRoutingDataSource.class);
        DataSource target = mock(DataSource.class);
        when(delegate.determineDataSource()).thenReturn(target);
        SafeRoutingDataSource safe = new SafeRoutingDataSource(delegate);

        assertThat(safe.determineDataSource()).isSameAs(target);
    }

    @Test
    @DisplayName("非 CannotFindDataSourceException 不吞掉（避免把语法错误误报成 503）")
    void otherExceptionsPropagate() {
        DynamicRoutingDataSource delegate = mock(DynamicRoutingDataSource.class);
        when(delegate.determineDataSource()).thenThrow(new IllegalStateException("boom"));
        SafeRoutingDataSource safe = new SafeRoutingDataSource(delegate);

        assertThatThrownBy(safe::determineDataSource)
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    @DisplayName("保持 instanceof DynamicRoutingDataSource（不破坏按类型注入）")
    void keepsType() {
        DynamicRoutingDataSource delegate = mock(DynamicRoutingDataSource.class);
        assertThat(new SafeRoutingDataSource(delegate)).isInstanceOf(DynamicRoutingDataSource.class);
    }
}
