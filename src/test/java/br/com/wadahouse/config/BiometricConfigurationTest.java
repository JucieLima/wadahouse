package br.com.wadahouse.config;

import br.com.wadahouse.service.biometric.BiometricReader;
import java.io.IOException;
import java.util.Properties;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import static org.assertj.core.api.Assertions.assertThat;

class BiometricConfigurationTest {
    private final ApplicationContextRunner context = new ApplicationContextRunner()
            .withUserConfiguration(BiometricConfiguration.class);

    @Test void absentPropertyDoesNotCreateTheReader() {
        context.run(c -> assertThat(c).doesNotHaveBean(BiometricReader.class));
    }

    @Test void enablingBeanDoesNotConnectOrRequireHardware() {
        context.withPropertyValues("wadahouse.biometric.enabled=true", "wadahouse.biometric.serial-port=COM6")
                .run(c -> {
                    assertThat(c).hasSingleBean(BiometricReader.class);
                    assertThat(c.getBean(BiometricReader.class)).extracting("buzzerMode")
                        .isEqualTo(br.com.wadahouse.service.biometric.controlid.BuzzerMode.PASSIVE);
                });
    }

    @Test void managedModeIsExplicitlySelectable(){
        context.withPropertyValues("wadahouse.biometric.enabled=true","wadahouse.biometric.buzzer-mode=MANAGED")
            .run(c -> assertThat(c.getBean(BiometricReader.class)).extracting("buzzerMode")
                .isEqualTo(br.com.wadahouse.service.biometric.controlid.BuzzerMode.MANAGED));
    }

    @Test void invalidModeFailsConfigurationRatherThanEnablingWrites(){
        context.withPropertyValues("wadahouse.biometric.enabled=true","wadahouse.biometric.buzzer-mode=INVALID")
            .run(c -> assertThat(c).hasFailed());
    }

    /** Regression for the phase 4.4.2 root cause: the shipped default must enable the real reader. */
    @Test void shippedConfigurationEnablesTheReaderByDefault() throws IOException {
        var properties = new Properties();
        try (var stream = getClass().getResourceAsStream("/application.properties")) {
            assertThat(stream).isNotNull();
            properties.load(stream);
        }
        assertThat(properties.getProperty("wadahouse.biometric.enabled")).contains("WADAHOUSE_BIOMETRIC_ENABLED:true");
        assertThat(properties.getProperty("wadahouse.biometric.serial-port")).contains("WADAHOUSE_BIOMETRIC_PORT:COM5");
        assertThat(properties.getProperty("wadahouse.biometric.buzzer-mode")).contains("WADAHOUSE_BIOMETRIC_BUZZER_MODE:PASSIVE");
    }
}
