package br.com.wadahouse.config;

import java.sql.Connection;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class SnapshotDataSourceTest {
    @Test void openConnectionRetainsSnapshotBoundaryUntilCloseAndPreservesIdentity()throws Exception {
        var raw=mock(javax.sql.DataSource.class);var nativeConnection=mock(Connection.class);when(raw.getConnection()).thenReturn(nativeConnection);
        var source=new SnapshotDataSource(raw);var connection=source.getConnection();assertThat(connection.equals(connection)).isTrue();assertThat(connection.hashCode()).isEqualTo(connection.hashCode());
        var entered=new CountDownLatch(1);var executor=Executors.newSingleThreadExecutor();
        try{
            var snapshot=executor.submit(()->{entered.countDown();try(var freeze=StorageGate.snapshot()){return true;}});
            assertThat(entered.await(2,TimeUnit.SECONDS)).isTrue();Thread.sleep(50);assertThat(snapshot.isDone()).isFalse();
            connection.close();connection.close();assertThat(snapshot.get(3,TimeUnit.SECONDS)).isTrue();verify(nativeConnection,times(1)).close();
        }finally{connection.close();executor.shutdownNow();}
    }
    @Test void failedOpenDoesNotLeaveAReadLease()throws Exception {
        var raw=mock(javax.sql.DataSource.class);when(raw.getConnection()).thenThrow(new java.sql.SQLException("fixture"));var source=new SnapshotDataSource(raw);
        assertThatThrownBy(source::getConnection).isInstanceOf(java.sql.SQLException.class);
        var executor=Executors.newSingleThreadExecutor();try{assertThat(executor.submit(()->{try(var lease=StorageGate.snapshot()){return true;}}).get(2,TimeUnit.SECONDS)).isTrue();}finally{executor.shutdownNow();}
    }
}
