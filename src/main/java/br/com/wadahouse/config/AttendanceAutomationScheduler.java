package br.com.wadahouse.config;

import br.com.wadahouse.service.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.*;
import org.springframework.stereotype.Component;

@Component
@EnableScheduling
@ConditionalOnProperty(name="wadahouse.automation.enabled",havingValue="true",matchIfMissing=true)
public class AttendanceAutomationScheduler {
    private final SessionAutomationService lifecycle;
    private final AutomaticBiometricCoordinator biometric;
    private volatile boolean ready;
    public AttendanceAutomationScheduler(SessionAutomationService lifecycle,AutomaticBiometricCoordinator biometric){this.lifecycle=lifecycle;this.biometric=biometric;}
    @org.springframework.context.annotation.Bean public org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler taskScheduler(){
        var scheduler=new org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler();scheduler.setPoolSize(2);scheduler.setThreadNamePrefix("attendance-automation-");scheduler.setDaemon(true);return scheduler;
    }
    @EventListener(ApplicationReadyEvent.class) public void ready(){lifecycle.reconcile();ready=true;}
    @Scheduled(fixedDelay=1000) public void tick(){if(ready)lifecycle.tick();}
    @Scheduled(fixedDelay=10000) public void reader(){if(ready)biometric.tick();}
}
