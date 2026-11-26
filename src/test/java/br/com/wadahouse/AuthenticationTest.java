package br.com.wadahouse;

import br.com.wadahouse.config.SpringConfiguration;
import br.com.wadahouse.service.AuthenticationService;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import static org.assertj.core.api.Assertions.*;

class AuthenticationTest {
    @TempDir Path directory;

    @Test
    void protectsPasswordRequiresChangeAndPreservesItAfterRestart() {
        String replacement = "abc123";
        String hash;
        try (var context = start()) {
            var auth = context.getBean(AuthenticationService.class);
            var jdbc = context.getBean(JdbcTemplate.class);
            assertThatThrownBy(auth::requireUser).isInstanceOf(IllegalStateException.class);
            assertThatThrownBy(() -> auth.login("jucie' OR 1=1 --", TestSupport.PASSWORD))
                    .isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> auth.login("jucie", "errada"))
                    .isInstanceOf(IllegalArgumentException.class);
            var user = auth.login("JUCIE", TestSupport.PASSWORD);
            assertThat(user.name()).isEqualTo("Juciê Lima");
            assertThat(user.passwordChangeRequired()).isTrue();
            assertThat(user.role()).isEqualTo(br.com.wadahouse.model.Role.DEVELOPER);
            assertThatThrownBy(auth::requireDashboardAccess).isInstanceOf(SecurityException.class);
            assertThatThrownBy(() -> auth.changePassword("errada", replacement, replacement))
                    .isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> auth.changePassword(TestSupport.PASSWORD, "curta", "curta"))
                    .isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> auth.changePassword(TestSupport.PASSWORD, "á".repeat(40), "á".repeat(40)))
                    .isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> auth.changePassword(TestSupport.PASSWORD, replacement, "diferente"))
                    .isInstanceOf(IllegalArgumentException.class);
            auth.changePassword(TestSupport.PASSWORD, replacement, replacement);
            auth.requireDashboardAccess();
            hash = jdbc.queryForObject("SELECT password_hash FROM app_user WHERE username = 'jucie'", String.class);
            assertThat(hash).startsWith("$2a$12$").doesNotContain(replacement).isNotEqualTo(TestSupport.PASSWORD);
            assertThat(new BCryptPasswordEncoder().matches(replacement, hash)).isTrue();
            auth.logout();
            assertThatThrownBy(auth::requireDashboardAccess).isInstanceOf(IllegalStateException.class);
        }
        try (var context = start()) {
            var auth = context.getBean(AuthenticationService.class);
            assertThatThrownBy(() -> auth.login("jucie", TestSupport.PASSWORD)).isInstanceOf(IllegalArgumentException.class);
            assertThat(auth.login("jucie", replacement).passwordChangeRequired()).isFalse();
            assertThat(context.getBean(JdbcTemplate.class).queryForObject(
                    "SELECT password_hash FROM app_user WHERE username = 'jucie'", String.class)).isEqualTo(hash);
        }
    }

    @Test
    void locksAccountAfterFiveFailuresAcrossRestart() {
        try (var context = start()) {
            var auth = context.getBean(AuthenticationService.class);
            for (int i = 0; i < 5; i++) {
                assertThatThrownBy(() -> auth.login("jucie", "incorreta")).isInstanceOf(IllegalArgumentException.class);
            }
        }
        try (var context = start()) {
            var auth = context.getBean(AuthenticationService.class);
            assertThatThrownBy(() -> auth.login("jucie", TestSupport.PASSWORD)).isInstanceOf(IllegalArgumentException.class);
            context.getBean(JdbcTemplate.class).update("UPDATE app_user SET locked_until = 0");
            assertThat(auth.login("jucie", TestSupport.PASSWORD).name()).isEqualTo("Juciê Lima");
        }
    }

    private ConfigurableApplicationContext start() {
        return TestSupport.start(directory);
    }
}
