package com.mt.framework.datasource;

import com.mt.framework.core.DependencyUnavailableException;
import com.mt.framework.core.ErrorCode;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 读写分离路由决策。
 *
 * @author shang
 */
class RwRoutingDataSourceTest {

    private DataSource master;
    private DataSource slave;
    private RwProperties properties;

    @BeforeEach
    void setUp() {
        master = mock(DataSource.class);
        slave = mock(DataSource.class);
        properties = new RwProperties();
        RwContext.clear();
    }

    @AfterEach
    void tearDown() {
        RwContext.clear();
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            TransactionSynchronizationManager.setActualTransactionActive(false);
        }
    }

    private RwRoutingDataSource routing() {
        return new RwRoutingDataSource(master, slave, properties);
    }

    @Test
    @DisplayName("未开启读写分离 → 恒主库")
    void disabledGoesMaster() {
        properties.setEnabled(false);
        RwContext.markRead();
        assertThat(routing().determineCurrentLookupKey()).isEqualTo(RwKey.MASTER);
    }

    @Test
    @DisplayName("读走从库、写走主库")
    void routesByIntent() {
        properties.setEnabled(true);
        RwRoutingDataSource ds = routing();

        RwContext.markRead();
        assertThat(ds.determineCurrentLookupKey()).isEqualTo(RwKey.SLAVE);

        RwContext.markWrite();
        assertThat(ds.determineCurrentLookupKey()).isEqualTo(RwKey.MASTER);
    }

    @Test
    @DisplayName("同一请求写过之后，后续读仍走主库（写后读一致）")
    void readAfterWriteStaysMaster() {
        properties.setEnabled(true);
        RwRoutingDataSource ds = routing();

        RwContext.markWrite();
        RwContext.markRead();
        assertThat(ds.determineCurrentLookupKey()).isEqualTo(RwKey.MASTER);
    }

    @Test
    @DisplayName("事务内强制主库（R-04），即使意图是读、即使 @ForceMaster 未标注")
    void transactionForcesMaster() {
        properties.setEnabled(true);
        RwRoutingDataSource ds = routing();

        RwContext.markRead();
        TransactionSynchronizationManager.setActualTransactionActive(true);
        assertThat(ds.determineCurrentLookupKey()).isEqualTo(RwKey.MASTER);
    }

    @Test
    @DisplayName("@ForceMaster 强制主库")
    void forceMaster() {
        properties.setEnabled(true);
        RwRoutingDataSource ds = routing();

        RwContext.markRead();
        RwContext.forceMaster(true);
        assertThat(ds.determineCurrentLookupKey()).isEqualTo(RwKey.MASTER);
    }

    @Test
    @DisplayName("无从库时恒主库")
    void noSlaveGoesMaster() {
        properties.setEnabled(true);
        RwRoutingDataSource ds = new RwRoutingDataSource(master, null, properties);
        RwContext.markRead();
        assertThat(ds.determineCurrentLookupKey()).isEqualTo(RwKey.MASTER);
        assertThat(ds.slaveAvailable()).isFalse();
    }

    @Test
    @DisplayName("从库不可用 → 503 A0110，不降级到主库（F-46 规则 3）")
    void slaveDownDoesNotFallback() throws SQLException {
        properties.setEnabled(true);
        RwRoutingDataSource ds = routing();
        RwContext.markRead();
        when(slave.getConnection()).thenThrow(new SQLException("slave down"));

        assertThatThrownBy(ds::getConnection)
                .isInstanceOf(DependencyUnavailableException.class)
                .extracting(e -> ((DependencyUnavailableException) e).getErrorCode())
                .isEqualTo(ErrorCode.DEPENDENCY_UNAVAILABLE);
    }

    @Test
    @DisplayName("写请求在从库宕机时不受影响（AC-29-4）")
    void writeUnaffectedWhenSlaveDown() throws SQLException {
        properties.setEnabled(true);
        RwRoutingDataSource ds = routing();
        RwContext.markWrite();
        Connection connection = mock(Connection.class);
        when(master.getConnection()).thenReturn(connection);
        when(slave.getConnection()).thenThrow(new SQLException("slave down"));

        assertThat(ds.getConnection()).isSameAs(connection);
    }
}
