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
    private Instant continuousFrom, lastConfirmed, lastReleased;
    private volatile Instant processingFrom;
    public void captureStarted(Instant from){processingFrom=from;}
    public void captureFinished(){processingFrom=null;}
    public boolean awaiting(CollectionWindow window){var from=processingFrom;return from!=null && !from.isAfter(window.through());}
    private volatile boolean telemetryBroken,temporalInconsistent;
    public boolean hasTemporalInconsistency(){return temporalInconsistent;}
    private final java.util.concurrent.atomic.AtomicLong continuity=new java.util.concurrent.atomic.AtomicLong();
    private long observedContinuity;
    private final java.util.List<Instant> faults=new java.util.concurrent.CopyOnWriteArrayList<>();
    public OperationalAvailability(AttendanceAutomationRepository repository,AcademicTime time){this.repository=repository;this.time=time;}
    public void confirmed(Instant from,Instant through){confirmed(from,from,through,through);}
    /** Positive pre/post queries bracket a native cycle; academic processing is not native capture time. */
    public synchronized void confirmed(Instant from,Instant nativeFrom,Instant nativeThrough,Instant through){
        long version=continuity.get();
        if(version!=observedContinuity){continuousFrom=null;lastConfirmed=null;observedContinuity=version;}
        if(nativeFrom.isBefore(from) || nativeThrough.isBefore(nativeFrom) || through.isBefore(nativeThrough)) { telemetryBroken=true;temporalInconsistent=true;interrupted("Relógio retrocedeu"); return; }
        // SDK identification is bounded; a stalled native call cannot prove an arbitrary outage-free period.
        if(Duration.between(nativeFrom,nativeThrough).compareTo(Duration.ofSeconds(35))>0
                || Duration.between(from,nativeFrom).compareTo(Duration.ofSeconds(5))>0
                || Duration.between(nativeThrough,through).compareTo(Duration.ofSeconds(5))>0){interrupted("Captura ou verificação excedeu o prazo verificável");return;}
        if(lastConfirmed!=null && from.isBefore(lastConfirmed)){telemetryBroken=true;temporalInconsistent=true;interrupted("Relógio retrocedeu entre capturas");return;}
        if(lastConfirmed==null || from.isBefore(lastConfirmed) || Duration.between(lastReleased,from).compareTo(Duration.ofSeconds(2))>0)continuousFrom=from;
        long persistenceStarted=time.monotonicNanos();
        try{repository.availability(boot,continuousFrom,through,true,"Ciclos nativos confirmados; intervalo ocioso entre ciclos até 2 segundos");repository.resolve("reader");}
        catch(RuntimeException failure){telemetryBroken=true;continuousFrom=null;lastConfirmed=null;throw failure;}
        long persistenceNanos=time.monotonicNanos()-persistenceStarted;
        if(persistenceNanos<0 || persistenceNanos>Duration.ofSeconds(5).toNanos()){
            interrupted("Persistência da comprovação excedeu o prazo verificável");continuousFrom=null;lastConfirmed=null;return;
        }
        lastConfirmed=through;
        // A bounded telemetry commit is processing, not idle time. The next positive cycle
        // may bridge it; persistence failure or delay >5 s never receives this allowance.
        lastReleased=through.plusNanos(persistenceNanos);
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
        if(awaiting(window) || telemetryBroken || faults.stream().anyMatch(window::contains))return false;
        var intervals=repository.intervals(boot);
        if(intervals.stream().anyMatch(i->!i.healthy() && window.contains(i.from())))return false;
        return intervals.stream().anyMatch(i->i.healthy() && !i.from().isAfter(window.from()) && !i.through().isBefore(window.through()));
    }
    private String format(Instant at){return java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss.SSS xxx").withZone(time.zone()).format(at);}
    public String missingReason(CollectionWindow window){
        if(awaiting(window))return "Ciclo nativo ou identificação tempestiva ainda em processamento";
        if(telemetryBroken)return "Falha de persistência ou consistência da telemetria nesta execução";
        if(faults.stream().anyMatch(window::contains))return "Interrupção registrada dentro da janela de coleta";
        var positive=repository.intervals(boot).stream().filter(i->i.healthy()).toList();
        Instant reached=window.from();
        for(var interval:positive){
            if(interval.through().isBefore(reached))continue;
            if(interval.from().isAfter(reached))return "Trecho sem comprovação positiva a partir de "+format(reached)+" até "+format(interval.from());
            if(interval.through().isAfter(reached))reached=interval.through();
            if(!reached.isBefore(window.through()))break;
        }
        return "Comprovação positiva até "+format(reached)+"; fechamento exigido em "+format(window.through());
    }

}
