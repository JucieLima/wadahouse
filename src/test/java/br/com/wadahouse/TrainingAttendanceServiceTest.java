package br.com.wadahouse;

import br.com.wadahouse.model.*;
import br.com.wadahouse.repository.*;
import br.com.wadahouse.service.*;
import java.nio.file.Path;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import static org.assertj.core.api.Assertions.*;

class TrainingAttendanceServiceTest {
    @TempDir Path directory;
    ConfigurableApplicationContext context;
    TrainingClassService classes;
    TrainingSessionService lessons;
    ClassAttendanceService attendance;
    TrainingSessionRepository repo;
    JdbcTemplate jdbc;
    AcademicTime time;
    long teacher,otherTeacher;
    TrainingClass group,other;
    Student pupil,second;
    @BeforeEach void setup() {
        context=TestSupport.start(directory);TestSupport.loginDeveloper(context);
        classes=context.getBean(TrainingClassService.class);lessons=context.getBean(TrainingSessionService.class);attendance=context.getBean(ClassAttendanceService.class);
        repo=context.getBean(TrainingSessionRepository.class);jdbc=context.getBean(JdbcTemplate.class);time=context.getBean(AcademicTime.class);
        var users=context.getBean(UserRepository.class);
        teacher=users.insert("teacher42","Professor 42",TestSupport.HASH,Role.TEACHER,true,null);
        otherTeacher=users.insert("other42","Outro professor",TestSupport.HASH,Role.TEACHER,true,null);
        jdbc.update("UPDATE app_user SET must_change_password=0 WHERE role='TEACHER'");
        group=classes.save(new TrainingClass(null,"Turma 42","","Jiu-Jitsu","Livre",null,true,null,null));
        other=classes.save(new TrainingClass(null,"Outra 42","","Jiu-Jitsu","Livre",null,true,null,null));
        classes.assignTeacher(group.id(),teacher,true);classes.assignTeacher(other.id(),otherTeacher,true);
        pupil=context.getBean(StudentService.class).save(new Student(null,"Aluno 42","","",null,null,null,true));
        second=context.getBean(StudentService.class).save(new Student(null,"Aluno dois","","",null,null,null,true));
        classes.enroll(group.id(),pupil.id(),"");classes.enroll(group.id(),second.id(),"");
        // Explicit historical test fixture: these pupils were enrolled before the lesson, never production backfill.
        jdbc.update("UPDATE class_enrollment SET enrolled_at=?",time.now().minus(Duration.ofDays(3)).toString());
    }
    @AfterEach void stop(){if(context!=null)context.close();}
    TrainingSession create(long classId,LocalDate day,String start,String end) {return lessons.create(new TrainingSessionService.Draft(classId,day,LocalTime.parse(start),LocalTime.parse(end),classId==group.id()?teacher:otherTeacher,TrainingSession.Type.EXTRAORDINARY,null,"Treino autorizado",false),Set.of());}
    TrainingSession today(){return create(group.id(),time.today(),"00:00","00:01");}
    TrainingSession running(){var l=today();return lessons.start(l.id(),l.revision());}
    TrainingSession current(long id){return repo.find(id).orElseThrow();}
    ClassAttendance manual(TrainingSession l,long student,ClassAttendance.Status status){return attendance.recordManual(l.id(),current(l.id()).revision(),student,status,"Conferido pelo professor",false);}
    ClassAttendanceService.HistoryFilter history(Long student){return new ClassAttendanceService.HistoryFilter(time.today().minusDays(10),time.today().plusDays(30),null,null,student,null,null,null);}
    ClassSchedule schedule(long classId,LocalDate date,String start,String end){return classes.saveSchedule(null,classId,date.getDayOfWeek(),LocalTime.parse(start),LocalTime.parse(end));}

    AttendanceAutomationTest.MutableTime controlledTime(){
        var clock=new AttendanceAutomationTest.MutableTime();clock.at("19:00");
        org.springframework.test.util.ReflectionTestUtils.setField(attendance,"time",clock);org.springframework.test.util.ReflectionTestUtils.setField(lessons,"time",clock);time=clock;return clock;
    }
    @Test void teacherCanSaveLateStudentPresenceAfterCollectionWithoutExceptionalParticipation(){
        var clock=controlledTime();var l=create(group.id(),clock.today(),"19:00","20:00");lessons.start(l.id(),l.revision());clock.at("19:40");
        var late=context.getBean(StudentService.class).save(new Student(null,"Matriculado durante a aula","","",null,null,null,true));classes.enroll(group.id(),late.id(),"");
        jdbc.update("UPDATE class_enrollment SET enrolled_at=? WHERE student_id=?",clock.at(clock.today(),LocalTime.of(19,35)).toString(),late.id());
        context.getBean(AuthenticationService.class).login("teacher42",TestSupport.PASSWORD);
        assertThat(attendance.roster(l.id())).filteredOn(r->r.student().id().equals(late.id())).singleElement().satisfies(r->{assertThat(r.enrolled()).isTrue();assertThat(r.requiredForAbsence()).isFalse();});
        var edit=new TrainingSessionService.AttendanceEdit(late.id(),null,0,ClassAttendance.Status.PRESENT,"Participação conferida após matrícula");
        lessons.saveManagement(l.id(),current(l.id()).revision(),teacher,"","",List.of(edit),false);
        var record=repo.attendance(l.id(),late.id()).orElseThrow();assertThat(record.exceptional()).isFalse();assertThat(record.source()).isEqualTo(ClassAttendance.Source.MANUAL);assertThat(record.recordedBy()).isEqualTo(teacher);
        var stable=record;assertThatThrownBy(()->manual(l,late.id(),ClassAttendance.Status.PRESENT)).hasMessageContaining("já possui");assertThat(repo.attendance(l.id(),late.id())).contains(stable);
        TestSupport.loginDeveloper(context);assertThat(attendance.previewClose(l.id()).pending()).extracting(Student::id).containsExactlyInAnyOrder(pupil.id(),second.id());
        lessons.close(l.id(),current(l.id()).revision(),true,"Conferência do grupo inicial");assertThat(repo.attendance(l.id(),late.id())).contains(stable);
        clock.at("19:41");var after=context.getBean(StudentService.class).save(new Student(null,"Matrícula após encerramento","","",null,null,null,true));classes.enroll(group.id(),after.id(),"");
        jdbc.update("UPDATE class_enrollment SET enrolled_at=? WHERE student_id=?",clock.now().toString(),after.id());
        assertThat(attendance.roster(l.id())).extracting(r->r.student().id()).doesNotContain(after.id());assertThatThrownBy(()->manual(l,after.id(),ClassAttendance.Status.PRESENT)).hasMessageContaining("encerradas");
    }
    @Test void futureEnrollmentDoesNotAuthorizeCurrentManualPresenceOrEnterRoster(){
        var clock=controlledTime();var l=create(group.id(),clock.today(),"19:00","20:00");lessons.start(l.id(),l.revision());clock.at("19:10");
        var late=context.getBean(StudentService.class).save(new Student(null,"Matrícula futura","","",null,null,null,true));classes.enroll(group.id(),late.id(),"");
        jdbc.update("UPDATE class_enrollment SET enrolled_at=? WHERE student_id=?",clock.now().plusSeconds(1).toString(),late.id());
        assertThat(attendance.roster(l.id())).extracting(r->r.student().id()).doesNotContain(late.id());assertThatThrownBy(()->manual(l,late.id(),ClassAttendance.Status.PRESENT)).hasMessageContaining("matrícula vigente");assertThat(repo.attendance(l.id(),late.id())).isEmpty();
    }
    @Test void endedEnrollmentHasAnExclusiveEndBoundaryAndCannotAuthorizeNewPresence(){
        var clock=controlledTime();Instant end=clock.at(clock.today(),LocalTime.of(19,10));
        jdbc.update("UPDATE class_enrollment SET ended_at=?,status='ENDED' WHERE student_id=?",end.toString(),pupil.id());
        assertThat(repo.enrolledAt(group.id(),end.minusNanos(1))).contains(pupil.id());assertThat(repo.enrolledAt(group.id(),end)).doesNotContain(pupil.id());
        var l=create(group.id(),clock.today(),"19:00","20:00");lessons.start(l.id(),l.revision());clock.at("19:10");
        context.getBean(AuthenticationService.class).login("teacher42",TestSupport.PASSWORD);assertThatThrownBy(()->manual(l,pupil.id(),ClassAttendance.Status.PRESENT)).hasMessageContaining("matrícula vigente");assertThat(repo.attendance(l.id(),pupil.id())).isEmpty();
        var absence=manual(l,pupil.id(),ClassAttendance.Status.ABSENT);assertThat(absence.exceptional()).isFalse();
        lessons.close(l.id(),current(l.id()).revision(),true,"Frequência original conferida após encerrar matrícula");assertThat(repo.attendance(l.id(),pupil.id())).contains(absence);
    }
    @Test void managementSavesSubstituteJustificationsAndClosesPendingWithoutChangingClassTeacher() {
        var l=running();
        long independent=context.getBean(UserRepository.class).insert("independent","Professor sem turma",TestSupport.HASH,Role.TEACHER,true,null);
        var a=manual(l,pupil.id(),ClassAttendance.Status.PRESENT);
        jdbc.update("UPDATE class_attendance SET source='BIOMETRIC' WHERE id=?",a.id());
        var edit=new TrainingSessionService.AttendanceEdit(pupil.id(),a.id(),a.revision(),ClassAttendance.Status.PRESENT,"Participação conferida");
        var saved=lessons.saveManagement(l.id(),current(l.id()).revision(),independent,"Técnicas de defesa","Professor substituto",List.of(edit),false);
        assertThat(saved.teacherId()).isEqualTo(independent);
        assertThat(classes.teachers(group.id(),true)).anyMatch(t->t.assignment().userId()==teacher && t.assignment().responsible());
        assertThat(repo.attendance(l.id(),pupil.id()).orElseThrow().source()).isEqualTo(ClassAttendance.Source.BIOMETRIC);
        assertThat(repo.attendance(l.id(),second.id())).isEmpty();
        assertThat(lessons.management(l.id()).changes()).isEqualTo("Professor substituto");
        var justified=new TrainingSessionService.AttendanceEdit(second.id(),null,0,null,"Atestado apresentado");
        var closed=lessons.saveManagement(l.id(),saved.revision(),independent,saved.notes(),"Professor substituto",List.of(justified),true);
        assertThat(closed.status()).isEqualTo(TrainingSession.Status.COMPLETED);
        assertThat(repo.attendance(l.id())).hasSize(2);
        assertThat(repo.attendance(l.id(),second.id()).orElseThrow()).satisfies(r->{assertThat(r.status()).isEqualTo(ClassAttendance.Status.ABSENT);assertThat(r.justification()).isEqualTo("Atestado apresentado");});
        assertThat(repo.events(l.id())).extracting(AcademicEvent::action).contains("JUSTIFIED","DETAILS_UPDATED","COMPLETED");
    }
    @Test void managementRollsBackEntireDraftOnConcurrentReadingOrUnauthorizedCorrection() {
        var l=running();long revision=l.revision();
        manual(l,pupil.id(),ClassAttendance.Status.PRESENT);
        var missing=new TrainingSessionService.AttendanceEdit(second.id(),null,0,ClassAttendance.Status.ABSENT,"Lista conferida");
        assertThatThrownBy(()->lessons.saveManagement(l.id(),revision,otherTeacher,"Rascunho","Mudança",List.of(missing),false)).hasMessageContaining("alterada");
        assertThat(current(l.id()).teacherId()).isEqualTo(teacher);assertThat(repo.attendance(l.id(),second.id())).isEmpty();
        var a=repo.attendance(l.id(),pupil.id()).orElseThrow();
        context.getBean(AuthenticationService.class).login("teacher42",TestSupport.PASSWORD);
        var correction=new TrainingSessionService.AttendanceEdit(pupil.id(),a.id(),a.revision(),ClassAttendance.Status.ABSENT,"Correção sem autorização");
        long liveRevision=current(l.id()).revision();
        assertThatThrownBy(()->lessons.saveManagement(l.id(),liveRevision,otherTeacher,"Rascunho","",List.of(missing,correction),false)).isInstanceOf(SecurityException.class);
        assertThat(repo.attendance(l.id(),second.id())).isEmpty();assertThat(current(l.id()).teacherId()).isEqualTo(teacher);
    }
    @Test void substituteWithoutClassAssignmentManagesOnlyOwnLessons() {
        long substitute=context.getBean(UserRepository.class).insert("standalone","Professor sem turma",TestSupport.HASH,Role.TEACHER,true,null);
        jdbc.update("UPDATE app_user SET must_change_password=0 WHERE id=?",substitute);
        var own=lessons.create(new TrainingSessionService.Draft(group.id(),time.today(),LocalTime.of(0,0),LocalTime.of(0,1),substitute,TrainingSession.Type.EXTRAORDINARY,null,"Substituição",false),Set.of());
        var unrelated=create(group.id(),time.today().plusDays(1),"19:00","20:00");
        context.getBean(AuthenticationService.class).login("standalone",TestSupport.PASSWORD);
        assertThat(lessons.classOptions()).extracting(TrainingClass::id).contains(group.id());
        assertThat(lessons.list(new TrainingSessionService.Filter(time.today(),time.today().plusDays(1),group.id(),null,null))).extracting(r->r.session().id()).containsExactly(own.id());
        assertThatThrownBy(()->attendance.roster(unrelated.id())).isInstanceOf(SecurityException.class);
        assertThat(attendance.historyStudents()).extracting(Student::id).contains(pupil.id(),second.id());
        var live=lessons.start(own.id(),own.revision());manual(live,pupil.id(),ClassAttendance.Status.PRESENT);
        var closed=lessons.saveManagement(live.id(),current(live.id()).revision(),substitute,"Aula ministrada","",List.of(),true);
        assertThat(closed.status()).isEqualTo(TrainingSession.Status.COMPLETED);
        assertThat(attendance.history(history(null)).rows()).hasSize(2);
        assertThatThrownBy(()->classes.details(group.id())).isInstanceOf(SecurityException.class);
    }
    @Test void substituteCanConfirmActualInstructorAndCloseAtomicallyBeforeLosingScope() {
        long substitute=context.getBean(UserRepository.class).insert("temporary","Professor substituto",TestSupport.HASH,Role.TEACHER,true,null);
        jdbc.update("UPDATE app_user SET must_change_password=0 WHERE id=?",substitute);
        var lesson=lessons.create(new TrainingSessionService.Draft(group.id(),time.today(),LocalTime.of(0,0),LocalTime.of(0,1),substitute,TrainingSession.Type.EXTRAORDINARY,null,"Substituição",false),Set.of());
        context.getBean(AuthenticationService.class).login("temporary",TestSupport.PASSWORD);
        var live=lessons.start(lesson.id(),lesson.revision());
        var closed=lessons.saveManagement(live.id(),live.revision(),teacher,"Ministrante confirmado","Conferência final",List.of(),true);
        assertThat(closed.status()).isEqualTo(TrainingSession.Status.COMPLETED);assertThat(closed.teacherId()).isEqualTo(teacher);
        assertThat(repo.attendance(lesson.id())).hasSize(2);
        assertThatThrownBy(()->attendance.roster(lesson.id())).isInstanceOf(SecurityException.class);
    }
    @Test void additionalLessonsAcceptTeachersFromOtherClassesAndRequireReplacementOrigin() {
        var d=new TrainingSessionService.Draft(group.id(),time.today(),LocalTime.of(4,0),LocalTime.of(5,0),otherTeacher,TrainingSession.Type.EXTRAORDINARY,null,"Treino adicional",false);
        var l=lessons.create(d,Set.of());assertThat(l.teacherId()).isEqualTo(otherTeacher);
        assertThatThrownBy(()->lessons.create(new TrainingSessionService.Draft(group.id(),time.today(),LocalTime.of(6,0),LocalTime.of(7,0),teacher,TrainingSession.Type.REPLACEMENT,null,"Reposição",false),Set.of())).hasMessageContaining("origem");
    }
    @Test void generationIsExplicitIdempotentAndCancellationAndMoveKeepOrigin() {
        LocalDate day=time.today().plusDays(1);schedule(group.id(),day,"19:00","20:00");
        assertThat(lessons.generate(day,day,group.id()).created()).isEqualTo(1);
        var l=lessons.list(new TrainingSessionService.Filter(day,day,group.id(),null,null)).getFirst().session();
        assertThat(l.scheduleId()).isNotNull();assertThat(lessons.generate(day,day,group.id()).created()).isZero();
        lessons.reschedule(l.id(),l.revision(),new TrainingSessionService.Draft(group.id(),day.plusDays(1),LocalTime.of(18,0),LocalTime.of(19,0),teacher,TrainingSession.Type.REGULAR,null,"Reagendamento solicitado",false),Set.of());
        assertThat(lessons.generate(day,day,group.id()).created()).isZero();
        var moved=current(l.id());lessons.cancel(l.id(),moved.revision(),"Cancelada pelo gestor");
        assertThat(lessons.generate(day,day,group.id()).created()).isZero();
        assertThat(repo.events(l.id())).extracting(AcademicEvent::action).contains("GENERATED","RESCHEDULED","CANCELLED");
    }
    @Test void generationRespectsInactiveProgramsAndUnknownPast() {
        LocalDate day=time.today().plusDays(1);var s=schedule(group.id(),day,"19:00","20:00");classes.endSchedule(s.id());
        assertThat(lessons.generate(day,day,group.id()).created()).isZero();
        classes.applyScheduleAction(group.id(),Set.of(s.id()),TrainingClassService.ScheduleAction.ACTIVATE,Set.of());classes.setActive(group.id(),false);
        assertThat(lessons.generate(day,day,group.id()).created()).isZero();
        assertThatThrownBy(() -> lessons.generate(lessons.generationFloor().minusDays(1),day,group.id())).hasMessageContaining("Vigência histórica");
        assertThat(lessons.generate(day,day,other.id()).created()).isZero();
    }
    @Test void versionChangesDoNotRewriteGeneratedLessonsOrDuplicateLineage() {
        LocalDate day=time.today().plusDays(1);var s=schedule(group.id(),day,"19:00","20:00");lessons.generate(day,day,group.id());
        var old=lessons.list(new TrainingSessionService.Filter(day,day,null,null,null)).getFirst().session();
        classes.saveSchedule(s.id(),group.id(),day.getDayOfWeek(),LocalTime.of(20,0),LocalTime.of(21,0));
        assertThat(lessons.generate(day,day,group.id()).created()).isZero();
        assertThat(current(old.id())).isEqualTo(old);
        assertThat(lessons.list(new TrainingSessionService.Filter(day,day,null,null,null)).getFirst().programChanged()).isTrue();
    }
    @Test void generationUsesHistoricalValidityRatherThanLatestVersion() {
        LocalDate day=time.today().minusDays(2);var old=schedule(group.id(),day,"19:00","20:00");
        var newer=classes.saveSchedule(old.id(),group.id(),day.getDayOfWeek(),LocalTime.of(20,0),LocalTime.of(21,0));
        Instant baseline=time.at(day.minusDays(3),LocalTime.MIDNIGHT),boundary=time.at(day.plusDays(1),LocalTime.MIDNIGHT);
        // Establish known fixture intervals explicitly; the application never invents these dates.
        jdbc.update("UPDATE academic_calendar_epoch SET known_since=?",baseline.toString());
        jdbc.update("DELETE FROM academic_program_event");
        jdbc.update("UPDATE class_teacher SET assigned_at=?",baseline.toString());
        jdbc.update("INSERT INTO academic_program_event(kind,entity_id,active,occurred_at) VALUES('CLASS',?,1,?)",group.id(),baseline.toString());
        jdbc.update("INSERT INTO academic_program_event(kind,entity_id,active,occurred_at) VALUES('SCHEDULE',?,1,?)",old.id(),baseline.toString());
        jdbc.update("INSERT INTO academic_program_event(kind,entity_id,active,occurred_at) VALUES('SCHEDULE',?,0,?)",old.id(),boundary.toString());
        jdbc.update("INSERT INTO academic_program_event(kind,entity_id,active,occurred_at) VALUES('SCHEDULE',?,1,?)",newer.id(),boundary.toString());
        assertThat(lessons.generate(day,day,group.id()).created()).isEqualTo(1);
        var generated=lessons.list(new TrainingSessionService.Filter(day,day,null,null,null)).getFirst().session();
        assertThat(generated.scheduleId()).isEqualTo(old.id());assertThat(generated.start()).isEqualTo(LocalTime.of(19,0));
    }
    @Test void generationReportsConflictsAndRollsBackOnSqlFailure() {
        LocalDate day=time.today().plusDays(1);schedule(group.id(),day,"19:00","20:00");create(group.id(),day,"19:30","20:30");
        assertThat(lessons.generate(day,day,group.id()).conflicts()).isEqualTo(1);
        jdbc.execute("CREATE TRIGGER fail_generation BEFORE INSERT ON training_session_event WHEN NEW.action='GENERATED' BEGIN SELECT RAISE(ABORT,'test failure'); END");
        assertThatThrownBy(() -> lessons.generate(day.plusWeeks(1),day.plusWeeks(1),group.id())).isInstanceOf(RuntimeException.class);
        assertThat(lessons.list(new TrainingSessionService.Filter(day.plusWeeks(1),day.plusWeeks(1),null,null,null))).isEmpty();
    }
    @Test void createRescheduleReplacementAndStateTransitionsPreserveHistory() {
        var l=today();lessons.cancel(l.id(),l.revision(),"Professor indisponível");
        var draft=new TrainingSessionService.Draft(group.id(),time.today(),LocalTime.of(1,0),LocalTime.of(2,0),teacher,TrainingSession.Type.REPLACEMENT,l.id(),"Reposição combinada",false);
        var replacement=lessons.create(draft,Set.of());assertThat(replacement.id()).isNotEqualTo(l.id());assertThat(repo.attendance(replacement.id())).isEmpty();
        var extra=new TrainingSessionService.Draft(group.id(),time.today().plusDays(1),LocalTime.of(1,0),LocalTime.of(2,0),teacher,TrainingSession.Type.REPLACEMENT,l.id(),"Reposição adicional",false);
        assertThatThrownBy(() -> lessons.create(extra,Set.of())).hasMessageContaining("reposição adicional");
        assertThatThrownBy(() -> lessons.start(l.id(),current(l.id()).revision())).hasMessageContaining("programada");
        assertThatThrownBy(() -> lessons.create(new TrainingSessionService.Draft(group.id(),time.today(),LocalTime.NOON,LocalTime.of(13,0),teacher,TrainingSession.Type.REGULAR,null,"inválida",false),Set.of())).hasMessageContaining("geradas");
    }
    @Test void manualAttendanceRequiresRunningLessonReasonActivePupilAndUniqueKey() {
        var scheduled=today();assertThatThrownBy(() -> manual(scheduled,pupil.id(),ClassAttendance.Status.PRESENT)).hasMessageContaining("Inicie");
        var l=lessons.start(scheduled.id(),scheduled.revision());final var live=l;
        assertThatThrownBy(() -> attendance.recordManual(live.id(),live.revision(),pupil.id(),ClassAttendance.Status.PRESENT," ",false)).hasMessageContaining("justificativa");
        var a=manual(l,pupil.id(),ClassAttendance.Status.PRESENT);assertThat(a.source()).isEqualTo(ClassAttendance.Source.MANUAL);
        assertThatThrownBy(() -> manual(live,pupil.id(),ClassAttendance.Status.ABSENT)).hasMessageContaining("já possui");
        assertThatThrownBy(() -> jdbc.update("INSERT INTO class_attendance(session_id,student_id,status,source,recorded_at,recorded_by,justification,exceptional,updated_at) SELECT session_id,student_id,status,source,recorded_at,recorded_by,justification,exceptional,updated_at FROM class_attendance WHERE id=?",a.id())).isInstanceOf(RuntimeException.class);
        context.getBean(StudentService.class).deactivate(second.id());assertThatThrownBy(() -> manual(live,second.id(),ClassAttendance.Status.PRESENT)).hasMessageContaining("inativo");
    }
    @Test void exceptionalAttendanceRequiresAdminConfirmationAndCreatesNoEnrollment() {
        var l=create(other.id(),time.today(),"00:00","00:01");l=lessons.start(l.id(),l.revision());var live=l;
        assertThatThrownBy(() -> manual(live,pupil.id(),ClassAttendance.Status.PRESENT)).hasMessageContaining("excepcional");
        var a=attendance.recordManual(l.id(),l.revision(),pupil.id(),ClassAttendance.Status.PRESENT,"Visita autorizada",true);
        assertThat(a.exceptional()).isTrue();assertThat(classes.enrollments(other.id(),true)).isEmpty();
    }
    @Test void samePupilMayAttendTwoLessonsOnSameDay() {
        var l=running();manual(l,pupil.id(),ClassAttendance.Status.PRESENT);
        var next=create(group.id(),time.today(),"00:02","00:03");next=lessons.start(next.id(),next.revision());manual(next,pupil.id(),ClassAttendance.Status.PRESENT);
        assertThat(attendance.history(history(pupil.id())).rows()).hasSize(2);
    }
    @Test void closingExplicitlyMarksOnlyHistoricallyEligiblePendingAndDoesNotOverwritePresence() {
        var l=running();manual(l,pupil.id(),ClassAttendance.Status.PRESENT);
        var late=context.getBean(StudentService.class).save(new Student(null,"Matriculado depois","","",null,null,null,true));classes.enroll(group.id(),late.id(),"");
        var preview=attendance.previewClose(l.id());assertThat(preview.present()).isEqualTo(1);assertThat(preview.pending()).extracting(Student::id).containsExactly(second.id());
        var completed=lessons.close(l.id(),preview.session().revision(),true,"Fechamento conferido");assertThat(completed.status()).isEqualTo(TrainingSession.Status.COMPLETED);
        assertThat(repo.attendance(l.id())).hasSize(2);assertThat(repo.attendance(l.id(),pupil.id()).orElseThrow().status()).isEqualTo(ClassAttendance.Status.PRESENT);
        assertThat(repo.attendance(l.id(),late.id())).isEmpty();
        assertThatThrownBy(() -> lessons.start(l.id(),completed.revision())).hasMessageContaining("programada");
    }
    @Test void closingWithoutAbsenceKeepsMissingDataDistinctAndIndicatorsExplainDenominator() {
        var l=running();manual(l,pupil.id(),ClassAttendance.Status.PRESENT);
        lessons.close(l.id(),current(l.id()).revision(),false,"Conferência pendente");
        var h=attendance.history(history(null));assertThat(h.indicators().present()).isEqualTo(1);assertThat(h.indicators().absent()).isZero();assertThat(h.indicators().pending()).isEqualTo(1);assertThat(h.indicators().denominator()).isEqualTo(1);
        var future=create(group.id(),time.today().plusDays(1),"19:00","20:00");lessons.cancel(future.id(),future.revision(),"Cancelada");
        assertThat(attendance.history(history(null)).indicators()).isEqualTo(h.indicators());
    }
    @Test void completedLessonsRejectNewRecordsAndCorrections() {
        var l=running();var a=manual(l,pupil.id(),ClassAttendance.Status.PRESENT);
        var updated=attendance.correct(a.id(),a.revision(),ClassAttendance.Status.ABSENT,"Conferência comprovou ausência");
        assertThat(updated.revision()).isEqualTo(1);
        assertThatThrownBy(()->attendance.correct(a.id(),0,ClassAttendance.Status.PRESENT,"Obsoleto")).hasMessageContaining("alterada");
        lessons.close(l.id(),current(l.id()).revision(),false,"Encerramento definitivo");
        assertThatThrownBy(()->attendance.correct(a.id(),updated.revision(),ClassAttendance.Status.PRESENT,"Correção tardia")).hasMessageContaining("não permite");
        assertThatThrownBy(()->attendance.addHistorical(l.id(),current(l.id()).revision(),second.id(),ClassAttendance.Status.PRESENT,"Lista em papel",false)).hasMessageContaining("não aceitam");
        assertThat(repo.attendance(l.id())).hasSize(1);
    }
    @Test void rosterUsesEnrollmentAtLessonStartAndEndedEnrollmentHistory() {
        var enrollment=classes.enrollments(group.id(),true).stream().filter(e -> e.student().id().equals(pupil.id())).findFirst().orElseThrow().enrollment();
        classes.endEnrollment(enrollment.id());
        var past=create(group.id(),time.today().minusDays(1),"00:00","00:01");
        assertThat(attendance.roster(past.id())).extracting(r -> r.student().id()).contains(pupil.id());
        var future=create(group.id(),time.today().plusDays(1),"00:00","00:01");
        assertThat(attendance.roster(future.id())).extracting(r -> r.student().id()).doesNotContain(pupil.id());
    }
    @Test void staleClosingPreviewCannotMarkAbsencesAfterAnotherAttendance() {
        var l=running();var preview=attendance.previewClose(l.id());manual(l,pupil.id(),ClassAttendance.Status.PRESENT);
        assertThatThrownBy(() -> lessons.close(l.id(),preview.session().revision(),true,"Lista antiga")).hasMessageContaining("alterada");
        assertThat(current(l.id()).status()).isEqualTo(TrainingSession.Status.IN_PROGRESS);assertThat(repo.attendance(l.id())).hasSize(1);
    }
    @Test void writeFailureRollsBackAttendanceAuditAndSessionRevision() {
        var l=running();jdbc.execute("CREATE TRIGGER fail_attendance BEFORE INSERT ON attendance_event BEGIN SELECT RAISE(ABORT,'audit failure'); END");
        assertThatThrownBy(() -> manual(l,pupil.id(),ClassAttendance.Status.PRESENT)).isInstanceOf(RuntimeException.class);
        assertThat(repo.attendance(l.id())).isEmpty();assertThat(current(l.id()).revision()).isEqualTo(l.revision());
    }
    @Test void closingFailureRollsBackAllAbsencesAndState() {
        var l=running();jdbc.execute("CREATE TRIGGER fail_close BEFORE INSERT ON attendance_event WHEN NEW.student_id="+second.id()+" BEGIN SELECT RAISE(ABORT,'closure failure'); END");
        assertThatThrownBy(() -> lessons.close(l.id(),l.revision(),true,"Fechamento")).isInstanceOf(RuntimeException.class);
        assertThat(repo.attendance(l.id())).isEmpty();assertThat(current(l.id()).status()).isEqualTo(TrainingSession.Status.IN_PROGRESS);
    }
    @Test void teacherScopeCorrectionRestrictionsAndRevokedAssignmentAreEnforced() {
        var l=today();var denied=create(other.id(),time.today().plusDays(1),"19:00","20:00");
        context.getBean(AuthenticationService.class).login("teacher42",TestSupport.PASSWORD);
        assertThat(lessons.list(new TrainingSessionService.Filter(time.today(),time.today().plusDays(2),null,null,null))).extracting(r -> r.session().id()).containsExactly(l.id());
        assertThatThrownBy(() -> attendance.roster(denied.id())).isInstanceOf(SecurityException.class);
        var live=lessons.start(l.id(),l.revision());var a=manual(live,pupil.id(),ClassAttendance.Status.PRESENT);
        assertThatThrownBy(() -> attendance.correct(a.id(),a.revision(),ClassAttendance.Status.ABSENT,"Negado")).isInstanceOf(SecurityException.class);
        assertThatThrownBy(() -> lessons.generate(time.today(),time.today(),null)).isInstanceOf(SecurityException.class);
        jdbc.update("UPDATE class_teacher SET ended_at=? WHERE user_id=?",time.now().toString(),teacher);
        assertThat(attendance.previewClose(l.id()).session().id()).isEqualTo(l.id());
        assertThatThrownBy(() -> attendance.roster(denied.id())).isInstanceOf(SecurityException.class);
    }
    @Test void studentAndExpiredSessionCannotWriteAndLiveRoleIsRechecked() {
        var l=running();jdbc.update("UPDATE app_user SET role='STUDENT' WHERE username='jucie'");
        assertThatThrownBy(() -> attendance.recordManual(l.id(),l.revision(),pupil.id(),ClassAttendance.Status.PRESENT,"Negado",true)).isInstanceOf(SecurityException.class);
        context.getBean(SessionService.class).logout();assertThatThrownBy(() -> lessons.list(new TrainingSessionService.Filter(time.today(),time.today(),null,null,null))).isInstanceOf(IllegalStateException.class);
    }
    @org.junit.jupiter.api.Tag("concurrency")
    @Test void concurrentRegistrationsAcrossContextsProduceOneRecord() throws Exception {
        var l=running();try(var otherContext=TestSupport.start(directory)) {
            TestSupport.loginDeveloper(otherContext);var secondService=otherContext.getBean(ClassAttendanceService.class);
            var pool=Executors.newFixedThreadPool(2);var gate=new CountDownLatch(1);
            try {
                Callable<Boolean> first=() -> {gate.await();try{attendance.recordManual(l.id(),l.revision(),pupil.id(),ClassAttendance.Status.PRESENT,"Primeiro",false);return true;}catch(IllegalArgumentException|IllegalStateException e){return false;}};
                Callable<Boolean> secondAttempt=() -> {gate.await();try{secondService.recordManual(l.id(),l.revision(),pupil.id(),ClassAttendance.Status.PRESENT,"Segundo",false);return true;}catch(IllegalArgumentException|IllegalStateException e){return false;}};
                var a=pool.submit(first);var b=pool.submit(secondAttempt);gate.countDown();assertThat(List.of(a.get(15,TimeUnit.SECONDS),b.get(15,TimeUnit.SECONDS))).containsExactlyInAnyOrder(true,false);
                assertThat(repo.attendance(l.id())).hasSize(1);assertThat(repo.events(l.id()).stream().filter(e -> e.action().equals("RECORDED"))).hasSize(1);
            }finally{pool.shutdownNow();}
        }
    }
    @Test void revokedPermissionDuringWriteRollsBackEverything() {
        var l=running();
        jdbc.execute("CREATE TRIGGER revoke_attendance AFTER INSERT ON class_attendance BEGIN UPDATE app_user SET role='STUDENT' WHERE username='jucie'; END");
        assertThatThrownBy(() -> manual(l,pupil.id(),ClassAttendance.Status.PRESENT)).isInstanceOf(SecurityException.class);
        assertThat(repo.attendance(l.id())).isEmpty();assertThat(current(l.id()).revision()).isEqualTo(l.revision());
        assertThat(context.getBean(AuthorizationService.class).currentUser().role()).isEqualTo(Role.DEVELOPER);
    }
    @Test void logoutBeforeCommitRollsBackAttendance() {
        var l=running();var auth=org.mockito.Mockito.spy(context.getBean(AuthorizationService.class));
        var calls=new java.util.concurrent.atomic.AtomicInteger();
        org.mockito.Mockito.doAnswer(invocation -> {if(calls.incrementAndGet()==3)context.getBean(SessionService.class).logout();return invocation.callRealMethod();})
            .when(auth).require(Permission.RECORD_ATTENDANCE);
        var operations=new AcademicOperations(context.getBean(TrainingClassRepository.class),repo,auth,context.getBean(SessionService.class),context.getBean(org.springframework.transaction.PlatformTransactionManager.class));
        var service=new ClassAttendanceService(repo,context.getBean(StudentRepository.class),context.getBean(UserRepository.class),operations,time,context.getBean(StudentBiometricRepository.class),context.getBean(AttendanceAutomationRepository.class));
        assertThatThrownBy(() -> service.recordManual(l.id(),l.revision(),pupil.id(),ClassAttendance.Status.PRESENT,"Conferido",false)).isInstanceOf(IllegalStateException.class);
        assertThat(repo.attendance(l.id())).isEmpty();assertThat(current(l.id()).revision()).isEqualTo(l.revision());
    }
    @Test void futureLessonsCannotStartAndClosedAndCancelledLessonsRejectOrdinaryRecords() {
        var future=create(group.id(),time.today().plusDays(1),"19:00","20:00");
        assertThatThrownBy(() -> lessons.start(future.id(),future.revision())).hasMessageContaining("futura");
        lessons.cancel(future.id(),future.revision(),"Cancelamento");
        assertThatThrownBy(() -> manual(future,pupil.id(),ClassAttendance.Status.PRESENT)).hasMessageContaining("cancelada");
        var live=running();lessons.close(live.id(),live.revision(),false,"Encerrada");
        assertThatThrownBy(() -> manual(live,pupil.id(),ClassAttendance.Status.PRESENT)).hasMessageContaining("encerradas");
    }
    @Test void concreteConflictsRequireSpecificConfirmationAndCannotOverlapSameClass() {
        LocalDate day=time.today().plusDays(1);var first=create(group.id(),day,"19:00","20:00");
        assertThatThrownBy(() -> create(group.id(),day,"19:30","20:30")).hasMessageContaining("mesma turma");
        var draft=new TrainingSessionService.Draft(other.id(),day,LocalTime.of(19,0),LocalTime.of(20,0),otherTeacher,TrainingSession.Type.EXTRAORDINARY,null,"Treino paralelo",false);
        assertThatThrownBy(() -> lessons.create(draft,Set.of())).isInstanceOf(TrainingSessionService.Conflict.class);
        assertThat(lessons.create(draft,Set.of(first.id())).id()).isPositive();
    }
    @Test void generationWorksForIdentifiersBeyondBoxedLongCache() {
        jdbc.update("UPDATE sqlite_sequence SET seq=200 WHERE name='training_class'");
        var high=classes.save(new TrainingClass(null,"Identificador alto","","","",null,true,null,null));
        classes.assignTeacher(high.id(),teacher,true);LocalDate day=time.today().plusDays(1);schedule(high.id(),day,"18:00","19:00");
        assertThat(high.id()).isGreaterThan(127);assertThat(lessons.generate(day,day,Long.valueOf(high.id().toString())).created()).isEqualTo(1);
    }
    @Test void migrationIsIdempotentAndPreservesLessonsAndAcademicRows() {
        var l=running();manual(l,pupil.id(),ClassAttendance.Status.PRESENT);Instant epoch=context.getBean(AcademicProgramRepository.class).knownSince();
        context.close();context=TestSupport.start(directory);TestSupport.loginDeveloper(context);
        assertThat(context.getBean(TrainingSessionRepository.class).attendance(l.id())).hasSize(1);
        assertThat(context.getBean(AcademicProgramRepository.class).knownSince()).isEqualTo(epoch);
        assertThat(context.getBean(TrainingClassService.class).details(group.id()).trainingClass().name()).isEqualTo("Turma 42");
    }
}
