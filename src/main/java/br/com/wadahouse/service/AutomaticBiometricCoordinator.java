package br.com.wadahouse.service;

import br.com.wadahouse.model.Permission;
import br.com.wadahouse.repository.AttendanceAutomationRepository;
import jakarta.annotation.PostConstruct;
import java.util.Objects;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/** Reuses the single monitor and its native gate. Never starts a second capture worker.
 * Retries disconnected/error states at a bounded interval; a deliberate pause remains paused. */
@Service
public class AutomaticBiometricCoordinator {
    private static final Logger log=LoggerFactory.getLogger(AutomaticBiometricCoordinator.class);
    private final BiometricAttendanceMonitor monitor;
    private final AuthorizationService auth;
    private final AttendanceAutomationRepository repository;
    private final AcademicTime time;
    private volatile String lastFailure;
    public AutomaticBiometricCoordinator(BiometricAttendanceMonitor monitor,AuthorizationService auth,
            AttendanceAutomationRepository repository,AcademicTime time){this.monitor=monitor;this.auth=auth;this.repository=repository;this.time=time;}
    /** Startup evidence for the physical validation: the effective switch, without exposing device data. */
    @PostConstruct void configuration(){
        log.info("Biometria automática: habilitada={}. Nova tentativa de conexão a cada 10 s enquanto o leitor estiver indisponível.",monitor.enabled());
    }
    public void tick(){
        if(!monitor.enabled())return;
        if(monitor.running())return;
        // A legitimate reservation for enrollment or maintenance is not a disconnected reader.
        if(monitor.exclusiveHold())return;
        if(monitor.automaticSuppressed())return;
        try{
            monitor.startAutomatic();repository.resolve("reader");
            if(lastFailure!=null){lastFailure=null;log.info("Leitor biométrico reconectado; monitoramento automático ativo.");}
        }catch(RuntimeException failure){
            repository.notice("reader",null,"Leitor indisponível. Confira USB, driver, porta COM e configuração do SDK. Nova tentativa automática em até 10 segundos.",time.now());
            // One line per distinct cause: a reader left unplugged must not flood the log every ten seconds.
            String detail=failure.getMessage();
            if(!Objects.equals(detail,lastFailure)){lastFailure=detail;log.warn("Leitor biométrico indisponível; nova tentativa automática em até 10 s: {}",detail);}
            else log.debug("Leitor biométrico continua indisponível: {}",detail);
        }
    }
}
