package br.com.wadahouse.service;

import br.com.wadahouse.model.TrainingSession;
import br.com.wadahouse.repository.*;
import java.time.*;
import org.springframework.stereotype.Service;

/** Lifecycle operations share the academic lock with manual writes and pending assignments. */
@Service
public class SessionAutomationService {
    private static final org.slf4j.Logger log=org.slf4j.LoggerFactory.getLogger(SessionAutomationService.class);
    private final TrainingSessionRepository lessons;
    private final AttendanceAutomationRepository repository;
    private final AcademicOperations ops;
    private final AcademicTime time;
    private final OperationalAvailability availability;
    private final ClassAttendanceService attendance;
    private Instant previous;
    private Long previousMonotonic;
    private final java.util.Set<Long> failures=new java.util.HashSet<>();
    public SessionAutomationService(TrainingSessionRepository lessons,AttendanceAutomationRepository repository,
            AcademicOperations ops,AcademicTime time,OperationalAvailability availability,ClassAttendanceService attendance){
        this.lessons=lessons;this.repository=repository;this.ops=ops;this.time=time;this.availability=availability;this.attendance=attendance;
    }
    public synchronized void reconcile(){
        Instant now=time.now();
        for(var lesson:lessons.openSessions())ops.automated(lesson.createdBy(),()->{
            var current=lessons.find(lesson.id()).orElseThrow();
            if(open(current) && (time.at(current.date(),current.start()).isBefore(now) || !time.at(current.date(),current.end()).isAfter(now)))
                block(current,"RESTART",true,"Aplicação iniciada ou reiniciada após o início previsto. Confira as presenças e encerre manualmente.");
            return null;
        });
        previous=now;previousMonotonic=time.monotonicNanos();
    }
    public synchronized void tick(){
        if(previous==null){reconcile();return;}
        Instant now=time.now(),since=previous;
        long monotonic=time.monotonicNanos();
        Duration wall=Duration.between(since,now);
        Duration elapsed=previousMonotonic==null?wall:Duration.ofNanos(monotonic-previousMonotonic);
        boolean clockChanged=wall.isNegative() || wall.minus(elapsed).abs().compareTo(Duration.ofSeconds(5))>0;
        boolean gap=wall.compareTo(Duration.ofSeconds(5))>0;
        Instant observedThrough=now.isAfter(since)?now:since;
        var reviewed=repository.notices().stream().filter(n->n.sessionId()!=null && n.key().equals("review:"+n.sessionId()))
                .map(AttendanceAutomationRepository.Notice::sessionId).collect(java.util.stream.Collectors.toSet());
        // Hard integrity/restart reviews remain manual. Closing conditions are re-evaluated, not latched.
        for(var candidate:lessons.openSessions().stream().filter(s->!reviewed.contains(s.id()))
                .filter(s->s.status()==TrainingSession.Status.IN_PROGRESS || !time.at(s.date(),s.start()).minus(Duration.ofMinutes(15)).isAfter(observedThrough)).toList())try{ops.automated(candidate.createdBy(),()->{
            var lesson=lessons.find(candidate.id()).orElseThrow();
            if(!open(lesson) || repository.notices().stream().anyMatch(n->n.key().equals("review:"+candidate.id())))return null;
            if(failures.contains(lesson.id())){block(lesson,"AUTOMATION_FAILURE",true,"Falha anterior na automação. Confira a frequência persistida e encerre manualmente.");return null;}
            Instant start=time.at(lesson.date(),lesson.start()),end=time.at(lesson.date(),lesson.end());
            if(clockChanged){
                String detail="Descontinuidade significativa do relógio: anterior="+since+", atual="+now+", intervalo civil="+wall+", intervalo monotônico="+elapsed+". Confira horários e registros; encerre manualmente.";
                block(lesson,"CLOCK_DISCONTINUITY",true,detail);return null;
            }
            var window=CollectionWindow.of(lesson,time,repository.collectionTolerance(lesson));
            String proofKey=window.from()+"/"+window.through();
            boolean settled=repository.collectionSettled(lesson.id(),proofKey);
            if(gap && !now.isBefore(start) && !(settled && since.isAfter(window.through()))){block(lesson,"SCHEDULER_GAP",true,"Intervalo sem execução comprovada do agendador ("+wall.getSeconds()+" s). Confira as presenças e encerre manualmente.");return null;}
            if(!now.isBefore(start.minus(Duration.ofMinutes(15))))repository.collectionTolerance(lesson);
            if(lesson.status()==TrainingSession.Status.SCHEDULED && !now.isBefore(start)){
                if(start.isBefore(since) || !now.isBefore(end)){
                    block(lesson,"MISSED_START",true,"Início previsto não acompanhado pelo agendador. Confira administrativamente; a aula não será iniciada retroativamente.");return null;
                }
                if(!ops.requireClass(lesson.classId()).active()){
                    block(lesson,"INACTIVE_CLASS",true,"Turma inativa no início previsto. Confira administrativamente.");return null;
                }
                lessons.status(lesson.id(),TrainingSession.Status.IN_PROGRESS);
                lessons.event(lesson.id(),null,lesson.createdBy(),"SYSTEM_STARTED","SCHEDULED","IN_PROGRESS","Início automático; conta responsável pelo cadastro da aula");
                repository.event(lesson.id(),"SYSTEM_STARTED",now,"Agendamento automático");
                lesson=lessons.find(lesson.id()).orElseThrow();
            }
            if(lesson.status()==TrainingSession.Status.IN_PROGRESS && now.isAfter(window.through())){
                if(!settled && availability.hasTemporalInconsistency())block(lesson,"TEMPORAL_INTEGRITY",true,"Relógio inconsistente durante os ciclos de identificação. Confira os horários e encerre manualmente.");
                else if(!ops.requireClass(lesson.classId()).active())block(lesson,"INACTIVE_CLASS",false,"Turma inativa. Reative após conferência ou encerre manualmente.");
                else if(repository.blocks(lesson.id()))block(lesson,"PENDING_IDENTIFICATION",false,"Identificação biométrica pendente de atribuição. Resolva as candidatas no Painel Geral; a apuração e o encerramento serão reavaliados.");
                else if(availability.awaiting(window))block(lesson,"CAPTURE_IN_FLIGHT",false,"Aguardando conclusão e processamento de uma captura iniciada na janela original de coleta.");
                else{
                    var preview=attendance.previewClose(lesson.id());
                    if(!preview.pending().isEmpty() && !availability.covers(window))
                        block(lesson,"MISSING_COVERAGE",false,"Há "+preview.pending().size()+" frequência(s) obrigatória(s) indefinida(s). "+availability.missingReason(window)+". Nenhuma falta será atribuída automaticamente. Confira as frequências; a condição será reavaliada.");
                    else{
                        if(!preview.pending().isEmpty())attendance.settleAutomatically(lesson);
                        if(!settled)repository.event(lesson.id(),"SYSTEM_COLLECTION_SETTLED",now,proofKey);
                        repository.resolve("closing:"+lesson.id());
                        if(!now.isBefore(end))attendance.closeAutomatically(lessons.find(lesson.id()).orElseThrow());
                    }
                }
            }
            return null;
        });}catch(RuntimeException failure){
            failures.add(candidate.id());
            log.warn("Automação não concluída: aula={}, tipo={}, estado={}, início={}, fim={}",candidate.id(),candidate.type(),candidate.status(),candidate.start(),candidate.end(),failure);
            try{ops.automated(candidate.createdBy(),()->{block(candidate,"AUTOMATION_FAILURE",true,"Operação automática não concluída. Confira os registros antes do encerramento manual.");return null;});}
            catch(RuntimeException storageFailure){log.warn("Pendência de automação aguardando recuperação do banco.");}
            throw failure;
        }
        previous=now;previousMonotonic=monotonic;
    }
    private static boolean open(TrainingSession s){return s.status()==TrainingSession.Status.SCHEDULED || s.status()==TrainingSession.Status.IN_PROGRESS;}
    private void block(TrainingSession s,String code,boolean hard,String message){
        String key=(hard?"review:":"closing:")+s.id();
        if(hard)repository.resolve("closing:"+s.id());
        String text="Encerramento automático impedido ["+code+"]: "+message;
        if(repository.notices().stream().anyMatch(n->n.key().equals(key) && n.message().equals(text)))return;
        repository.notice(key,s.id(),text,time.now());
        repository.event(s.id(),"AUTOMATION_BLOCKED",time.now(),"motivo="+code+"; tipo="+s.type()+"; estado="+s.status()+"; início="+s.date()+"T"+s.start()+"; fim="+s.end()+"; "+message);
        log.warn("Automação bloqueada: aula={}, tipo={}, estado={}, motivo={}; {}",s.id(),s.type(),s.status(),code,message);
    }
}
