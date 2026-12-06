package br.com.wadahouse;

import br.com.wadahouse.config.SpringConfiguration;
import java.nio.file.Path;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.web.context.WebServerApplicationContext;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import static org.assertj.core.api.Assertions.assertThat;

class ApplicationStartupTest {
    @TempDir Path directory;

    @Test
    void startsWithoutWebServerAndPersistsSqliteAcrossContexts() {
        Path data = directory.resolve("dados persistentes");
        try (var context = start(data)) {
            assertThat(context).isNotInstanceOf(WebServerApplicationContext.class);
            JdbcTemplate jdbc = context.getBean(JdbcTemplate.class);
            assertThat(jdbc.queryForObject("PRAGMA foreign_keys", Integer.class)).isEqualTo(1);
            assertThat(jdbc.queryForObject("PRAGMA busy_timeout", Integer.class)).isEqualTo(5000);
            assertThat(jdbc.queryForObject("PRAGMA journal_mode", String.class)).isEqualToIgnoringCase("wal");
            jdbc.execute("CREATE TABLE startup_probe (value TEXT NOT NULL)");
            jdbc.update("INSERT INTO startup_probe VALUES (?)", "persistido");
            assertThat(data.resolve("wadahouse.db")).isRegularFile();
        }
        try (var context = start(data)) {
            JdbcTemplate jdbc = new JdbcTemplate(context.getBean(DataSource.class));
            assertThat(jdbc.queryForObject("SELECT value FROM startup_probe", String.class)).isEqualTo("persistido");
        }
    }

    private ConfigurableApplicationContext start(Path data) {
        return TestSupport.startBoot(data);
    }
}
