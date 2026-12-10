package br.com.wadahouse.service;

import br.com.wadahouse.repository.AttendanceAutomationRepository;
import java.time.*;
import java.util.UUID;
import org.springframework.stereotype.Service;

/** Only completed, successful native capture cycles prove availability. No error-free inference.
 * Unfinished captures, gaps, restarts, pauses and database failures provide no coverage. */
@Service
public class OperationalAvailability {
    private final AttendanceAutomationRepository repository;
    private final AcademicTime time;
    private final String boot=UUID.randomUUID().toString();
    private Instant continuousFrom, lastConfirmed;
    private volatile boolean telemetryBroken,temporalInconsistent;
    public boolean hasTemporalInconsistency(){return temporalInconsistent;}
    private final java.util.concurrent.atomic.AtomicLong continuity=new java.util.concurrent.atomic.AtomicLong();
    private long observedContinuity;
    private final java.util.List<Instant> faults=new java.util.concurrent.CopyOnWriteArrayList<>();
    public OperationalAvailability(AttendanceAutomationRepository repository,AcademicTime time){this.repository=repository;this.time=time;}
    public synchronized void confirmed(Instant from,Instant through){
        long version=continuity.get();
        if(version!=observedContinuity){continuousFrom=null;lastConfirmed=null;observedContinuity=version;}
        if(through.isBefore(from)) { telemetryBroken=true;temporalInconsistent=true;interrupted("Relógio retrocedeu"); return; }
        // SDK identification is bounded; a stalled native call cannot prove an arbitrary outage-free period.
        if(Duration.between(from,through).compareTo(Duration.ofSeconds(35))>0){interrupted("Captura excedeu o prazo verificável");return;}
        if(lastConfirmed!=null && from.isBefore(lastConfirmed)){telemetryBroken=true;temporalInconsistent=true;interrupted("Relógio retrocedeu entre capturas");return;}
        if(lastConfirmed==null || from.isBefore(lastConfirmed) || Duration.between(lastConfirmed,from).compareTo(Duration.ofSeconds(2))>0)continuousFrom=from;
        try{repository.availability(boot,continuousFrom,through,true,"Ciclos nativos confirmados; intervalo entre ciclos até 2 segundos");}
        catch(RuntimeException failure){telemetryBroken=true;continuousFrom=null;lastConfirmed=null;throw failure;}
        repository.resolve("reader");
        lastConfirmed=through;
        if(version!=continuity.get()){continuousFrom=null;lastConfirmed=null;}
    }
    public void invalidate(){continuity.incrementAndGet();faults.add(time.now());}
    public void interrupted(String reason){
        Instant now=time.now();invalidate();
        try{repository.availability(boot,now,now,false,reason);repository.notice("reader",null,"Monitoramento interrompido: "+reason,now);}
        catch(RuntimeException failure){telemetryBroken=true;org.slf4j.LoggerFactory.getLogger(getClass()).warn("Falha na telemetria; encerramento automático bloqueado nesta execução.");}
    }
    public boolean covers(CollectionWindow window){
        // A fault inside a window vetoes even an overlapping healthy interval.
        if(telemetryBroken || faults.stream().anyMatch(window::contains))return false;
        var intervals=repository.intervals(boot);
        if(intervals.stream().anyMatch(i->!i.healthy() && window.contains(i.from())))return false;
        return intervals.stream().anyMatch(i->i.healthy() && !i.from().isAfter(window.from()) && !i.through().isBefore(window.through()));
    }
}
