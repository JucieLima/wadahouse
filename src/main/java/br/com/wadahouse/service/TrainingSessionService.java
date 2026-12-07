package br.com.wadahouse.service;

import br.com.wadahouse.model.*;
import br.com.wadahouse.repository.*;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;
import org.springframework.stereotype.Service;
import static br.com.wadahouse.model.Permission.*;

@Service
public class TrainingSessionService {
    public record Filter(LocalDate from,LocalDate to,Long classId,Long teacherId,TrainingSession.Status status) { }
    public record Listed(TrainingSession session,String className,String teacherName,boolean programChanged) { }
    public record Generation(int created,int ignored,int conflicts,List<String> details) { }
    public record Draft(long classId,LocalDate date,LocalTime start,LocalTime end,long teacherId,TrainingSession.Type type,Long replacesId,String notes,boolean additionalReplacement) { }
    public static final class Conflict extends IllegalArgumentException {
        private final List<TrainingSession> sessions;
        private final List<String> descriptions;
        public Conflict(List<TrainingSession> sessions,List<String> descriptions){super("Existem aulas sobrepostas de outras turmas. Confira e confirme se deseja prosseguir.");this.sessions=List.copyOf(sessions);this.descriptions=List.copyOf(descriptions);}
        public List<TrainingSession> sessions(){return sessions;}
        public List<String> descriptions(){return descriptions;}
    }
    private final TrainingClassRepository classes;
    private final TrainingSessionRepository lessons;
    private final AcademicProgramRepository program;
    private final UserRepository users;
    private final AcademicOperations ops;
    private final AcademicTime time;
    private final ClassAttendanceService attendance;
    private final AttendanceAutomationRepository automation;
    public TrainingSessionService(TrainingClassRepository classes,TrainingSessionRepository lessons,AcademicProgramRepository program,UserRepository users,AcademicOperations ops,AcademicTime time,ClassAttendanceService attendance,AttendanceAutomationRepository automation) {
        this.classes=classes;this.lessons=lessons;this.program=program;this.users=users;this.ops=ops;this.time=time;this.attendance=attendance;this.automation=automation;
    }
    public Listed findListed(long id){return ops.read(VIEW_SESSIONS,()->{var s=required(id);return new Listed(s,classes.find(s.classId()).orElseThrow().name(),users.findById(s.teacherId()).map(User::name).orElse("Professor indisponível"),programChanged(s));});}
    public ZoneId zone(){return time.zone();}
    public LocalDate today(){return time.today();}
    public LocalDate generationFloor(){return time.date(program.knownSince());}
    public List<TrainingClass> classOptions(){return ops.read(VIEW_SESSIONS,() -> classes.classes().stream().filter(c -> ops.allowedSessionClass(c.id())).toList());}
    public List<User> teacherOptions(){return ops.read(VIEW_SESSIONS,() -> users.list().stream().filter(u -> u.active() && u.role().canActAsTeacher()).toList());}
    public List<Listed> list(Filter filter) {return ops.read(VIEW_SESSIONS,() -> {
        validatePeriod(filter.from(),filter.to());if(filter.classId()!=null)ops.requireSessionClass(filter.classId());
        return lessons.sessions(filter.from(),filter.to()).stream().filter(ops::allowedSession)
            .filter(s -> filter.classId()==null || s.classId()==filter.classId()).filter(s -> filter.teacherId()==null || s.teacherId()==filter.teacherId())
            .filter(s -> filter.status()==null || s.status()==filter.status())
            .map(s -> new Listed(s,classes.find(s.classId()).orElseThrow().name(),users.findById(s.teacherId()).map(User::name).orElse("Professor indisponível"),programChanged(s))).toList();
    });}
    public Generation generate(LocalDate from,LocalDate to,Long classId) {return ops.write(MANAGE_SESSIONS,() -> {
        validatePeriod(from,to);
        if(from.isBefore(generationFloor()))throw new IllegalArgumentException("Vigência histórica desconhecida antes de "+generationFloor()+". Gere a partir desse marco; aulas históricas devem ser cadastradas explicitamente, sem inventar a programação passada.");
        if(classId!=null)ops.requireClass(classId);
        int created=0,ignored=0,conflicts=0;List<String> details=new ArrayList<>();
        for(var c:classes.classes()) {
            if(classId!=null && !c.id().equals(classId) || !c.active())continue;
            for(var schedule:classes.schedules(c.id()))for(LocalDate day=from;!day.isAfter(to);day=day.plusDays(1)) {
                if(day.getDayOfWeek()!=schedule.day())continue;
                Instant occurs=time.at(day,schedule.start());
                if(occurs.isBefore(program.knownSince())){ignored++;details.add(c.name()+" em "+day+" "+schedule.start()+": ignorada por anteceder o marco de vigência conhecido ("+program.knownSince()+").");continue;}
                if(!program.activeAt("CLASS",c.id(),occurs) || !program.activeAt("SCHEDULE",schedule.id(),occurs)){ignored++;continue;}
                long lineage=lineage(schedule);
                if(lessons.generated(lineage,day) || lessons.sessions(day,day).stream().anyMatch(existing -> existing.classId()==c.id() && existing.start().equals(schedule.start()) && existing.end().equals(schedule.end()))){ignored++;continue;}
                var teacher=classes.teachers(c.id()).stream().filter(t -> !t.assignedAt().isAfter(occurs) && (t.endedAt()==null || t.endedAt().isAfter(occurs))).sorted(Comparator.comparing(ClassTeacher::responsible).reversed()).map(t -> users.findById(t.userId()).orElseThrow()).filter(u -> u.active() && u.role().canActAsTeacher()).findFirst();
                var overlaps=overlaps(c.id(),day,schedule.start(),schedule.end(),null);
                if(teacher.isEmpty() || !overlaps.isEmpty()) {conflicts++;details.add(c.name()+" em "+day+" "+schedule.start()+": "+(teacher.isEmpty()?"defina um professor vigente":"aula concreta sobreposta"));continue;}
                long id=lessons.insert(c.id(),schedule.id(),lineage,day,day,schedule.start(),schedule.end(),TrainingSession.Type.REGULAR,teacher.get().id(),null,"Gerada a partir do horário #"+schedule.id(),ops.operator());
                lessons.event(id,null,ops.operator(),"GENERATED","",snapshot(lessons.find(id).orElseThrow()),"Geração explícita por período");created++;
            }
        }
        return new Generation(created,ignored,conflicts,List.copyOf(details));
    });}
    private boolean programChanged(TrainingSession lesson) {
        return lesson.scheduleId()!=null && lesson.status()==TrainingSession.Status.SCHEDULED && time.at(lesson.date(),lesson.start()).isAfter(time.now())
            && (!classes.currentSchedule(lesson.scheduleId()) || !classes.schedule(lesson.scheduleId()).orElseThrow().active() || !classes.find(lesson.classId()).orElseThrow().active());
    }
    private long lineage(ClassSchedule schedule) {
        Set<Long> visited=new HashSet<>();
        while(schedule.supersedesId()!=null) {
            if(!visited.add(schedule.id()))throw new IllegalStateException("Histórico de horários inconsistente. Confira a programação.");
            schedule=classes.schedule(schedule.supersedesId()).orElseThrow();
        }
        return schedule.id();
    }
    public TrainingSession create(Draft draft,Set<Long> approvedConflicts) {return ops.write(MANAGE_SESSIONS,() -> {
        validateDraft(draft);if(draft.type()==null || draft.type()==TrainingSession.Type.REGULAR)throw new IllegalArgumentException("Escolha Extraordinária ou Reposição. Aulas regulares são geradas por período.");
        String reason=AcademicOperations.reason(draft.notes());
        if(draft.type()==TrainingSession.Type.REPLACEMENT && draft.replacesId()==null)throw new IllegalArgumentException("Inicie a reposição pela aula de origem no calendário.");
        if(draft.type()==TrainingSession.Type.REPLACEMENT && draft.replacesId()!=null) {
            var original=required(draft.replacesId());
            if(original.classId()!=draft.classId() || original.status()!=TrainingSession.Status.CANCELLED)throw new IllegalArgumentException("A reposição deve referenciar uma aula cancelada da mesma turma.");
            if(lessons.replacements(original.id())>0 && !draft.additionalReplacement())throw new IllegalArgumentException("Já há reposição para esta aula. Confirme administrativamente uma reposição adicional.");
        }
        if(draft.type()!=TrainingSession.Type.REPLACEMENT && draft.replacesId()!=null)throw new IllegalArgumentException("Somente reposição pode referenciar uma aula original.");
        validateConflicts(draft.classId(),draft.date(),draft.start(),draft.end(),null,approvedConflicts);
        long id=lessons.insert(draft.classId(),null,null,null,draft.date(),draft.start(),draft.end(),draft.type(),draft.teacherId(),draft.replacesId(),reason,ops.operator());
        var created=required(id);lessons.event(id,null,ops.operator(),"CREATED","",snapshot(created),reason);return created;
    });}
    public TrainingSession reschedule(long id,long expectedRevision,Draft draft,Set<Long> approvedConflicts) {return ops.write(MANAGE_SESSIONS,() -> {
        var old=required(id);ClassAttendanceService.revision(old,expectedRevision);scheduled(old);
        if(!lessons.attendance(id).isEmpty() || automation.blocks(id))throw new IllegalArgumentException("A aula já possui frequência antecipada. Preserve o horário e confira os registros.");
        validateDraft(draft);
        if(draft.classId()!=old.classId())throw new IllegalArgumentException("Reagendamento não transfere a aula para outra turma.");
        String reason=AcademicOperations.reason(draft.notes());
        validateConflicts(old.classId(),draft.date(),draft.start(),draft.end(),id,approvedConflicts);
        lessons.move(id,draft.date(),draft.start(),draft.end(),draft.teacherId(),reason);
        var updated=required(id);lessons.event(id,null,ops.operator(),"RESCHEDULED",snapshot(old),snapshot(updated),reason);return updated;
    });}
    public TrainingSession cancel(long id,long expectedRevision,String reason) {return ops.write(MANAGE_SESSIONS,() -> {
        var old=required(id);ClassAttendanceService.revision(old,expectedRevision);scheduled(old);if(!lessons.attendance(id).isEmpty() || automation.blocks(id))throw new IllegalArgumentException("A aula possui frequência ou identificação pendente. Confira os registros antes de cancelar.");String justification=AcademicOperations.reason(reason);
        lessons.status(id,TrainingSession.Status.CANCELLED);lessons.event(id,null,ops.operator(),"CANCELLED",old.status().name(),"CANCELLED",justification);return required(id);
    });}
    public TrainingSession start(long id,long expectedRevision) {return ops.write(RUN_SESSIONS,() -> {
        var old=required(id);ClassAttendanceService.revision(old,expectedRevision);scheduled(old);
        if(!ops.requireSession(old).active())throw new IllegalArgumentException("A turma está inativa. Reative-a antes de iniciar a aula.");
        if(time.at(old.date(),old.start()).isAfter(time.now()))throw new IllegalArgumentException("A aula ainda é futura. Aguarde a data e o horário inicial para iniciar.");
        if(!ops.admin() && !old.date().equals(time.today()))throw new SecurityException("Professor só pode iniciar aulas de hoje. Procure a administração para regularizar aula histórica.");
        lessons.status(id,TrainingSession.Status.IN_PROGRESS);lessons.event(id,null,ops.operator(),"STARTED","SCHEDULED","IN_PROGRESS","Início confirmado pelo operador");return required(id);
    });}
    public record Management(TrainingSession session,String changes,User minister) { }
    public record AttendanceEdit(long studentId,Long attendanceId,long revision,ClassAttendance.Status status,String justification) { }
    public Management management(long id){return ops.read(VIEW_SESSIONS,()->new Management(required(id),lessons.changes(id),users.findById(required(id).teacherId()).orElseThrow()));}
    public Long defaultTeacher(long classId){return ops.read(VIEW_SESSIONS,()->{ops.requireClass(classId);return classes.teachers(classId).stream().filter(t->t.endedAt()==null).sorted(Comparator.comparing(ClassTeacher::responsible).reversed()).map(ClassTeacher::userId).filter(id->users.findById(id).map(u->u.active()&&u.role().canActAsTeacher()).orElse(false)).findFirst().orElse(null);});}
    /** One transaction protects the draft against reader writes and rolls back the entire save on conflict. */
    public TrainingSession saveManagement(long id,long revision,long teacher,String notes,String changes,List<AttendanceEdit> edits,boolean close) {
        return saveManagement(id,revision,teacher,notes,changes,edits,close,null);
    }
    public TrainingSession saveManagement(long id,long revision,long teacher,String notes,String changes,List<AttendanceEdit> edits,boolean close,Draft schedule) {
        return ops.write(RUN_SESSIONS,()->{
            var old=required(id);ClassAttendanceService.revision(old,revision);
            if(schedule!=null){reschedule(id,revision,schedule,Set.of());old=required(id);}
            if(old.status()!=TrainingSession.Status.IN_PROGRESS && old.status()!=TrainingSession.Status.SCHEDULED)throw new IllegalArgumentException("Aula encerrada ou cancelada: os registros estão disponíveis somente para consulta.");
            var instructor=users.findById(teacher).orElseThrow(()->new IllegalArgumentException("Selecione o professor ministrante."));
            if(teacher!=old.teacherId() && (!instructor.active() || !instructor.role().canActAsTeacher()))throw new IllegalArgumentException("Selecione um professor ativo.");
            String observations=notes==null?"":notes.strip(), alterations=changes==null?"":changes.strip();
            if(observations.length()>2000 || alterations.length()>2000)throw new IllegalArgumentException("Observações e alterações devem ter até 2000 caracteres cada.");
            for(var edit:edits)attendance.applyManagementEdit(old,edit);
            if(close)attendance.closeSession(id,lessons.find(id).orElseThrow().revision(),true,"Encerramento manual com conferência de frequência");
            if(teacher!=old.teacherId() || !observations.equals(old.notes()) || !alterations.equals(lessons.changes(id))){
                String previous=snapshot(old)+"; alterações="+lessons.changes(id);
                lessons.details(id,teacher,observations,alterations);
                lessons.event(id,null,ops.operator(),"DETAILS_UPDATED",previous,snapshot(lessons.find(id).orElseThrow())+"; alterações="+alterations,"Dados da aula conferidos pelo operador");
            }
            return lessons.find(id).orElseThrow();
        });
    }
    public TrainingSession close(long id,long expectedRevision,boolean markAbsent,String reason) {return attendance.closeSession(id,expectedRevision,markAbsent,reason);}
    private void validateDraft(Draft draft) {
        if(draft==null)throw new IllegalArgumentException("Informe os dados da aula.");
        if(!ops.requireClass(draft.classId()).active())throw new IllegalArgumentException("Selecione uma turma ativa.");
        validateTime(draft.date(),draft.start(),draft.end());
        var user=users.findById(draft.teacherId()).orElseThrow(() -> new IllegalArgumentException("Selecione um professor."));
        if(!user.active() || !user.role().canActAsTeacher())throw new IllegalArgumentException("O professor deve ser uma conta de professor ativa.");
    }
    private List<TrainingSession> overlaps(long classId,LocalDate date,LocalTime start,LocalTime end,Long except) {
        return lessons.sessions(date,date).stream().filter(s -> (except==null || s.id()!=except) && s.status()!=TrainingSession.Status.CANCELLED && start.isBefore(s.end()) && s.start().isBefore(end)).toList();
    }
    private void validateConflicts(long classId,LocalDate date,LocalTime start,LocalTime end,Long except,Set<Long> approved) {
        var overlaps=overlaps(classId,date,start,end,except);
        if(overlaps.stream().anyMatch(s -> s.classId()==classId))throw new IllegalArgumentException("O horário sobrepõe outra aula da mesma turma.");
        if(overlaps.stream().anyMatch(s -> approved==null || !approved.contains(s.id())))throw new Conflict(overlaps,overlaps.stream().map(s -> "Aula #"+s.id()+" — "+classes.find(s.classId()).orElseThrow().name()+" — "+s.date()+" "+s.start()+"–"+s.end()+" — professor "+users.findById(s.teacherId()).map(User::name).orElse("indisponível")).toList());
    }
    TrainingSession required(long id) {var value=lessons.find(id).orElseThrow(() -> new IllegalArgumentException("Selecione uma aula existente."));ops.requireSession(value);return value;}
    private static String snapshot(TrainingSession lesson) {
        return "Aula #"+lesson.id()+"; turma #"+lesson.classId()+"; data="+lesson.date()+"; horário="+lesson.start()+"–"+lesson.end()+"; professor #"+lesson.teacherId()+"; situação="+lesson.status()+"; observações="+lesson.notes();
    }
    private static void scheduled(TrainingSession lesson) {if(lesson.status()!=TrainingSession.Status.SCHEDULED)throw new IllegalArgumentException("A operação exige uma aula programada. Aulas iniciadas, encerradas ou canceladas são preservadas.");}
    public static void validatePeriod(LocalDate from,LocalDate to) {
        if(from==null || to==null)throw new IllegalArgumentException("Informe a data inicial e a data final do período.");
        if(to.isBefore(from))throw new IllegalArgumentException("A data inicial deve ser anterior ou igual à data final.");
        if(ChronoUnit.DAYS.between(from,to)>366)throw new IllegalArgumentException("Selecione um período de até 367 dias, contando as datas inicial e final.");
    }
    private static void validateTime(LocalDate date,LocalTime start,LocalTime end) {if(date==null || start==null || end==null || !start.isBefore(end) || start.getSecond()!=0 || end.getSecond()!=0 || start.getNano()!=0 || end.getNano()!=0)throw new IllegalArgumentException("Informe data e horários HH:mm válidos, com início anterior ao fim no mesmo dia.");}
}
