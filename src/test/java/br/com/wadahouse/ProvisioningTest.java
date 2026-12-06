package br.com.wadahouse;

import br.com.wadahouse.config.SpringConfiguration;
import br.com.wadahouse.model.Role;
import br.com.wadahouse.repository.UserRepository;
import br.com.wadahouse.service.*;
import java.nio.file.Path;
import java.sql.DriverManager;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import static org.assertj.core.api.Assertions.*;

class ProvisioningTest {
    @TempDir Path directory;

    @Test void provisionsOnceAndNeverRecreatesDeletedAccountOrReadsNewCredentials() {
        try (var context = TestSupport.startBoot(directory)) {
            var auth = context.getBean(AuthenticationService.class);
            assertThat(auth.login("jucie", TestSupport.PASSWORD).role()).isEqualTo(Role.DEVELOPER);
            assertThat(context.getBean(SessionService.class).requireUser().passwordChangeRequired()).isTrue();
            assertThat(context.getBean(AuthorizationService.class).can(br.com.wadahouse.model.Permission.READ_STUDENTS)).isFalse();
            context.getBean(JdbcTemplate.class).update("DELETE FROM app_user");
        }
        try (var context = withoutBootstrap()) {
            assertThat(context.getBean(JdbcTemplate.class).queryForObject("SELECT count(*) FROM app_user", Integer.class)).isZero();
            assertThat(context.getBean(JdbcTemplate.class).queryForObject("SELECT value FROM app_setting WHERE key = 'developer_provisioned'", String.class))
                    .isEqualTo("true");
        }
    }

    @Test void missingConfigurationRollsBackMarkerAndAllowsLaterProvisioning() throws Exception {
        assertThatThrownBy(this::withoutBootstrap).isInstanceOf(IllegalStateException.class);
        try (var connection = DriverManager.getConnection("jdbc:sqlite:" + directory.resolve("wadahouse.db"));
             var statement = connection.createStatement();
             var result = statement.executeQuery("SELECT count(*) FROM app_setting")) {
            assertThat(result.next()).isTrue();
            assertThat(result.getInt(1)).isZero();
        }
        try (var context = TestSupport.startBoot(directory)) {
            assertThat(context.getBean(UserRepository.class).find("jucie")).isPresent();
        }
    }

    @Test void migratesLegacySchemaWithoutLosingHashOrPromotingExistingAccount() throws Exception {
        String originalHash = TestSupport.HASH;
        try (var connection = DriverManager.getConnection("jdbc:sqlite:" + directory.resolve("wadahouse.db"));
             var statement = connection.createStatement()) {
            statement.execute("""
                    CREATE TABLE app_user (id INTEGER PRIMARY KEY, username TEXT NOT NULL UNIQUE,
                        name TEXT NOT NULL, password_hash TEXT NOT NULL, must_change_password INTEGER NOT NULL DEFAULT 1,
                        email TEXT NOT NULL, phone TEXT NOT NULL, address TEXT NOT NULL,
                        birth_date TEXT NOT NULL, belt TEXT NOT NULL, degrees INTEGER NOT NULL,
                        weight_kg REAL NOT NULL, emergency_contact TEXT NOT NULL,
                        failed_attempts INTEGER NOT NULL DEFAULT 0, locked_until INTEGER NOT NULL DEFAULT 0)
                    """);
            try (var insert = connection.prepareStatement("INSERT INTO app_user VALUES (1, 'legacy', 'Legado', ?, 0, '', '', '', '', '', 0, 0, '', 0, 0)")) {
                insert.setString(1, originalHash);
                insert.executeUpdate();
            }
        }
        try (var context = TestSupport.startBoot(directory)) {
            var users = context.getBean(UserRepository.class);
            var legacy = users.find("legacy").orElseThrow();
            assertThat(legacy.role()).isEqualTo(Role.STUDENT);
            assertThat(legacy.active()).isTrue();
            assertThat(legacy.studentId()).isNull();
            assertThat(users.passwordHash(legacy.id())).isEqualTo(originalHash);
            assertThat(context.getBean(AuthenticationService.class).login("legacy", TestSupport.PASSWORD).role()).isEqualTo(Role.STUDENT);
        }
        try (var context = withoutBootstrap()) {
            assertThat(context.getBean(JdbcTemplate.class).queryForObject("SELECT count(*) FROM app_user", Integer.class)).isEqualTo(2);
        }
    }

    @Test void rejectsInvalidBootstrapHashWithoutPersistingPlaintext() {
        assertThatThrownBy(() -> new SpringApplicationBuilder(SpringConfiguration.class).web(WebApplicationType.NONE)
                .run("--wadahouse.automation.enabled=false", "--wadahouse.biometric.enabled=false", "--wadahouse.data-dir=" + directory, "--wadahouse.bootstrap.username=developer-test",
                        "--wadahouse.bootstrap.password-hash=invalid"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test void existingAccountsCanLoginAndChangePasswordWhileDeveloperSetupIsPending() {
        try (var context = TestSupport.startBoot(directory)) {
            var jdbc = context.getBean(JdbcTemplate.class);
            jdbc.update("DELETE FROM app_setting WHERE key = 'developer_provisioned'");
            jdbc.update("UPDATE app_user SET role = 'STUDENT', must_change_password = 1 WHERE username = 'jucie'");
        }
        try (var context = withoutBootstrap()) {
            var auth = context.getBean(AuthenticationService.class);
            assertThat(auth.login("jucie", TestSupport.PASSWORD).role()).isEqualTo(Role.STUDENT);
            auth.changePassword(TestSupport.PASSWORD, "Outra frase de teste 73!", "Outra frase de teste 73!");
            auth.logout();
            assertThat(auth.login("jucie", "Outra frase de teste 73!").passwordChangeRequired()).isFalse();
            assertThat(context.getBean(AuthorizationService.class).can(br.com.wadahouse.model.Permission.WRITE_STUDENTS)).isFalse();
            assertThat(context.getBean(UserRepository.class).isDeveloperProvisioned()).isFalse();
        }
        // O retorno antecipado não pode impedir provisionamento configurado posteriormente.
        try (var context = new SpringApplicationBuilder(SpringConfiguration.class).web(WebApplicationType.NONE)
                .run("--wadahouse.automation.enabled=false", "--wadahouse.biometric.enabled=false", "--wadahouse.data-dir=" + directory, "--wadahouse.bootstrap.username=new-developer",
                        "--wadahouse.bootstrap.password-hash=" + TestSupport.HASH)) {
            var users = context.getBean(UserRepository.class);
            assertThat(users.find("new-developer").orElseThrow().role()).isEqualTo(Role.DEVELOPER);
            assertThat(users.find("jucie").orElseThrow().role()).isEqualTo(Role.STUDENT);
            assertThat(users.isDeveloperProvisioned()).isTrue();
        }
    }

    private ConfigurableApplicationContext withoutBootstrap() {
        return new SpringApplicationBuilder(SpringConfiguration.class).web(WebApplicationType.NONE)
                .run("--wadahouse.automation.enabled=false", "--wadahouse.biometric.enabled=false", "--wadahouse.data-dir=" + directory, "--wadahouse.bootstrap.username=", "--wadahouse.bootstrap.password-hash=");
    }
}
