package br.com.wadahouse.service;

import br.com.wadahouse.model.*;
import br.com.wadahouse.repository.*;
import java.text.Normalizer;
import java.time.*;
import java.util.*;
import java.util.function.Supplier;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import static br.com.wadahouse.model.Permission.*;

/** Academic rules only. Timetables and enrollments do not create lessons or attendance. */
@Service
public class TrainingClassService {
    @org.springframework.beans.factory.annotation.Autowired private AcademicTime presentationTime;
    public java.time.ZoneId academyZone(){return presentationTime.zone();}
    public record Filter(String name,String modality,Long teacherId,Boolean active) { }
    public record Summary(TrainingClass trainingClass,String responsible,int enrolled) {
        public Integer vacancies() { return trainingClass.capacity()==null?null:trainingClass.capacity()-enrolled; }
    }
    public record TeacherDetails(ClassTeacher assignment,User user) { }
    public record EnrollmentDetails(ClassEnrollment enrollment,Student student) { }
    public record WeeklySlot(ClassSchedule schedule,String className,String teachers) { }
    public enum ScheduleAction { ACTIVATE, DEACTIVATE, DELETE }
    public record ScheduleConflict(long scheduleId,String className,DayOfWeek day,LocalTime start,LocalTime end,boolean sharedTeacher) { }
    public static final class ScheduleConflictException extends IllegalArgumentException {
        private final List<ScheduleConflict> conflicts;
        public ScheduleConflictException(List<ScheduleConflict> conflicts) {
            super("Existem conflitos de horário com outras turmas. Confira os horários e confirme se deseja prosseguir.");
            this.conflicts=List.copyOf(conflicts);
        }
        public List<ScheduleConflict> conflicts() { return conflicts; }
        public Set<Long> scheduleIds() { return conflicts.stream().map(ScheduleConflict::scheduleId).collect(java.util.stream.Collectors.toUnmodifiableSet()); }
    }
    private record Actor(long id,long generation) { }
    private final TrainingClassRepository classes;
    private final StudentRepository students;
    private final UserRepository users;
    private final AuthorizationService authorization;
    private final SessionService session;
    private final TransactionTemplate transactions;

    public TrainingClassService(TrainingClassRepository classes,StudentRepository students,UserRepository users,
            AuthorizationService authorization,SessionService session,PlatformTransactionManager manager) {
        this.classes=classes; this.students=students; this.users=users; this.authorization=authorization; this.session=session;
        transactions=new TransactionTemplate(manager);
    }

    public List<Summary> list(Filter filter) {
        Actor actor=actor(VIEW_CLASSES);
        Filter f=filter==null?new Filter("","",null,null):filter;
        List<Summary> rows=classes.classes().stream().filter(c -> allowedClass(c.id()))
                .filter(c -> normalize(c.name()).contains(normalize(f.name())) && normalize(c.modality()).contains(normalize(f.modality())))
                .filter(c -> f.active()==null || c.active()==f.active())
                .filter(c -> f.teacherId()==null || classes.teaches(c.id(),f.teacherId()))
                .map(this::summary).toList();
        check(actor,VIEW_CLASSES); return rows;
    }

    public Summary details(long id) { Actor actor=actor(VIEW_CLASSES); var c=readable(id); var result=summary(c); check(actor,VIEW_CLASSES); return result; }

    public List<TeacherDetails> teachers(long classId,boolean history) {
        Actor actor=actor(VIEW_CLASSES); readable(classId);
        var result=classes.teachers(classId).stream().filter(t -> history || t.active())
                .map(t -> new TeacherDetails(t,users.findById(t.userId()).orElseThrow())).toList();
        check(actor,VIEW_CLASSES); return result;
    }
    public List<ClassSchedule> schedules(long classId,boolean history) {
        Actor actor=actor(VIEW_CLASSES); readable(classId);
        var result=classes.schedules(classId).stream().filter(s -> history || s.active()).toList();
        check(actor,VIEW_CLASSES); return result;
    }
    public List<ClassSchedule> currentSchedules(long classId) {
        return schedules(classId,true).stream().filter(s -> s.deletedAt()==null && classes.currentSchedule(s.id())).toList();
    }
    public List<EnrollmentDetails> enrollments(long classId,boolean history) {
        Actor actor=actor(VIEW_CLASSES); readable(classId);
        var result=classes.enrollments(classId).stream().filter(e -> history || e.active())
                .map(e -> new EnrollmentDetails(e,students.find(e.studentId()).orElseThrow())).toList();
        check(actor,VIEW_CLASSES); return result;
    }
    public List<WeeklySlot> weeklySchedule() {
        Actor actor=actor(VIEW_CLASSES);
        var visible=new HashMap<Long,TrainingClass>(); classes.classes().stream().filter(TrainingClass::active)
                .filter(c -> allowedClass(c.id())).forEach(c -> visible.put(c.id(),c));
        var result=classes.activeSchedules().stream().filter(s -> visible.containsKey(s.classId()))
                .map(s -> new WeeklySlot(s,visible.get(s.classId()).name(),teacherNames(s.classId()))).toList();
        check(actor,VIEW_CLASSES); return result;
    }
    public List<Summary> classesOfTeacher(long teacherId) {
        actor(VIEW_CLASSES);
        if (authorization.currentUser().role()==Role.TEACHER && authorization.currentUser().id()!=teacherId)
            throw new SecurityException("Você só pode consultar suas próprias turmas.");
        return list(new Filter("","",teacherId,null));
    }
    public List<User> teacherOptions() {
        Actor actor=actor(MANAGE_CLASSES);
        var result=users.list().stream().filter(u -> u.active() && u.role().canActAsTeacher()).toList();
        check(actor,MANAGE_CLASSES); return result;
    }
    public List<Student> studentOptions() {
        Actor actor=actor(MANAGE_CLASS_ENROLLMENTS); var result=students.search("",true);
        check(actor,MANAGE_CLASS_ENROLLMENTS); return result;
    }

    public TrainingClass save(TrainingClass input) {
        return save(input,Set.of());
    }
    public TrainingClass save(TrainingClass input,Set<Long> approvedConflicts) {
        return write(MANAGE_CLASSES,() -> {
            if(input==null) throw new IllegalArgumentException("Informe os dados da turma.");
            String name=text(input.name(),150,"Nome da turma");
            if(name.isBlank()) throw new IllegalArgumentException("Nome da turma é obrigatório.");
            if(input.capacity()!=null && input.capacity()<=0) throw new IllegalArgumentException("A capacidade deve ser positiva ou ficar vazia.");
            if(classes.nameExists(normalize(name),input.id())) throw new IllegalArgumentException("Já existe uma turma com esse nome, inclusive entre as inativas.");
            var c=new TrainingClass(input.id(),name,text(input.description(),2000,"Descrição"),text(input.modality(),100,"Modalidade"),
                    text(input.level(),100,"Nível"),input.capacity(),input.active(),null,null);
            if(c.id()==null) return required(classes.insert(c,normalize(name)));
            var previous=required(c.id());
            if(c.capacity()!=null && c.capacity()<classes.enrollmentCount(c.id()))
                throw new IllegalArgumentException("A capacidade não pode ser menor que a quantidade de matrículas ativas.");
            if(c.active() && !previous.active()) confirmClassConflicts(c.id(),approvedConflicts);
            classes.update(c,normalize(name)); return required(c.id());
        });
    }
    public TrainingClass setActive(long id,boolean active) {
        return setActive(id,active,Set.of());
    }
    public TrainingClass setActive(long id,boolean active,Set<Long> approvedConflicts) {
        return write(MANAGE_CLASSES,() -> {
            var c=required(id); if(active && !c.active()) confirmClassConflicts(id,approvedConflicts);
            classes.update(new TrainingClass(c.id(),c.name(),c.description(),c.modality(),c.level(),c.capacity(),active,c.createdAt(),c.updatedAt()),normalize(c.name()));
            return required(id);
        });
    }

    public ClassTeacher assignTeacher(long classId,long userId,boolean responsible) {
        return assignTeacher(classId,userId,responsible,Set.of());
    }
    public ClassTeacher assignTeacher(long classId,long userId,boolean responsible,Set<Long> approvedConflicts) {
        return write(MANAGE_CLASSES,() -> {
            var c=required(classId); eligibleTeacher(userId);
            if(classes.teaches(classId,userId)) throw new IllegalArgumentException("Esse professor já atua nesta turma.");
            if(c.active()) confirmConflicts(classOverlaps(classId).stream()
                    .filter(conflict -> classes.teaches(requiredSchedule(conflict.scheduleId()).classId(),userId)).toList(),approvedConflicts);
            if(responsible) demoteResponsible(classId);
            return classes.teacher(classes.addTeacher(classId,userId,responsible)).orElseThrow();
        });
    }
    public void setResponsible(long assignmentId) {
        write(MANAGE_CLASSES,() -> {
            var t=classes.teacher(assignmentId).filter(ClassTeacher::active).orElseThrow(() -> new IllegalArgumentException("Associação de professor não está ativa."));
            eligibleTeacher(t.userId());
            if(!t.responsible()) {
                demoteResponsible(t.classId()); classes.endTeacher(t.id()); classes.addTeacher(t.classId(),t.userId(),true);
            }
            return null;
        });
    }
    public void endTeacher(long assignmentId) {
        write(MANAGE_CLASSES,() -> {
            var t=classes.teacher(assignmentId).filter(ClassTeacher::active).orElseThrow(() -> new IllegalArgumentException("Associação de professor já encerrada."));
            classes.endTeacher(t.id()); return null;
        });
    }
    private void demoteResponsible(long id) {
        for(var t:classes.teachers(id)) if(t.active() && t.responsible()) {
            classes.endTeacher(t.id()); classes.addTeacher(id,t.userId(),false);
        }
    }

    public ClassSchedule saveSchedule(Long scheduleId,long classId,DayOfWeek day,LocalTime start,LocalTime end) {
        return saveSchedule(scheduleId,classId,day,start,end,Set.of());
    }
    public ClassSchedule saveSchedule(Long scheduleId,long classId,DayOfWeek day,LocalTime start,LocalTime end,Set<Long> approvedConflicts) {
        return write(MANAGE_CLASS_SCHEDULES,() -> {
            writableSchedules(classId);
            validateTime(day,start,end);
            boolean active=true;
            if(scheduleId!=null) {
                var old=currentSchedule(scheduleId,classId); active=old.active();
                classes.endSchedule(old.id());
            }
            if(active) validateProposed(classId,day,start,end,approvedConflicts);
            long id=classes.addSchedule(classId,day,start,end,scheduleId,active);
            classes.scheduleEvent(id,authorization.currentUser().id(),scheduleId==null?"CREATED":"EDITED");
            return requiredSchedule(id);
        });
    }
    public void endSchedule(long id) {
        authorization.require(MANAGE_CLASS_SCHEDULES);
        var s=requiredSchedule(id);
        applyScheduleAction(s.classId(),Set.of(id),ScheduleAction.DEACTIVATE,Set.of());
    }
    public int applyScheduleAction(long classId,Set<Long> scheduleIds,ScheduleAction action,Set<Long> approvedConflicts) {
        return write(MANAGE_CLASS_SCHEDULES,() -> {
            writableSchedules(classId);
            if(scheduleIds==null || scheduleIds.isEmpty()) throw new IllegalArgumentException("Marque pelo menos um horário na tabela.");
            if(action==null) throw new IllegalArgumentException("Selecione a ação que deseja aplicar.");
            var rows=scheduleIds.stream().sorted().map(id -> currentSchedule(id,classId)).toList();
            int changed=0;
            for(var row:rows) {
                if(action==ScheduleAction.DELETE) { classes.deleteSchedule(row.id()); changed++; }
                else if(action==ScheduleAction.DEACTIVATE && row.active()) {classes.endSchedule(row.id()); changed++;}
                else if(action==ScheduleAction.ACTIVATE && !row.active()) {
                    validateProposed(classId,row.day(),row.start(),row.end(),approvedConflicts);
                    classes.scheduleActive(row.id(),true); changed++;
                } else continue;
                classes.scheduleEvent(row.id(),authorization.currentUser().id(),action.name());
            }
            if(changed==0) throw new IllegalArgumentException("Os horários marcados já estão no estado solicitado. Nenhuma alteração foi feita.");
            return changed;
        });
    }
    private void validateTime(DayOfWeek day,LocalTime start,LocalTime end) {
        if(day==null || start==null || end==null || !start.isBefore(end) || start.getSecond()!=0 || start.getNano()!=0 || end.getSecond()!=0 || end.getNano()!=0)
            throw new IllegalArgumentException("Informe dia e horários válidos (HH:mm), com início anterior ao fim no mesmo dia.");
    }
    private void writableSchedules(long classId) {
        required(classId);
        if(!allowedClass(classId)) throw new SecurityException("Você só pode alterar horários das turmas em que atua atualmente.");
    }
    private ClassSchedule requiredSchedule(long id) {
        return classes.schedule(id).orElseThrow(() -> new IllegalArgumentException("Horário não encontrado. Atualize a tabela."));
    }
    private ClassSchedule currentSchedule(long id,long classId) {
        var row=requiredSchedule(id);
        if(row.classId()!=classId) throw new IllegalArgumentException("Esse horário pertence a outra turma.");
        if(!classes.currentSchedule(id)) throw new IllegalArgumentException("Esse horário foi excluído ou substituído. Atualize a tabela.");
        return row;
    }
    private void validateProposed(long classId,DayOfWeek day,LocalTime start,LocalTime end,Set<Long> approved) {
        List<ScheduleConflict> conflicts=new ArrayList<>();
        for(var other:classes.activeSchedules()) if(overlap(day,start,end,other)) {
            if(other.classId()==classId) throw new IllegalArgumentException("Esse horário duplica ou sobrepõe outro horário da mesma turma.");
            if(required(other.classId()).active()) conflicts.add(conflict(classId,other));
        }
        confirmConflicts(conflicts,approved);
    }
    private ScheduleConflict conflict(long classId,ClassSchedule other) {
        return new ScheduleConflict(other.id(),required(other.classId()).name(),other.day(),other.start(),other.end(),classes.sharedTeacher(classId,other.classId()));
    }
    private List<ScheduleConflict> classOverlaps(long classId) {
        Map<Long,ScheduleConflict> conflicts=new LinkedHashMap<>();
        for(var own:classes.schedules(classId)) if(own.active())
            for(var other:classes.activeSchedules()) if(other.classId()!=classId && required(other.classId()).active() && overlap(own.day(),own.start(),own.end(),other))
                conflicts.put(other.id(),conflict(classId,other));
        return List.copyOf(conflicts.values());
    }
    private void confirmClassConflicts(long classId,Set<Long> approved) {confirmConflicts(classOverlaps(classId),approved);}
    private void confirmConflicts(List<ScheduleConflict> conflicts,Set<Long> approved) {
        Set<Long> accepted=approved==null?Set.of():approved;
        if(conflicts.stream().anyMatch(c -> !accepted.contains(c.scheduleId()))) throw new ScheduleConflictException(conflicts);
    }

    public ClassEnrollment enroll(long classId,long studentId,String notes) {
        return write(MANAGE_CLASS_ENROLLMENTS,() -> enrollInside(classId,studentId,notes));
    }
    private ClassEnrollment enrollInside(long classId,long studentId,String notes) {
        var c=required(classId);
        if(!c.active()) throw new IllegalArgumentException("Não é possível matricular em turma inativa.");
        var student=students.find(studentId).orElseThrow(() -> new IllegalArgumentException("Aluno não encontrado."));
        if(!student.active()) throw new IllegalArgumentException("Não é possível matricular aluno inativo.");
        if(classes.enrolled(classId,studentId)) throw new IllegalArgumentException("O aluno já possui matrícula ativa nesta turma.");
        if(c.capacity()!=null && classes.enrollmentCount(classId)>=c.capacity()) throw new IllegalArgumentException("Turma sem vagas disponíveis.");
        return classes.enrollment(classes.addEnrollment(classId,studentId,text(notes,2000,"Observações"))).orElseThrow();
    }
    public void endEnrollment(long id) {
        write(MANAGE_CLASS_ENROLLMENTS,() -> { activeEnrollment(id); classes.endEnrollment(id); return null; });
    }
    public ClassEnrollment transfer(long enrollmentId,long targetClassId,String notes) {
        return write(MANAGE_CLASS_ENROLLMENTS,() -> {
            var source=activeEnrollment(enrollmentId);
            if(source.classId()==targetClassId) throw new IllegalArgumentException("Selecione uma turma de destino diferente da origem.");
            classes.endEnrollment(source.id());
            return enrollInside(targetClassId,source.studentId(),notes);
        });
    }
    private ClassEnrollment activeEnrollment(long id) {
        return classes.enrollment(id).filter(ClassEnrollment::active).orElseThrow(() -> new IllegalArgumentException("Matrícula já encerrada ou não encontrada."));
    }

    private static boolean overlap(DayOfWeek day,LocalTime start,LocalTime end,ClassSchedule other) {
        return day==other.day() && start.isBefore(other.end()) && other.start().isBefore(end);
    }
    private void eligibleTeacher(long id) {
        var user=users.findById(id).orElseThrow(() -> new IllegalArgumentException("Professor não encontrado."));
        if(!user.active() || !user.role().canActAsTeacher()) throw new IllegalArgumentException("Selecione uma conta ativa com perfil de professor.");
    }
    private Summary summary(TrainingClass c) {
        String name=classes.teachers(c.id()).stream().filter(t -> t.active() && t.responsible())
                .map(t -> users.findById(t.userId()).orElseThrow().name()).findFirst().orElse("Não definido");
        return new Summary(c,name,classes.enrollmentCount(c.id()));
    }
    private String teacherNames(long id) {
        return classes.teachers(id).stream().filter(ClassTeacher::active).map(t -> users.findById(t.userId()).orElseThrow().name())
                .collect(java.util.stream.Collectors.joining(", "));
    }
    private TrainingClass required(long id) { return classes.find(id).orElseThrow(() -> new IllegalArgumentException("Turma não encontrada.")); }
    private boolean allowedClass(long id) { return authorization.currentUser().role()!=Role.TEACHER || classes.teaches(id,authorization.currentUser().id()); }
    private TrainingClass readable(long id) {
        var c=required(id); if(!allowedClass(id)) throw new SecurityException("Você só pode consultar as turmas em que atua atualmente."); return c;
    }
    private Actor actor(Permission permission) { authorization.require(permission); return new Actor(authorization.currentUser().id(),session.generation()); }
    private void check(Actor actor,Permission permission) { if(!actor.equals(actor(permission))) throw new SecurityException("A sessão mudou durante a operação. Atualize a tela."); }
    private <T> T write(Permission permission,Supplier<T> work) {
        Actor actor=actor(permission);
        try {
            return transactions.execute(tx -> { classes.lockWrites(); check(actor,permission); T result=work.get(); check(actor,permission); return result; });
        } catch(DataAccessException e) {
            String error=String.valueOf(e.getMostSpecificCause().getMessage());
            if(error.contains("SQLITE_BUSY") || error.contains("SQLITE_LOCKED")) throw new IllegalStateException("O banco está ocupado. Aguarde e tente novamente.");
            throw e;
        }
    }
    private static String text(String value,int max,String field) {
        String clean=value==null?"":value.strip().replaceAll("\\s+"," ");
        if(clean.length()>max) throw new IllegalArgumentException(field + " deve ter até " + max + " caracteres."); return clean;
    }
    private static String normalize(String value) {
        return Normalizer.normalize(value==null?"":value.strip().replaceAll("\\s+"," "),Normalizer.Form.NFD).replaceAll("\\p{M}","").toLowerCase(Locale.ROOT);
    }
}
