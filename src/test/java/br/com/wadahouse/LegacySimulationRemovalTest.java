package br.com.wadahouse;

import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.jdbc.core.JdbcTemplate;
import static org.assertj.core.api.Assertions.*;

class LegacySimulationRemovalTest {
    @TempDir Path directory;

    @Test void doesNotCreateLegacyTablesAndKeepsRealBiometricInfrastructure() {
        try(var context=TestSupport.start(directory)) {
            var jdbc=context.getBean(JdbcTemplate.class);
            assertThat(jdbc.queryForList("SELECT name FROM sqlite_master WHERE type='table'",String.class))
                    .contains("student_biometrics","biometric_operation","biometric_deletion","training_class")
                    .doesNotContain("simulated_biometric","access_attempt","lesson","attendance");
            assertThat(context.containsBean("biometricSimulationService")).isFalse();
            assertThat(context.containsBean("biometricAccessView")).isFalse();
            assertThat(context.containsBean("simulatedBiometricDevice")).isFalse();
            assertThat(context.containsBean("studentBiometricService")).isTrue();
            assertThat(context.getBean(br.com.wadahouse.service.StudentBiometricService.class).enabled()).isFalse();
        }
    }

    @Test void preservesLegacyDataAcrossStartupWithoutUsingItForRealFrequency() {
        try(var context=TestSupport.start(directory)) {
            var jdbc=context.getBean(JdbcTemplate.class);
            jdbc.execute("CREATE TABLE simulated_biometric(student_id INTEGER PRIMARY KEY,simulation_reference TEXT,enrolled_at TEXT)");
            jdbc.execute("CREATE TABLE access_attempt(id INTEGER PRIMARY KEY,student_name TEXT,mode TEXT)");
            jdbc.update("INSERT INTO simulated_biometric VALUES(1,'simulation:legacy','2026-01-01')");
            jdbc.update("INSERT INTO access_attempt VALUES(1,'Aluno legado','SIMULATION')");
        }
        try(var context=TestSupport.start(directory)) {
            var jdbc=context.getBean(JdbcTemplate.class);
            assertThat(jdbc.queryForObject("SELECT simulation_reference FROM simulated_biometric",String.class)).isEqualTo("simulation:legacy");
            assertThat(jdbc.queryForObject("SELECT mode FROM access_attempt",String.class)).isEqualTo("SIMULATION");
            assertThat(jdbc.queryForList("SELECT name FROM sqlite_master WHERE type='table'",String.class)).doesNotContain("lesson","attendance");
        }
    }
}
