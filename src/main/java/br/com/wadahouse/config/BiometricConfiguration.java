package br.com.wadahouse.config;

import br.com.wadahouse.service.biometric.BiometricReader;
import br.com.wadahouse.service.biometric.controlid.BuzzerMode;
import br.com.wadahouse.service.biometric.controlid.ControlIdBiometricReader;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@Configuration(proxyBeanMethods = false)
public class BiometricConfiguration {
    private static final Logger log=LoggerFactory.getLogger(BiometricConfiguration.class);
    @Bean(destroyMethod = "close")
    @ConditionalOnProperty(name = "wadahouse.biometric.enabled", havingValue = "true")
    BiometricReader biometricReader(StoragePaths paths,@Value("${wadahouse.biometric.serial-port:COM5}") String port,@Value("${wadahouse.biometric.buzzer-enabled:false}") boolean buzzerEnabled,
            @Value("${wadahouse.biometric.buzzer-mode:PASSIVE}") BuzzerMode buzzerMode) {
        // The application coordinator connects automatically only when real biometrics is configured.
        log.info("Leitor biométrico habilitado na configuração: porta serial {}",port);
        try{return new ControlIdBiometricReader(port,buzzerEnabled,buzzerMode);}
        catch(LinkageError failure){
            log.error("SDK biométrico ausente ou incompatível; administração disponível. Execute Diagnose-Biometrics.ps1.",failure);
            return new br.com.wadahouse.service.biometric.UnavailableBiometricReader();
        }
    }
}
