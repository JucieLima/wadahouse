package br.com.wadahouse.config;

import java.nio.file.*;
import java.util.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.SpringApplication;
import org.springframework.core.env.*;
import static org.assertj.core.api.Assertions.*;

class BiometricPreferencesEnvironmentTest {
    @TempDir Path directory;
    StandardEnvironment env;
    @BeforeEach void setup()throws Exception {
        env=new StandardEnvironment();env.getPropertySources().replace("systemProperties",new MapPropertySource("systemProperties",Map.of()));env.getPropertySources().replace("systemEnvironment",new MapPropertySource("systemEnvironment",Map.of()));env.setActiveProfiles("production");
        env.getPropertySources().addFirst(new MapPropertySource("storage",Map.of("wadahouse.data-dir",directory.toString())));Files.createDirectory(directory.resolve("config"));
    }
    @AfterEach void clear(){System.clearProperty("wadahouse.biometric.preferences.problem");}
    void load(){new BiometricPreferencesEnvironment().postProcessEnvironment(env,new SpringApplication());}
    void saved(String body)throws Exception{Files.writeString(directory.resolve("config/biometric-device.properties"),body);}
    @Test void persistedConfigurationIsEffectiveAtNextStartup()throws Exception {saved("enabled=true\nport=COM7\n");load();assertThat(env.getProperty("wadahouse.biometric.enabled")).isEqualTo("true");assertThat(env.getProperty("wadahouse.biometric.serial-port")).isEqualTo("COM7");}
    @Test void supportArgumentsHavePriority()throws Exception {saved("enabled=true\nport=COM7\n");env.getPropertySources().addFirst(new SimpleCommandLinePropertySource("--wadahouse.biometric.enabled=false","--wadahouse.biometric.serial-port=COM3"));load();assertThat(env.getProperty("wadahouse.biometric.enabled")).isEqualTo("false");assertThat(env.getProperty("wadahouse.biometric.serial-port")).isEqualTo("COM3");}
    @Test void invalidConfigurationFailsClosedWithoutBreakingAdministration()throws Exception {saved("enabled=unknown\nport=malformed\n");load();assertThat(env.getProperty("wadahouse.biometric.enabled")).isEqualTo("false");assertThat(System.getProperty("wadahouse.biometric.preferences.problem")).contains("inválida");}
}
