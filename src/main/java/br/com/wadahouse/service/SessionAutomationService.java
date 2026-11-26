package br.com.wadahouse.service;

import br.com.wadahouse.model.TrainingSession;
import br.com.wadahouse.repository.*;
import java.time.*;
import org.springframework.stereotype.Service;

/** Lifecycle operations share the academic lock with manual writes and pending assignments. */
@Service
public class SessionAutomationService {
    private final TrainingSessionRepository lessons;
    private final AttendanceAutomationRepository repository;
    private final AcademicOperations ops;
    private final AcademicTime time;
    private final OperationalAvailability availability;
    private final ClassAttendanceService attendance;
    private Instant previous;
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
                review(current,"Aula #"+current.id()+" aguardando conferência após interrupção. Confira as presenças e encerre manualmente.");
            return null;
        });
        previous=now;
    }
    public synchronized void tick(){
        if(previous==null){reconcile();return;}
        Instant now=time.now(),since=previous;
        // A late scheduler cannot silently replay missed transitions.
        boolean gap=now.isBefore(since) || Duration.between(since,now).compareTo(Duration.ofSeconds(5))>0;
        var reviewed=repository.notices().stream().filter(n->n.sessionId()!=null && n.key().equals("review:"+n.sessionId()))
                .map(AttendanceAutomationRepository.Notice::sessionId).collect(java.util.stream.Collectors.toSet());
        // Future lessons and already-notified reviews require no write lock every second.
        // Each actionable lesson is still revalidated inside the shared transaction below.
        for(var candidate:lessons.openSessions().stream().filter(s->!reviewed.contains(s.id()))
                .filter(s->!time.at(s.date(),s.start()).minus(Duration.ofMinutes(15)).isAfter(now)).toList())try{ops.automated(candidate.createdBy(),()->{
            var lesson=lessons.find(candidate.id()).orElseThrow();
            if(!open(lesson))return null;
            if(failures.contains(lesson.id())){review(lesson,"Aula #"+lesson.id()+": falha na automação. Confira a frequência persistida e encerre manualmente.");return null;}
            Instant start=time.at(lesson.date(),lesson.start()),end=time.at(lesson.date(),lesson.end());
            long lessonId=lesson.id();
            if(!now.isBefore(start.minus(Duration.ofMinutes(15))))repository.collectionTolerance(lesson);
            boolean needsReview=repository.notices().stream().anyMatch(n->n.key().equals("review:"+lessonId));
            if(needsReview)return null;
            if(gap && !now.isBefore(start)){review(lesson,"Aula #"+lesson.id()+": intervalo sem execução comprovada. Confira e encerre manualmente.");return null;}
            if(lesson.status()==TrainingSession.Status.SCHEDULED && !now.isBefore(start)){
                if(start.isBefore(since) || !now.isBefore(end) || !ops.requireClass(lesson.classId()).active()){
                    review(lesson,"Aula #"+lesson.id()+" não iniciada no horário. Confira administrativamente.");return null;
                }
                lessons.status(lesson.id(),TrainingSession.Status.IN_PROGRESS);
                lessons.event(lesson.id(),null,lesson.createdBy(),"SYSTEM_STARTED","SCHEDULED","IN_PROGRESS","Início automático; conta responsável pelo cadastro da aula");
                repository.event(lesson.id(),"SYSTEM_STARTED",now,"Agendamento automático");
                lesson=lessons.find(lesson.id()).orElseThrow();
            }
            if(lesson.status()==TrainingSession.Status.IN_PROGRESS && !now.isBefore(end)){
                if(!ops.requireClass(lesson.classId()).active() || repository.blocks(lesson.id()) || !availability.covers(CollectionWindow.of(lesson,time,repository.collectionTolerance(lesson))))
                    review(lesson,"Aula #"+lesson.id()+": coleta incompleta, indisponível ou com identificação pendente. Confira as presenças e encerre manualmente; faltas automáticas bloqueadas.");
                else attendance.closeAutomatically(lesson);
            }
            return null;
        });}catch(RuntimeException failure){
            failures.add(candidate.id());
            try{ops.automated(candidate.createdBy(),()->{review(candidate,"Aula #"+candidate.id()+": operação automática não concluída. Confira os registros antes do encerramento manual.");return null;});}
            catch(RuntimeException storageFailure){org.slf4j.LoggerFactory.getLogger(getClass()).warn("Pendência de automação aguardando recuperação do banco.");}
            throw failure;
        }
        previous=now;
    }
    private static boolean open(TrainingSession s){return s.status()==TrainingSession.Status.SCHEDULED || s.status()==TrainingSession.Status.IN_PROGRESS;}
    private void review(TrainingSession s,String message){repository.notice("review:"+s.id(),s.id(),message,time.now());}
}
