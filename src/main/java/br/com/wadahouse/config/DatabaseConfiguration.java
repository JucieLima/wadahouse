package br.com.wadahouse.config;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import javax.sql.DataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.sqlite.SQLiteConfig;
import org.sqlite.SQLiteDataSource;

@Configuration(proxyBeanMethods = false)
public class DatabaseConfiguration {
    @Bean
    public br.com.wadahouse.service.biometric.BiometricKeyFiles biometricKeyFiles(Path dataDirectory,
            @Value("${wadahouse.biometric.default-key-file:}") String defaultKey) {
        return new br.com.wadahouse.service.biometric.BiometricKeyFiles(dataDirectory,
                defaultKey.isBlank()?br.com.wadahouse.service.biometric.BiometricKeyFiles.defaultPath():Path.of(defaultKey),
                ()->System.getProperty("wadahouse.biometric.key-file",System.getenv("WADAHOUSE_BIOMETRIC_KEY_FILE")));
    }
    private static final Logger LOG = LoggerFactory.getLogger(DatabaseConfiguration.class);

    @Bean
    public Path dataDirectory(@Value("${wadahouse.data-dir:}") String configuredDirectory) throws IOException {
        Path directory = DataDirectory.resolve(configuredDirectory);
        Files.createDirectories(directory);
        return directory;
    }

    @Bean
    public DataSource dataSource(Path dataDirectory) throws SQLException {
        SQLiteConfig config = new SQLiteConfig();
        config.enforceForeignKeys(true);
        config.setBusyTimeout(5000);
        SQLiteDataSource source = new SQLiteDataSource(config);
        Path database = dataDirectory.resolve("wadahouse.db");
        source.setUrl("jdbc:sqlite:" + database);
        // Abre/cria o arquivo e valida o armazenamento durante a inicialização.
        try (var connection = source.getConnection(); var statement = connection.createStatement()) {
            statement.execute("PRAGMA journal_mode=WAL");
        }
        LOG.info("SQLite inicializado em {}", database);
        return source;
    }
}
