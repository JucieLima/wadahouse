package br.com.wadahouse.config;

import java.nio.file.*;
import java.util.*;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.env.EnvironmentPostProcessor;
import org.springframework.core.Ordered;
import org.springframework.core.env.*;

/** CLI > JVM/system environment > saved preferences > application defaults. No database access. */
public final class BiometricPreferencesEnvironment implements EnvironmentPostProcessor,Ordered {
    @Override public int getOrder(){return Ordered.HIGHEST_PRECEDENCE+30;}
    @Override public void postProcessEnvironment(ConfigurableEnvironment environment,SpringApplication app){
        boolean production=environment.matchesProfiles("production");String override=environment.getProperty("wadahouse.data-dir","");
        Path root=production?(override.isBlank()?Path.of(System.getenv().getOrDefault("ProgramData","C:\\ProgramData"),"WadaHouse"):Path.of(override)):DataDirectory.resolve(override);
        Path file=(production?root.resolve("config"):root).resolve("biometric-device.properties");if(!Files.isRegularFile(file))return;
        var p=new Properties();var values=new HashMap<String,Object>();
        try(var in=Files.newInputStream(file)){
            p.load(in);String enabled=p.getProperty("enabled","false"),port=p.getProperty("port","COM3");
            if(!Set.of("true","false").contains(enabled)||!port.matches("COM[0-9]+"))throw new IllegalArgumentException();
            values.put("wadahouse.biometric.enabled",enabled);values.put("wadahouse.biometric.serial-port",port);
        }catch(Exception e){values.put("wadahouse.biometric.enabled","false");System.setProperty("wadahouse.biometric.preferences.problem","Configuração biométrica inválida. Reconfigure em Dispositivos biométricos; administração disponível.");}
        environment.getPropertySources().addAfter(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME,new MapPropertySource("savedBiometricPreferences",values));
    }
}
