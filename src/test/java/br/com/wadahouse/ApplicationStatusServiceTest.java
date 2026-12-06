package br.com.wadahouse;

import br.com.wadahouse.model.Permission;
import br.com.wadahouse.service.*;
import java.time.Instant;
import java.util.Properties;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.info.BuildProperties;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.jdbc.core.JdbcTemplate;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class ApplicationStatusServiceTest {
    final JdbcTemplate jdbc=mock(JdbcTemplate.class);
    final BiometricAttendanceMonitor monitor=mock(BiometricAttendanceMonitor.class);
    final AuthorizationService auth=mock(AuthorizationService.class);
    @SuppressWarnings("unchecked") final ObjectProvider<BuildProperties> build=mock(ObjectProvider.class);
    final ApplicationStatusService service=new ApplicationStatusService(jdbc,monitor,auth,build);

    @Test void restrictedUserGetsNoDeviceTelemetry() {
        when(jdbc.queryForObject("SELECT 1",Integer.class)).thenReturn(1);
        var status=service.load();
        assertThat(status.database()).contains("Sistema disponível");
        assertThat(status.reader()).contains("acesso restrito");
        assertThat(status.monitor()).contains("acesso restrito");
        verifyNoInteractions(monitor);
    }
    @Test void showsPassiveMonitorStateAndBuildVersion() {
        when(jdbc.queryForObject("SELECT 1",Integer.class)).thenReturn(1);
        when(auth.can(Permission.MANAGE_BIOMETRICS)).thenReturn(true);
        when(auth.can(Permission.RECORD_ATTENDANCE)).thenReturn(true);
        when(monitor.enabled()).thenReturn(true);
        when(monitor.snapshot()).thenReturn(new BiometricAttendanceMonitor.Snapshot(
                BiometricAttendanceMonitor.State.WAITING,null,null,"Aguardando",Instant.EPOCH));
        var properties=new Properties();properties.setProperty("version","1.2.3-test");
        when(build.getIfAvailable()).thenReturn(new BuildProperties(properties));
        var status=service.load();
        assertThat(status.reader()).contains("aguardando digital");
        assertThat(status.monitor()).contains("identificação ativa");
        assertThat(status.version()).isEqualTo("WadaHouse");assertThat(service.version()).isEqualTo("1.2.3-test");
        verify(monitor).enabled();verify(monitor).snapshot();verifyNoMoreInteractions(monitor);
    }
    @Test void databaseFailureDoesNotExposeSqlOrReportAvailability() {
        when(jdbc.queryForObject("SELECT 1",Integer.class)).thenThrow(new DataAccessResourceFailureException("SEGREDO_SQL"));
        assertThat(service.load().database()).contains("indisponível").doesNotContain("SEGREDO_SQL");
    }
}
