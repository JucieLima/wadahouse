package br.com.wadahouse.service;

import br.com.wadahouse.model.*;
import br.com.wadahouse.repository.*;
import java.time.*;
import java.util.*;
import org.springframework.stereotype.Service;
import static br.com.wadahouse.model.Permission.*;

/** Academic attendance policy. Deliberately independent of reader, SDK and capture lifecycle. */
@Service
public class ClassAttendanceService {
    public record RosterRow(Student student,boolean enrolled,boolean requiredForAbsence,ClassAttendance attendance) { }
    public record ClosingPreview(TrainingSession session,int present,int absent,List<Student> pending) { }
    public record HistoryFilter(LocalDate from,LocalDate to,Long classId,Long teacherId,Long studentId,
            TrainingSession.Status sessionStatus,ClassAttendance.Status status,ClassAttendance.Source source) { }
    public record HistoryRow(TrainingSession session,String className,String teacherName,Student student,ClassAttendance attendance,String operator) { }
    public record Indicators(int completedSessions,int present,int absent,int pending) {
        public int denominator() {return present+absent;}
        public String percentage() {return denominator()==0?"Sem dados":String.format(java.util.Locale.forLanguageTag("pt-BR"),"%.1f%%",100.0*present/denominator());}
    }
    public record History(List<HistoryRow> rows,Indicators indicators) { }
    private final TrainingSessionRepository lessons;
    private final StudentRepository students;
    private final UserRepository users;
    private final AcademicOperations ops;
    private final AcademicTime time;
    private final StudentBiometricRepository biometrics;
    private final AttendanceAutomationRepository automation;
    public ClassAttendanceService(TrainingSessionRepository lessons,StudentRepository students,UserRepository users,AcademicOperations ops,AcademicTime time,StudentBiometricRepository biometrics,AttendanceAutomationRepository automation) {
        this.lessons=lessons;this.students=students;this.users=users;this.ops=ops;this.time=time;
        this.biometrics=biometrics;this.automation=automation;
    }
    public enum BiometricStatus {
        RECORDED, ALREADY_PRESENT, ABSENCE_EXISTS, UNASSOCIATED, INACTIVE_STUDENT,
        NO_LESSON, AMBIGUOUS, NO_ENROLLMENT, INVALID_LESSON
    }
    public record MonitorLesson(TrainingSession session,String className) {
        @Override public String toString(){return className+" — "+session.date().format(java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy"))+" "+session.start()+"–"+session.end();}
    }
    public record BiometricResult(BiometricStatus status,Student student,MonitorLesson lesson,String message) { }
    public ZoneId academyZone(){return time.zone();}
    public List<MonitorLesson> monitorLessons() {
        return ops.read(RECORD_ATTENDANCE,() -> lessons.openSessions().stream().filter(l -> ops.allowedClass(l.classId())).filter(this::collectible)
                .map(l -> new MonitorLesson(l,ops.requireClass(l.classId()).name())).toList());
    }
    boolean monitorLessonValid(Long id) {
        return id==null || ops.read(RECORD_ATTENDANCE,() -> collectible(required(id)));
    }
    /** Package-private trusted entry: controllers cannot construct evidence or select a source.
     * Resolution, historical eligibility, duplicate detection and audit share the academic lock. */
    BiometricResult recordBiometric(BiometricIdentification evidence,Long fixedLesson) {
        evidence.consume();
        return ops.write(RECORD_ATTENDANCE,() -> {
            evidence.validate();
            if(evidence.identifiedAt.isAfter(time.now()))return outcome(BiometricStatus.INVALID_LESSON,null,null,"Identificação com horário futuro. Confira o relógio e a aula antes de registrar a presença.");
            var link=biometrics.find(evidence.serial,evidence.templateId).orElse(null);
            if(link==null)return outcome(BiometricStatus.UNASSOCIATED,null,null,"Digital sem vínculo. Um administrador deve conferir a titularidade em Alunos.");
            var pupil=student(link.studentId());
            if(!pupil.active())return outcome(BiometricStatus.INACTIVE_STUDENT,pupil,null,"Aluno inativo. Procure a administração.");
            TrainingSession chosen;
            if(fixedLesson!=null) {
                chosen=required(fixedLesson);
                if(!collectibleAt(chosen,evidence.identifiedAt))return outcome(BiometricStatus.INVALID_LESSON,pupil,chosen,"A aula fixa está fora da janela de coleta. Use a resolução automática ou escolha outra aula.");
            } else {
                var running=lessons.openSessions().stream().filter(l -> ops.allowedClass(l.classId())).filter(l->collectibleAt(l,evidence.identifiedAt)).toList();
                if(running.isEmpty())return outcome(BiometricStatus.NO_LESSON,pupil,null,"Nenhuma aula com janela de coleta aberta. Procure a administração.");
                var enrolled=running.stream().filter(l -> lessons.enrolledAt(l.classId(),evidence.identifiedAt).contains(pupil.id())).toList();
                if(enrolled.isEmpty())return outcome(BiometricStatus.NO_ENROLLMENT,pupil,null,"Presença não autorizada: aluno sem matrícula vigente no momento da identificação nas aulas com coleta aberta. Procure a administração.");
                var latest=enrolled.stream().map(l->time.at(l.date(),l.start())).max(Comparator.naturalOrder()).orElseThrow();
                var candidates=enrolled.stream().filter(l->time.at(l.date(),l.start()).equals(latest)).toList();
                if(candidates.size()>1){
                    var present=candidates.stream().filter(l->lessons.attendance(l.id(),pupil.id()).map(a->a.status()==ClassAttendance.Status.PRESENT).orElse(false)).toList();
                    if(!present.isEmpty())return outcome(BiometricStatus.ALREADY_PRESENT,pupil,present.size()==1?present.getFirst():null,"Presença já registrada. Nenhuma nova atribuição realizada.");
                    automation.pend(pupil.id(),pupil.fullName(),evidence.serial,evidence.templateId,evidence.identifiedAt,candidates.stream().map(TrainingSession::id).toList());
                    evidence.validate();
                    return outcome(BiometricStatus.AMBIGUOUS,pupil,null,"Identificação recebida. Atribuição pendente de conferência administrativa; não é necessário repetir a leitura.");
                }
                chosen=candidates.getFirst();
            }
            if(!lessons.enrolledAt(chosen.classId(),evidence.identifiedAt).contains(pupil.id()))
                return outcome(BiometricStatus.NO_ENROLLMENT,pupil,chosen,"Presença não autorizada: aluno sem matrícula vigente no momento desta identificação. Participação excepcional exige o fluxo administrativo.");
            var previous=lessons.attendance(chosen.id(),pupil.id()).orElse(null);
            if(previous!=null)return outcome(previous.status()==ClassAttendance.Status.PRESENT?BiometricStatus.ALREADY_PRESENT:BiometricStatus.ABSENCE_EXISTS,pupil,chosen,
                    previous.status()==ClassAttendance.Status.PRESENT?"Presença já registrada":"Ausência já registrada. Solicite correção administrativa com justificativa; a leitura não altera o registro.");
            registerInside(chosen,pupil,ClassAttendance.Status.PRESENT,ClassAttendance.Source.BIOMETRIC,"Identificação pelo monitor biométrico",false,false,evidence.identifiedAt);
            evidence.validate();
            return outcome(BiometricStatus.RECORDED,pupil,chosen,"Presença registrada");
        });
    }
    BiometricResult recordAutomaticBiometric(BiometricIdentification evidence){
        var open=lessons.openSessions();
        if(open.isEmpty()){
            // An absent lesson must not hide the identification: resolve the student so the terminal can name them.
            evidence.consume();evidence.validate();
            var link=biometrics.find(evidence.serial,evidence.templateId).orElse(null);
            if(link==null)return new BiometricResult(BiometricStatus.UNASSOCIATED,null,null,"Digital sem vínculo. Um administrador deve conferir a titularidade em Alunos.");
            var pupil=student(link.studentId());
            if(!pupil.active())return new BiometricResult(BiometricStatus.INACTIVE_STUDENT,pupil,null,"Aluno inativo. Procure a administração.");
            return new BiometricResult(BiometricStatus.NO_LESSON,pupil,null,"Nenhuma aula com coleta aberta no momento. Tente novamente mais tarde ou procure a administração.");
        }
        return ops.automated(open.getFirst().createdBy(),()->{
            var result=recordBiometric(evidence,null);
            if(result.status()==BiometricStatus.RECORDED)automation.event(result.lesson().session().id(),"SYSTEM_BIOMETRIC",time.now(),"Presença biométrica automática; aluno #"+result.student().id());
            return result;
        });
    }
    private boolean collectible(TrainingSession lesson){return collectibleAt(lesson,time.now());}
    private boolean collectibleAt(TrainingSession lesson,Instant identifiedAt){
        return (lesson.status()==TrainingSession.Status.SCHEDULED || lesson.status()==TrainingSession.Status.IN_PROGRESS)
                && ops.requireClass(lesson.classId()).active()
                && CollectionWindow.of(lesson,time,100).contains(identifiedAt)
                && CollectionWindow.of(lesson,time,automation.collectionTolerance(lesson)).contains(identifiedAt);
    }
    public List<AttendanceAutomationRepository.Pending> pendingIdentifications(){
        return ops.read(RECORD_ATTENDANCE,()->{if(!ops.admin())throw new SecurityException("Atribuição pendente exige administração.");return automation.pending();});
    }
    public BiometricResult resolveIdentification(long id,long sessionId,String reason){
        return ops.write(RECORD_ATTENDANCE,()->{
            if(!ops.admin())throw new SecurityException("Atribuição pendente exige administração.");
            ops.read(MANAGE_BIOMETRICS,()->true);
            var pending=automation.pending().stream().filter(p->p.id()==id).findFirst().orElseThrow(()->new IllegalArgumentException("Identificação já resolvida. Atualize a lista."));
            if(!pending.candidates().contains(sessionId))throw new IllegalArgumentException("Escolha uma das aulas candidatas da identificação.");
            var lesson=required(sessionId);var pupil=student(pending.studentId());
            if(lesson.status()==TrainingSession.Status.COMPLETED || lesson.status()==TrainingSession.Status.CANCELLED)throw new IllegalArgumentException("A aula foi encerrada ou cancelada; não aceita novos lançamentos.");
            if(!ops.requireClass(lesson.classId()).active() || !pupil.active() || !lessons.enrolledAt(lesson.classId(),pending.identifiedAt()).contains(pupil.id()))throw new IllegalArgumentException("Matrícula ou aluno indisponível. Confira a situação acadêmica.");
            // Revalidate the original capture time, not today's window.
            if(!CollectionWindow.of(lesson,time,automation.collectionTolerance(lesson)).contains(pending.identifiedAt()))throw new IllegalArgumentException("A identificação não pertence à janela desta aula. Confira o horário.");
            if(pending.identifiedAt().isAfter(time.now()))throw new IllegalStateException("Identificação com horário futuro. Confira o relógio antes de atribuir a presença.");
            String justification=AcademicOperations.reason(reason);
            var old=lessons.attendance(lesson.id(),pupil.id()).orElse(null);
            if(old!=null && old.status()!=ClassAttendance.Status.PRESENT)throw new IllegalArgumentException("Ausência existente exige correção administrativa antes da atribuição.");
            if(old==null){
                registerInside(lesson,pupil,ClassAttendance.Status.PRESENT,ClassAttendance.Source.BIOMETRIC,justification,false,false,pending.identifiedAt());
            }
            automation.assign(id,sessionId,ops.operator(),justification);
            var assigned=lessons.attendance(lesson.id(),pupil.id()).orElseThrow();
            lessons.event(lesson.id(),pupil.id(),ops.operator(),"PENDING_ASSIGNED",old==null?"":snapshot(old),snapshot(assigned),"Identificação #"+id+" em "+pending.identifiedAt()+"; "+justification);
            lessons.touch(lesson.id());
            return outcome(old==null?BiometricStatus.RECORDED:BiometricStatus.ALREADY_PRESENT,pupil,lesson,"Atribuição de presença salva.");
        });
    }
    void settleAutomatically(TrainingSession lesson){
        // Internal SYSTEM caller holds the academic transaction and has proved coverage and drained reads.
        var pending=previewInside(lesson).pending();
        String reason="Automação SYSTEM: coleta integral comprovada; falta apurada após o fechamento da coleta";
        for(var pupil:pending)registerInside(lesson,pupil,ClassAttendance.Status.ABSENT,ClassAttendance.Source.MANUAL,reason,false,false,null);
        automation.event(lesson.id(),"SYSTEM_ABSENCES_SETTLED",time.now(),"Faltas apuradas="+pending.size()+"; somente matrículas vigentes no início programado");
    }
    void closeAutomatically(TrainingSession lesson){
        // The caller holds the academic lock and has checked temporal integrity and pending identities.
        if(!previewInside(lesson).pending().isEmpty())throw new IllegalStateException("Apure as frequências obrigatórias antes do encerramento automático.");
        long eligible=rosterInside(lesson).stream().filter(r->r.requiredForAbsence() && r.student().active()).count();
        String detail=eligible==0?"Nenhum aluno ativo matriculado no início; encerramento sem atribuir faltas":"Todas as frequências obrigatórias já definidas; nenhuma falta automática necessária";
        closeSession(lesson.id(),lesson.revision(),false,"Automação SYSTEM: "+detail);
        automation.event(lesson.id(),"SYSTEM_COMPLETED",time.now(),detail);
    }
    private BiometricResult outcome(BiometricStatus status,Student pupil,TrainingSession lesson,String message) {
        return new BiometricResult(status,pupil,lesson==null?null:new MonitorLesson(lesson,ops.requireSession(lesson).name()),message);
    }
    public List<Student> historyStudents() {
        return ops.read(VIEW_ATTENDANCE_HISTORY,() -> {
            var allowed=new HashSet<Long>();if(!ops.admin()){allowed.addAll(lessons.studentsOfTeacher(ops.operator()));for(var lesson:lessons.taughtBy(ops.operator()))rosterInside(lesson).forEach(row->allowed.add(row.student().id()));}
            return students.search("",null).stream().filter(s -> ops.admin() || allowed.contains(s.id())).toList();
        });
    }
    public List<RosterRow> roster(long sessionId) {return ops.read(VIEW_SESSIONS,() -> rosterInside(required(sessionId)));}
    private List<RosterRow> rosterInside(TrainingSession lesson) {
        var required=new LinkedHashSet<>(lessons.enrolledAt(lesson.classId(),time.at(lesson.date(),lesson.start())));
        var enrolled=new LinkedHashSet<>(required);
        if(lesson.status()==TrainingSession.Status.IN_PROGRESS)enrolled.addAll(lessons.enrolledAt(lesson.classId(),time.now()));
        var records=new HashMap<Long,ClassAttendance>();lessons.attendance(lesson.id()).forEach(a -> records.put(a.studentId(),a));
        var all=new LinkedHashSet<>(enrolled);all.addAll(records.keySet());
        return all.stream().map(id -> new RosterRow(student(id),enrolled.contains(id),required.contains(id),records.get(id)))
                .sorted(Comparator.comparing(row -> row.student().fullName())).toList();
    }
    public List<Student> studentOptions(long sessionId) {
        return ops.read(VIEW_SESSIONS,() -> {var lesson=required(sessionId);return ops.admin()?students.search("",null):rosterInside(lesson).stream().map(RosterRow::student).toList();});
    }
    public ClassAttendance recordManual(long sessionId,long expectedRevision,long studentId,ClassAttendance.Status status,String reason,boolean confirmExceptional) {
        return ops.write(RECORD_ATTENDANCE,() -> {
            var lesson=required(sessionId);revision(lesson,expectedRevision);
            return registerInside(lesson,student(studentId),status,ClassAttendance.Source.MANUAL,AcademicOperations.reason(reason),confirmExceptional,false,null);
        });
    }
    void applyManagementEdit(TrainingSession lesson,TrainingSessionService.AttendanceEdit edit) {
        if(lesson.status()!=TrainingSession.Status.IN_PROGRESS)throw new IllegalArgumentException("Inicie a aula antes de alterar a frequência.");
        var old=lessons.attendance(lesson.id(),edit.studentId()).orElse(null);
        if((old==null)!=(edit.attendanceId()==null) || old!=null && (old.id()!=edit.attendanceId() || old.revision()!=edit.revision()))
            throw new IllegalArgumentException("A frequência foi alterada durante a edição. Preserve o rascunho e confira os registros atualizados.");
        String reason=edit.justification()==null?"":edit.justification().strip();
        if(old==null){
            var status=edit.status()==null?ClassAttendance.Status.ABSENT:edit.status();
            recordManual(lesson.id(),lessons.find(lesson.id()).orElseThrow().revision(),edit.studentId(),status,reason.isBlank()?"Frequência manual conferida pelo ministrante":reason,false);
        }else if(edit.status()!=null && edit.status()!=old.status()){
            correct(old.id(),old.revision(),edit.status(),AcademicOperations.reason(reason));
        }else{
            ops.read(RECORD_ATTENDANCE,()->true);
            String justification=AcademicOperations.reason(reason);
            lessons.annotateAttendance(old.id(),justification);
            lessons.event(lesson.id(),old.studentId(),ops.operator(),"JUSTIFIED",snapshot(old),snapshot(lessons.attendanceById(old.id()).orElseThrow()),justification);
            lessons.touch(lesson.id());
        }
    }
    /** Common policy and write path for manual and trusted biometric attendance. */
    private ClassAttendance registerInside(TrainingSession lesson,Student student,ClassAttendance.Status status,
            ClassAttendance.Source source,String reason,boolean confirmExceptional,boolean historicalCorrection,Instant capturedAt) {
        if(status==null)throw new IllegalArgumentException("Escolha Presente ou Ausente.");
        if(lesson.status()==TrainingSession.Status.CANCELLED)throw new IllegalArgumentException("Não é possível registrar frequência em aula cancelada.");
        if(historicalCorrection)throw new IllegalArgumentException("Aulas encerradas não aceitam novos lançamentos ou reabertura nesta fase.");
        if(!historicalCorrection && lesson.status()==TrainingSession.Status.COMPLETED)throw new IllegalArgumentException("Aulas encerradas exigem correção administrativa com justificativa.");
        if(!historicalCorrection && lesson.status()!=TrainingSession.Status.IN_PROGRESS && !(source==ClassAttendance.Source.BIOMETRIC && collectibleAt(lesson,capturedAt)))throw new IllegalArgumentException("Inicie a aula antes do lançamento comum.");
        if(source==ClassAttendance.Source.BIOMETRIC && (capturedAt==null || !collectibleAt(lesson,capturedAt)))throw new IllegalArgumentException("Identificação fora da janela original de coleta desta aula.");
        if(status==ClassAttendance.Status.PRESENT && !ops.requireSession(lesson).active())throw new IllegalArgumentException("Turma inativa não pode receber nova presença. Confira a situação acadêmica.");
        if(!student.active() && !historicalCorrection)throw new IllegalArgumentException("Aluno inativo não pode receber lançamento comum de frequência.");
        if(lessons.attendance(lesson.id(),student.id()).isPresent())throw new IllegalArgumentException("O aluno já possui frequência nesta aula. Use Corrigir registro com autorização.");
        Instant eligibility=source==ClassAttendance.Source.BIOMETRIC?capturedAt:time.now();
        // Automatic absences belong exclusively to the cohort enrolled at the scheduled start.
        if(status==ClassAttendance.Status.ABSENT && (ops.system() || lessons.enrolledAt(lesson.classId(),time.at(lesson.date(),lesson.start())).contains(student.id())))eligibility=time.at(lesson.date(),lesson.start());
        boolean exceptional=!lessons.enrolledAt(lesson.classId(),eligibility).contains(student.id());
        if(exceptional && (!ops.admin() || !confirmExceptional))throw new IllegalArgumentException("Aluno sem matrícula vigente no momento do lançamento. Exige confirmação administrativa de participação excepcional.");
        long actor=ops.system()?lesson.createdBy():ops.operator();
        long id=lessons.insertAttendance(lesson.id(),student.id(),status,source,reason,exceptional,actor);
        var created=lessons.attendanceById(id).orElseThrow();
        lessons.event(lesson.id(),student.id(),actor,historicalCorrection?"HISTORICAL_INSERT":"RECORDED","",snapshot(created),reason);
        lessons.touch(lesson.id());return created;
    }
    /** Explicit admin-only insertion for a missing record in a completed lesson, including inactive pupils. */
    public ClassAttendance addHistorical(long sessionId,long expectedRevision,long studentId,ClassAttendance.Status status,String reason,boolean exceptional) {
        return ops.write(CORRECT_ATTENDANCE,() -> {
            var lesson=required(sessionId);revision(lesson,expectedRevision);
            if(lesson.status()!=TrainingSession.Status.COMPLETED)throw new IllegalArgumentException("A inclusão histórica exige uma aula encerrada. Para aula em andamento, use Registrar frequência.");
            return registerInside(lesson,student(studentId),status,ClassAttendance.Source.MANUAL,AcademicOperations.reason(reason),exceptional,true,null);
        });
    }
    public ClassAttendance correct(long attendanceId,long expectedRevision,ClassAttendance.Status status,String reason) {
        return ops.write(CORRECT_ATTENDANCE,() -> {
            var old=lessons.attendanceById(attendanceId).orElseThrow(() -> new IllegalArgumentException("Selecione uma frequência existente para corrigir."));
            var lesson=required(old.sessionId());
            if(lesson.status()!=TrainingSession.Status.IN_PROGRESS)throw new IllegalArgumentException("A situação da aula não permite corrigir frequência.");
            if(old.revision()!=expectedRevision)throw new IllegalArgumentException("A frequência foi alterada. Atualize e confira antes de corrigir.");
            if(status==null)throw new IllegalArgumentException("Escolha Presente ou Ausente.");
            String justification=AcademicOperations.reason(reason);
            lessons.correctAttendance(attendanceId,status,justification,ops.operator());
            var updated=lessons.attendanceById(attendanceId).orElseThrow();
            lessons.event(lesson.id(),old.studentId(),ops.operator(),"CORRECTED",snapshot(old),snapshot(updated),justification);
            lessons.touch(lesson.id());return updated;
        });
    }
    public ClosingPreview previewClose(long id) {return ops.read(RUN_SESSIONS,() -> previewInside(required(id)));}
    private ClosingPreview previewInside(TrainingSession lesson) {
        if(lesson.status()!=TrainingSession.Status.IN_PROGRESS)throw new IllegalArgumentException("Somente uma aula em andamento pode ser encerrada.");
        var rows=rosterInside(lesson);
        return new ClosingPreview(lesson,(int)rows.stream().filter(r -> r.attendance()!=null && r.attendance().status()==ClassAttendance.Status.PRESENT).count(),
                (int)rows.stream().filter(r -> r.attendance()!=null && r.attendance().status()==ClassAttendance.Status.ABSENT).count(),
                rows.stream().filter(r -> r.requiredForAbsence() && r.student().active() && r.attendance()==null).map(RosterRow::student).toList());
    }
    public TrainingSession closeSession(long id,long expectedRevision,boolean markAbsent,String reason) {
        return ops.write(RUN_SESSIONS,() -> {
            var lesson=required(id);revision(lesson,expectedRevision);var preview=previewInside(lesson);
            String justification=AcademicOperations.reason(reason);
            if(automation.blocks(id))throw new IllegalStateException("Resolva as identificações pendentes antes de encerrar esta aula.");
            if(markAbsent)for(var pupil:preview.pending())registerInside(lesson,pupil,ClassAttendance.Status.ABSENT,ClassAttendance.Source.MANUAL,justification,false,false,null);
            lessons.status(id,TrainingSession.Status.COMPLETED);
            automation.resolveSession(id);
            lessons.event(id,null,ops.operator(),"COMPLETED",lesson.status().name(),"COMPLETED; ausências explícitas="+(markAbsent?preview.pending().size():0),justification);
            return lessons.find(id).orElseThrow();
        });
    }
    public List<AcademicEvent> events(long sessionId) {return ops.read(VIEW_ATTENDANCE_HISTORY,() -> {required(sessionId);return lessons.events(sessionId);});}
    public History history(HistoryFilter filter) {
        return ops.read(VIEW_ATTENDANCE_HISTORY,() -> {
            TrainingSessionService.validatePeriod(filter.from(),filter.to());
            if(filter.classId()!=null)ops.requireSessionClass(filter.classId());
            List<HistoryRow> result=new ArrayList<>();int completed=0,present=0,absent=0,pending=0;
            for(var lesson:lessons.sessions(filter.from(),filter.to())) {
                if(!ops.allowedSession(lesson) || filter.classId()!=null && lesson.classId()!=filter.classId()
                    || filter.teacherId()!=null && lesson.teacherId()!=filter.teacherId() || filter.sessionStatus()!=null && lesson.status()!=filter.sessionStatus())continue;
                var roster=rosterInside(lesson);
                boolean realized=lesson.status()==TrainingSession.Status.COMPLETED && !time.at(lesson.date(),lesson.start()).isAfter(time.now());
                var pupils=roster.stream().filter(r -> filter.studentId()==null || r.student().id().equals(filter.studentId())).toList();
                if(realized && (filter.studentId()==null || !pupils.isEmpty()))completed++;
                for(var row:pupils) {
                    var a=row.attendance();
                    if(a==null) {if(realized && row.requiredForAbsence())pending++;continue;}
                    if(filter.status()!=null && a.status()!=filter.status() || filter.source()!=null && a.source()!=filter.source())continue;
                    result.add(new HistoryRow(lesson,ops.requireSession(lesson).name(),userName(lesson.teacherId()),row.student(),a,userName(a.recordedBy())));
                    if(realized){if(a.status()==ClassAttendance.Status.PRESENT)present++;else absent++;}
                }
            }
            return new History(List.copyOf(result),new Indicators(completed,present,absent,pending));
        });
    }
    private String userName(long id) {return users.findById(id).map(User::name).orElse("Conta indisponível");}
    private TrainingSession required(long id) {
        var lesson=lessons.find(id).orElseThrow(() -> new IllegalArgumentException("Aula não encontrada. Atualize a listagem."));
        ops.requireSession(lesson);return lesson;
    }
    private Student student(long id) {return students.find(id).orElseThrow(() -> new IllegalArgumentException("Aluno não encontrado."));}
    static void revision(TrainingSession lesson,long expected) {if(lesson.revision()!=expected)throw new IllegalArgumentException("A aula ou sua frequência foi alterada. Atualize e confira os dados antes de repetir.");}
    private static String snapshot(ClassAttendance row) {return row.status()+"; origem="+row.source()+"; excepcional="+row.exceptional()+"; justificativa="+row.justification();}
}
