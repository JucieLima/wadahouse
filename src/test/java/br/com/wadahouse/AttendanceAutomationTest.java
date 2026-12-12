package br.com.wadahouse;

import br.com.wadahouse.model.*;
import br.com.wadahouse.repository.*;
import br.com.wadahouse.service.*;
import br.com.wadahouse.view.TerminalScreenPlacement;
import java.nio.file.Path;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import javafx.geometry.Rectangle2D;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.test.util.ReflectionTestUtils;
import static org.assertj.core.api.Assertions.*;

class AttendanceAutomationTest {
    @TempDir Path directory;
    BiometricAttendanceMonitorTest f;
    MutableTime clock;
    AttendanceAutomationRepository repository;
    SessionAutomationService lifecycle;
    OperationalAvailability availability;
    static class MutableTime extends AcademicTime {
        volatile Instant instant;
        MutableTime(){super("America/Fortaleza");instant=at(LocalDate.of(2030,6,10),LocalTime.of(18,44));}
        long monotonicOffset;
        @Override public Instant now(){return instant;}
        @Override public long monotonicNanos(){return Duration.between(Instant.parse("2030-01-01T00:00:00Z"),instant).toNanos()+monotonicOffset;}
        @Override public LocalDate today(){return date(now());}
        void at(String time){instant=at(today(),LocalTime.parse(time));}
    }
    @BeforeEach void setup(){
        f=new BiometricAttendanceMonitorTest();f.directory=directory;f.setup();clock=new MutableTime();f.time=clock;
        repository=f.context.getBean(AttendanceAutomationRepository.class);lifecycle=f.context.getBean(SessionAutomationService.class);availability=f.context.getBean(OperationalAvailability.class);
        for(Object service:List.of(f.attendance,f.sessions,f.monitor,lifecycle,availability,f.context.getBean(AutomaticBiometricCoordinator.class)))ReflectionTestUtils.setField(service,"time",clock);
    }
    @AfterEach void stop()throws Exception{f.shutdown();}
    TrainingSession lesson(){return f.create(f.group.id(),"19:00","20:00");}
    void tickAt(String time){clock.at(time);ReflectionTestUtils.setField(lifecycle,"previous",clock.now().minusSeconds(1));ReflectionTestUtils.setField(lifecycle,"previousMonotonic",clock.monotonicNanos()-1_000_000_000L);lifecycle.tick();}
    void prove(TrainingSession lesson){
        var window=CollectionWindow.of(lesson,clock,repository.tolerance());
        // This is fixture history, not a live capture: persist every original cycle in one setup commit.
        synchronized(availability){new org.springframework.transaction.support.TransactionTemplate(f.context.getBean(org.springframework.transaction.PlatformTransactionManager.class))
            .executeWithoutResult(tx->{for(Instant from=window.from();from.isBefore(window.through());){var end=from.plusSeconds(30);if(end.isAfter(window.through()))end=window.through();availability.confirmed(from,end);from=end;}});}
    }
    TrainingClass otherClass(){
        var c=f.classes.save(new TrainingClass(null,"Segunda turma","","Jiu-Jitsu","Livre",null,true,null,null));f.classes.assignTeacher(c.id(),f.teacher,true);f.classes.enroll(c.id(),f.pupil.id(),"");
        return c;
    }
    TrainingSession overlapping(TrainingClass c,String start,String end){return f.sessions.create(new TrainingSessionService.Draft(c.id(),clock.today(),LocalTime.parse(start),LocalTime.parse(end),f.teacher,TrainingSession.Type.EXTRAORDINARY,null,"Sobreposição conferida",false),new HashSet<>(f.repo.sessions(clock.today(),clock.today()).stream().map(TrainingSession::id).toList()));}
    TrainingSession typedLesson(TrainingSession.Type type){
        TrainingSession lesson;
        if(type==TrainingSession.Type.REGULAR){
            f.classes.saveSchedule(null,f.group.id(),clock.today().getDayOfWeek(),LocalTime.of(9,40),LocalTime.of(9,50));
            assertThat(f.sessions.generate(clock.today(),clock.today(),f.group.id()).created()).isEqualTo(1);
            lesson=f.repo.openSessions().getFirst();
        }else{
            var original=f.create(f.group.id(),"09:40","09:50");
            if(type==TrainingSession.Type.REPLACEMENT){
                f.sessions.cancel(original.id(),original.revision(),"Origem cancelada para reposição");
                lesson=f.sessions.create(new TrainingSessionService.Draft(f.group.id(),clock.today(),LocalTime.of(9,40),LocalTime.of(9,50),f.teacher,type,original.id(),"Reposição autorizada",false),Set.of());
            }else lesson=original;
        }
        return lesson;
    }
    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.EnumSource(TrainingSession.Type.class)
    void completeAttendanceClosesAtEndForEveryLessonTypeWithoutAbsenceCoverage(TrainingSession.Type type){
        TrainingSession lesson=typedLesson(type);
        var second=f.context.getBean(StudentService.class).save(new Student(null,"Segundo aluno da aula regular","","",null,null,null,true));f.classes.enroll(f.group.id(),second.id(),"");
        clock.at("09:24");lifecycle.reconcile();tickAt("09:40");
        for(long pupil:List.of(f.pupil.id(),second.id()))f.attendance.recordManual(lesson.id(),f.current(lesson.id()).revision(),pupil,ClassAttendance.Status.PRESENT,"Presença já conferida",false);
        tickAt("09:50");tickAt("10:22");
        assertThat(f.current(lesson.id()).status()).isEqualTo(TrainingSession.Status.COMPLETED);
        assertThat(f.repo.attendance(lesson.id())).hasSize(2).allMatch(a->a.status()==ClassAttendance.Status.PRESENT);
        assertThat(f.repo.events(lesson.id())).filteredOn(e->e.action().equals("COMPLETED")).hasSize(1);
    }
    @Test void definingLastRequiredAttendanceReevaluatesMissingCoverageNotice(){
        var l=lesson();tickAt("19:00");tickAt("20:00");
        assertThat(f.current(l.id()).status()).isEqualTo(TrainingSession.Status.IN_PROGRESS);
        clock.at("20:00:01");f.attendance.recordManual(l.id(),f.current(l.id()).revision(),f.pupil.id(),ClassAttendance.Status.PRESENT,"Lista conferida",false);
        tickAt("20:00:02");assertThat(f.current(l.id()).status()).isEqualTo(TrainingSession.Status.COMPLETED);
        assertThat(repository.notices()).noneMatch(n->Objects.equals(n.sessionId(),l.id()));
    }
    void enrollmentAt(long pupil,String at){f.jdbc.update("UPDATE class_enrollment SET enrolled_at=? WHERE class_id=? AND student_id=?",clock.at(clock.today(),LocalTime.parse(at)).toString(),f.group.id(),pupil);}
    void present(TrainingSession l){f.attendance.recordManual(l.id(),f.current(l.id()).revision(),f.pupil.id(),ClassAttendance.Status.PRESENT,"Presença conferida",false);}
    @Test void lateBiometricPresenceAndUnrecordedLateStudentDoNotBecomeAutomaticAbsences(){
        var l=lesson();tickAt("19:00");enrollmentAt(f.pupil.id(),"19:05");
        var required=f.context.getBean(StudentService.class).save(new Student(null,"Matriculado desde o início","","",null,null,null,true));f.classes.enroll(f.group.id(),required.id(),"");enrollmentAt(required.id(),"18:00");
        var optional=f.context.getBean(StudentService.class).save(new Student(null,"Matrícula tardia sem participação","","",null,null,null,true));f.classes.enroll(f.group.id(),optional.id(),"");enrollmentAt(optional.id(),"19:06");
        clock.at("19:10");f.attendance.recordManual(l.id(),f.current(l.id()).revision(),required.id(),ClassAttendance.Status.PRESENT,"Lista inicial conferida",false);
        f.start(null);f.scan(900001);f.result(ClassAttendanceService.BiometricStatus.RECORDED);f.waitFor(()->f.captures.get()==2);f.scan(900001);f.result(ClassAttendanceService.BiometricStatus.ALREADY_PRESENT);f.monitor.stop().join();
        assertThat(f.attendance.roster(l.id())).filteredOn(r->r.student().id().equals(f.pupil.id())).singleElement().satisfies(r->{assertThat(r.enrolled()).isTrue();assertThat(r.requiredForAbsence()).isFalse();});
        assertThat(f.attendance.previewClose(l.id()).pending()).isEmpty();tickAt("20:00");
        assertThat(f.current(l.id()).status()).isEqualTo(TrainingSession.Status.COMPLETED);assertThat(f.repo.attendance(l.id())).hasSize(2);assertThat(f.repo.attendance(l.id(),optional.id())).isEmpty();
    }
    @org.junit.jupiter.params.ParameterizedTest @org.junit.jupiter.params.provider.ValueSource(longs={-1,0,1})
    void biometricEligibilityUsesExactEnrollmentBoundary(long nanos){
        var l=lesson();tickAt("19:00");enrollmentAt(f.pupil.id(),"19:05");clock.at("19:05");clock.instant=clock.now().plusNanos(nanos);
        f.start(l.id());f.scan(900001);f.result(nanos<0?ClassAttendanceService.BiometricStatus.NO_ENROLLMENT:ClassAttendanceService.BiometricStatus.RECORDED);
        assertThat(f.repo.attendance(l.id())).hasSize(nanos<0?0:1);
    }
    @Test void processingAfterEnrollmentCannotBackdateEligibilityOfEarlierIdentification(){
        var l=lesson();tickAt("19:00");enrollmentAt(f.pupil.id(),"19:05");clock.at("19:04:59");f.start(null);
        org.mockito.Mockito.when(f.reader.information()).thenAnswer(i->{clock.at("19:06");return CompletableFuture.completedFuture(new br.com.wadahouse.service.biometric.BiometricReader.Information("Leitor de teste","test","mock-43"));});
        f.scan(900001);f.result(ClassAttendanceService.BiometricStatus.NO_ENROLLMENT);assertThat(f.repo.attendance(l.id())).isEmpty();
    }
    @Test void pendingLateEnrollmentUsesOriginalIdentificationEvenAfterEnrollmentEnds(){
        var l=lesson();var other=otherClass();var second=overlapping(other,"19:00","20:00");tickAt("19:00");
        f.jdbc.update("UPDATE class_enrollment SET enrolled_at=? WHERE student_id=?",clock.at(clock.today(),LocalTime.of(19,5)).toString(),f.pupil.id());
        clock.at("19:10");f.start(null);f.scan(900001);f.result(ClassAttendanceService.BiometricStatus.AMBIGUOUS);f.monitor.stop().join();
        var pending=repository.pending().getFirst();f.jdbc.update("UPDATE class_enrollment SET ended_at=?,status='ENDED' WHERE student_id=?",clock.at(clock.today(),LocalTime.of(19,11)).toString(),f.pupil.id());
        clock.at("19:45");assertThat(f.attendance.resolveIdentification(pending.id(),second.id(),"Atribuição conferida pelo professor").status()).isEqualTo(ClassAttendanceService.BiometricStatus.RECORDED);
        assertThat(f.repo.attendance(l.id())).isEmpty();assertThat(f.repo.attendance(second.id())).hasSize(1);
    }
    @Test void definedAbsenceIsPreservedAndReaderOutageAloneDoesNotBlockCompletion(){
        var l=lesson();tickAt("19:00");f.attendance.recordManual(l.id(),f.current(l.id()).revision(),f.pupil.id(),ClassAttendance.Status.ABSENT,"Falta já conferida",false);
        var original=f.repo.attendance(l.id());clock.at("19:20");availability.interrupted("USB desconectado");tickAt("20:00");
        assertThat(f.current(l.id()).status()).isEqualTo(TrainingSession.Status.COMPLETED);assertThat(f.repo.attendance(l.id())).isEqualTo(original);
    }
    @Test void emptyEligibleCohortClosesExplicitlyWithoutManufacturingAbsences(){
        var l=lesson();tickAt("19:00");enrollmentAt(f.pupil.id(),"19:05");tickAt("20:00");
        assertThat(f.current(l.id()).status()).isEqualTo(TrainingSession.Status.COMPLETED);assertThat(f.repo.attendance(l.id())).isEmpty();
        assertThat(f.jdbc.queryForObject("SELECT detail FROM attendance_automation_event WHERE session_id=? AND action='SYSTEM_COMPLETED'",String.class,l.id())).contains("Nenhum aluno ativo matriculado no início");
    }
    @Test void invalidEnrollmentTimestampFailsClosedInsteadOfBecomingAnEmptyCohort(){
        var l=lesson();tickAt("19:00");f.jdbc.update("UPDATE class_enrollment SET enrolled_at='invalid' WHERE student_id=?",f.pupil.id());
        assertThatThrownBy(()->tickAt("20:00")).isInstanceOf(java.time.format.DateTimeParseException.class);
        assertThat(f.current(l.id()).status()).isEqualTo(TrainingSession.Status.IN_PROGRESS);assertThat(f.repo.attendance(l.id())).isEmpty();assertThat(repository.notices()).anyMatch(n->n.message().contains("AUTOMATION_FAILURE"));
    }
    @org.junit.jupiter.params.ParameterizedTest @org.junit.jupiter.params.provider.ValueSource(strings={"20:00","18:59"})
    void significantClockJumpBlocksEvenCompleteAttendanceAndIsDiagnosedOnce(String target){
        var l=lesson();tickAt("19:00");present(l);long before=clock.monotonicNanos();clock.at(target);clock.monotonicOffset+=before+1_000_000_000L-clock.monotonicNanos();lifecycle.tick();
        assertThat(f.current(l.id()).status()).isEqualTo(TrainingSession.Status.IN_PROGRESS);assertThat(repository.notices()).singleElement().satisfies(n->assertThat(n.message()).contains("CLOCK_DISCONTINUITY","monotônico"));
        tickAt("20:01");assertThat(f.jdbc.queryForObject("SELECT count(*) FROM attendance_automation_event WHERE session_id=? AND action='AUTOMATION_BLOCKED'",Integer.class,l.id())).isEqualTo(1);
    }
    @Test void schedulerInterruptionAndRestartStillBlockWhenAttendanceIsComplete(){
        var l=lesson();tickAt("19:00");present(l);clock.at("20:00");lifecycle.tick();
        assertThat(f.current(l.id()).status()).isEqualTo(TrainingSession.Status.IN_PROGRESS);assertThat(repository.notices()).anyMatch(n->n.message().contains("SCHEDULER_GAP"));
        var restarted=new SessionAutomationService(f.repo,repository,f.context.getBean(AcademicOperations.class),clock,availability,f.attendance);restarted.reconcile();restarted.tick();
        assertThat(f.current(l.id()).status()).isEqualTo(TrainingSession.Status.IN_PROGRESS);assertThat(repository.notices()).anyMatch(n->n.message().contains("RESTART"));
    }
    @Test void pendingAssignmentBlocksCompleteAttendanceUntilResolved(){
        var l=lesson();var other=overlapping(otherClass(),"19:00","20:00");tickAt("19:00");present(l);present(other);
        long pending=repository.pend(f.pupil.id(),f.pupil.fullName(),"mock-43",900001,clock.now(),List.of(l.id(),other.id()));tickAt("20:00");tickAt("20:00:01");
        assertThat(f.current(l.id()).status()).isEqualTo(TrainingSession.Status.IN_PROGRESS);assertThat(repository.notices()).anyMatch(n->n.message().contains("PENDING_IDENTIFICATION"));
        f.attendance.resolveIdentification(pending,l.id(),"Identificação conferida com a presença existente");tickAt("20:00:02");
        assertThat(f.current(l.id()).status()).isEqualTo(TrainingSession.Status.COMPLETED);assertThat(f.current(other.id()).status()).isEqualTo(TrainingSession.Status.COMPLETED);assertThat(f.repo.attendance(l.id())).hasSize(1);
    }
    @Test void temporalIntegrityFailureInCaptureCannotBeIgnoredBecauseAttendanceIsComplete(){
        var l=lesson();tickAt("19:00");present(l);availability.confirmed(clock.now(),clock.now().minusSeconds(1));tickAt("20:00");
        assertThat(f.current(l.id()).status()).isEqualTo(TrainingSession.Status.IN_PROGRESS);assertThat(repository.notices()).anyMatch(n->n.message().contains("TEMPORAL_INTEGRITY"));
    }
    @Test void startsAtScheduledTimeWithoutGuiAndIsIdempotent(){
        var l=lesson();lifecycle.reconcile();tickAt("18:59:59");assertThat(f.current(l.id()).status()).isEqualTo(TrainingSession.Status.SCHEDULED);
        f.context.getBean(AuthenticationService.class).logout();tickAt("19:00");tickAt("19:00:01");
        assertThat(f.current(l.id()).status()).isEqualTo(TrainingSession.Status.IN_PROGRESS);
        assertThat(f.repo.events(l.id())).filteredOn(e->e.action().equals("SYSTEM_STARTED")).hasSize(1);
    }
    @Test void advanceCaptureDoesNotStartLessonAndDuplicateDoesNotChangeAudit(){
        var l=lesson();clock.at("18:45");f.start(null);f.scan(900001);f.result(ClassAttendanceService.BiometricStatus.RECORDED);
        assertThat(f.current(l.id()).status()).isEqualTo(TrainingSession.Status.SCHEDULED);
        f.waitFor(()->f.captures.get()==2);f.scan(900001);f.result(ClassAttendanceService.BiometricStatus.ALREADY_PRESENT);
        assertThat(f.repo.attendance(l.id())).hasSize(1);assertThat(f.repo.events(l.id())).filteredOn(e->e.studentId()!=null).hasSize(1);
    }
    @Test void inclusiveWindowUsesExactFractionalPrecision(){
        var l=f.create(f.group.id(),"19:00","20:01");var window=CollectionWindow.of(l,clock,33);
        assertThat(window.through()).isEqualTo(clock.at(l.date(),LocalTime.of(19,20,7,800_000_000)));
        assertThat(window.contains(window.from())).isTrue();assertThat(window.contains(window.through())).isTrue();
        assertThat(window.contains(window.from().minusNanos(1))).isFalse();assertThat(window.contains(window.through().plusNanos(1))).isFalse();
        assertThat(CollectionWindow.of(l,clock,50).through()).isEqualTo(clock.at(l.date(),LocalTime.of(19,30,30)));
    }
    @Test void outsideWindowCannotWriteEvenToFixedLesson(){
        var l=lesson();clock.at("18:44:59.999999999");assertThatThrownBy(()->f.monitor.start(l.id())).isInstanceOf(IllegalArgumentException.class);
        f.start(null);f.scan(900001);f.result(ClassAttendanceService.BiometricStatus.NO_LESSON);assertThat(f.repo.attendance(l.id())).isEmpty();
    }
    @Test void exactlyFinalBoundaryIsAcceptedButNextNanosecondIsNot(){
        var l=lesson();clock.at("19:30");f.start(null);f.scan(900001);f.result(ClassAttendanceService.BiometricStatus.RECORDED);
        f.waitFor(()->f.captures.get()==2);clock.instant=clock.now().plusNanos(1);f.scan(900001);f.result(ClassAttendanceService.BiometricStatus.NO_LESSON);assertThat(f.repo.attendance(l.id())).hasSize(1);
    }
    @Test void latestStartWinsIncludingUpcomingLesson(){
        var old=f.create(f.group.id(),"18:00","19:00");repository.tolerance(100);
        var next=overlapping(otherClass(),"19:00","20:00");clock.at("18:50");f.start(null);f.scan(900001);f.result(ClassAttendanceService.BiometricStatus.RECORDED);
        assertThat(f.repo.attendance(old.id())).isEmpty();assertThat(f.repo.attendance(next.id())).hasSize(1);
    }
    @Test void tiesPersistAcrossRestartAndResolveWithoutRecapture()throws Exception{
        var l=lesson();var second=overlapping(otherClass(),"19:00","20:00");clock.at("18:50");f.start(null);f.scan(900001);f.result(ClassAttendanceService.BiometricStatus.AMBIGUOUS);
        var pending=repository.pending().getFirst();assertThat(pending.candidates()).containsExactlyInAnyOrder(l.id(),second.id());
        f.waitFor(()->f.captures.get()==2);f.scan(900001);f.waitFor(()->repository.pending().size()==1);f.monitor.stop().join();
        try(var restarted=TestSupport.start(directory)){
            TestSupport.loginDeveloper(restarted);var stored=restarted.getBean(AttendanceAutomationRepository.class);assertThat(stored.pending()).hasSize(1);
            var service=restarted.getBean(ClassAttendanceService.class);ReflectionTestUtils.setField(service,"time",clock);
            var result=service.resolveIdentification(pending.id(),second.id(),"Conferência do professor");assertThat(result.status()).isEqualTo(ClassAttendanceService.BiometricStatus.RECORDED);
            assertThat(stored.pending()).isEmpty();assertThat(f.repo.attendance(l.id())).isEmpty();assertThat(f.repo.attendance(second.id())).hasSize(1);
            assertThatThrownBy(()->service.resolveIdentification(pending.id(),l.id(),"Repetição")).hasMessageContaining("resolvida");
        }
    }
    @Test void pendingIdentificationPreventsAutomaticAndManualClosing(){
        var l=lesson();overlapping(otherClass(),"19:00","20:00");clock.at("18:50");f.start(null);f.scan(900001);f.result(ClassAttendanceService.BiometricStatus.AMBIGUOUS);f.monitor.stop().join();
        tickAt("19:00");prove(l);tickAt("20:00");
        assertThat(f.current(l.id()).status()).isEqualTo(TrainingSession.Status.IN_PROGRESS);assertThat(f.repo.attendance(l.id())).isEmpty();
        assertThatThrownBy(()->f.sessions.close(l.id(),f.current(l.id()).revision(),true,"Conferência")).hasMessageContaining("pendentes");
    }
    @Test void reliableCollectionClosesWithAbsencesInOneTransaction(){
        var l=lesson();tickAt("19:00");f.attendance.recordManual(l.id(),f.current(l.id()).revision(),f.pupil.id(),ClassAttendance.Status.PRESENT,"Presença conferida",false);
        var absent=f.context.getBean(StudentService.class).save(new Student(null,"Ausente elegível","","",null,null,null,true));f.classes.enroll(f.group.id(),absent.id(),"");
        prove(l);tickAt("20:00");tickAt("20:00:01");
        assertThat(f.current(l.id()).status()).isEqualTo(TrainingSession.Status.COMPLETED);
        assertThat(f.repo.attendance(l.id(),f.pupil.id()).orElseThrow().status()).isEqualTo(ClassAttendance.Status.PRESENT);
        assertThat(f.repo.attendance(l.id(),absent.id()).orElseThrow().status()).isEqualTo(ClassAttendance.Status.ABSENT);
        assertThat(f.repo.events(l.id())).filteredOn(e->e.action().equals("COMPLETED")).hasSize(1);
        assertThatThrownBy(()->f.attendance.recordManual(l.id(),f.current(l.id()).revision(),f.pupil.id(),ClassAttendance.Status.PRESENT,"Tardia",false)).isInstanceOf(IllegalArgumentException.class);
    }
    @Test void missingTelemetryNeverCreatesAbsencesOrClosesAndNoticeIsDeduplicated(){
        var l=lesson();tickAt("19:00");tickAt("20:00");tickAt("20:00:01");
        assertThat(f.current(l.id()).status()).isEqualTo(TrainingSession.Status.IN_PROGRESS);assertThat(f.repo.attendance(l.id())).isEmpty();assertThat(repository.notices()).hasSize(1);
    }
    @Test void anyReaderOutageVetoesOtherwiseCompleteCoverage(){
        var l=lesson();tickAt("19:00");prove(l);clock.at("19:10");availability.interrupted("USB desconectado");tickAt("20:00");
        assertThat(f.current(l.id()).status()).isEqualTo(TrainingSession.Status.IN_PROGRESS);assertThat(f.repo.attendance(l.id())).isEmpty();
    }
    @Test void unobservedGapAndStalledCaptureDoNotProveCoverage(){
        var l=lesson();var w=CollectionWindow.of(l,clock,50);
        availability.confirmed(w.from(),w.from().plusSeconds(30));availability.confirmed(w.from().plusSeconds(34),w.through());
        assertThat(availability.covers(w)).isFalse();
        availability.confirmed(w.from(),w.through());assertThat(availability.covers(w)).isFalse();
    }
    @Test void restartCannotReuseOldAvailabilityAndDoesNotReplayTransitions(){
        var l=lesson();tickAt("19:00");prove(l);clock.at("20:01");
        var freshAvailability=new OperationalAvailability(repository,clock);assertThat(freshAvailability.covers(CollectionWindow.of(l,clock,50))).isFalse();
        var restarted=new SessionAutomationService(f.repo,repository,f.context.getBean(AcademicOperations.class),clock,freshAvailability,f.attendance);
        restarted.reconcile();restarted.tick();assertThat(f.current(l.id()).status()).isEqualTo(TrainingSession.Status.IN_PROGRESS);assertThat(f.repo.attendance(l.id())).isEmpty();
        var scheduled=f.create(f.group.id(),"20:05","21:00");clock.at("20:06");restarted.reconcile();restarted.tick();assertThat(f.current(scheduled.id()).status()).isEqualTo(TrainingSession.Status.SCHEDULED);
    }
    @Test void schedulerGapRequiresReviewInsteadOfRetroactiveStart(){
        var l=lesson();lifecycle.reconcile();clock.at("19:00");lifecycle.tick();assertThat(f.current(l.id()).status()).isEqualTo(TrainingSession.Status.SCHEDULED);assertThat(repository.notices()).hasSize(1);
    }
    @Test void closingAuditFailureRollsBackAbsenceStateAndSystemEvent(){
        var l=lesson();tickAt("19:00");prove(l);f.jdbc.execute("CREATE TRIGGER reject_auto_close BEFORE INSERT ON training_session_event WHEN NEW.action='COMPLETED' BEGIN SELECT RAISE(ABORT,'test rollback'); END");
        assertThatThrownBy(()->tickAt("20:00")).isInstanceOf(RuntimeException.class);
        assertThat(f.repo.attendance(l.id())).isEmpty();assertThat(f.current(l.id()).status()).isEqualTo(TrainingSession.Status.IN_PROGRESS);
        assertThat(f.jdbc.queryForObject("SELECT count(*) FROM attendance_automation_event WHERE action='SYSTEM_COMPLETED'",Integer.class)).isZero();
    }
    @Test void manualExceptionalPresenceDoesNotEnrollAndRemainsPossibleAfterCollection(){
        var l=lesson();tickAt("19:00");clock.at("19:45");var pupil=f.context.getBean(StudentService.class).save(new Student(null,"Visitante matriculado em outra turma","","",null,null,null,true));
        var other=otherClass();f.classes.enroll(other.id(),pupil.id(),"");
        f.attendance.recordManual(l.id(),f.current(l.id()).revision(),pupil.id(),ClassAttendance.Status.PRESENT,"Treino excepcional autorizado",true);
        assertThat(f.repo.attendance(l.id(),pupil.id()).orElseThrow().exceptional()).isTrue();assertThat(f.repo.enrolledAt(f.group.id(),clock.now())).doesNotContain(pupil.id());
    }
    @Test void monitorPlacementSupportsOneTwoAndDisconnectedSecondary(){
        var primary=new Rectangle2D(0,0,1366,768);var secondary=new Rectangle2D(-1920,0,1920,1080);
        assertThat(TerminalScreenPlacement.target(List.of(primary),primary)).isEqualTo(primary);
        assertThat(TerminalScreenPlacement.target(List.of(primary,secondary),primary)).isEqualTo(secondary);
        assertThat(TerminalScreenPlacement.target(List.of(primary),primary)).isEqualTo(primary);
    }
    @Tag("concurrency")
    @Test void concurrentSchedulersStartAndCloseOnlyOnce()throws Exception{
        var l=lesson();clock.at("19:00");
        var other=new SessionAutomationService(f.repo,repository,f.context.getBean(AcademicOperations.class),clock,availability,f.attendance);
        ReflectionTestUtils.setField(lifecycle,"previous",clock.now().minusSeconds(1));ReflectionTestUtils.setField(other,"previous",clock.now().minusSeconds(1));
        ReflectionTestUtils.setField(lifecycle,"previousMonotonic",clock.monotonicNanos()-1_000_000_000L);ReflectionTestUtils.setField(other,"previousMonotonic",clock.monotonicNanos()-1_000_000_000L);
        try(var workers=new TestTasks()){
            var first=workers.call(()->{lifecycle.tick();return null;});var second=workers.call(()->{other.tick();return null;});first.get(10,TimeUnit.SECONDS);second.get(10,TimeUnit.SECONDS);
            assertThat(f.repo.events(l.id())).filteredOn(e->e.action().equals("SYSTEM_STARTED")).hasSize(1);
            prove(l);clock.at("20:00");ReflectionTestUtils.setField(lifecycle,"previous",clock.now().minusSeconds(1));ReflectionTestUtils.setField(other,"previous",clock.now().minusSeconds(1));
        ReflectionTestUtils.setField(lifecycle,"previousMonotonic",clock.monotonicNanos()-1_000_000_000L);ReflectionTestUtils.setField(other,"previousMonotonic",clock.monotonicNanos()-1_000_000_000L);
            first=workers.call(()->{lifecycle.tick();return null;});second=workers.call(()->{other.tick();return null;});first.get(10,TimeUnit.SECONDS);second.get(10,TimeUnit.SECONDS);
            assertThat(f.repo.events(l.id())).filteredOn(e->e.action().equals("COMPLETED")).hasSize(1);assertThat(f.repo.attendance(l.id())).hasSize(1);
        }
    }
    @Test void settingsToleranceUsesSameRevisionAndDoesNotShortenAnOpenCollection(){
        var l=lesson();clock.at("18:45");assertThat(f.attendance.monitorLessons()).hasSize(1);
        f.jdbc.update("UPDATE academy_settings SET name='Academia de teste'");var settings=f.context.getBean(AcademySettingsService.class);long stamp=settings.sessionStamp();var original=settings.load(stamp);
        assertThat(original.collectionTolerance()).isEqualTo(50);
        var saved=settings.save(stamp,original.revision(),original.data(),null,33);assertThat(saved.collectionTolerance()).isEqualTo(33);
        assertThat(repository.collectionTolerance(l)).isEqualTo(50);
        var next=f.create(f.group.id(),"20:01","21:02");assertThat(repository.collectionTolerance(next)).isEqualTo(33);
        assertThatThrownBy(()->settings.save(stamp,original.revision(),original.data(),null,80)).hasMessageContaining("outra tela");
        assertThatThrownBy(()->settings.save(stamp,saved.revision(),saved.data(),null,101)).hasMessageContaining("1 a 100");
        assertThat(settings.load(stamp).collectionTolerance()).isEqualTo(33);
    }
    @Test void telemetryWriteFailureBlocksAutomaticAbsencesEvenAfterRecovery(){
        var observed=org.mockito.Mockito.spy(org.springframework.test.util.AopTestUtils.<AttendanceAutomationRepository>getUltimateTargetObject(repository));
        var failing=new OperationalAvailability(observed,clock);var l=lesson();var w=CollectionWindow.of(l,clock,50);
        org.mockito.Mockito.doThrow(new IllegalStateException("Banco indisponível")).when(observed).availability(org.mockito.ArgumentMatchers.anyString(),org.mockito.ArgumentMatchers.any(),org.mockito.ArgumentMatchers.any(),org.mockito.ArgumentMatchers.anyBoolean(),org.mockito.ArgumentMatchers.anyString());
        assertThatThrownBy(()->failing.confirmed(w.from(),w.from().plusSeconds(30))).isInstanceOf(IllegalStateException.class);
        assertThatCode(()->failing.interrupted("Falha de banco")).doesNotThrowAnyException();assertThat(failing.covers(w)).isFalse();
    }
    @Test void automaticReaderRunsWithoutLoginAndManualManagementStillRequiresPermission(){
        var l=lesson();clock.at("18:50");f.context.getBean(AuthenticationService.class).logout();
        f.context.getBean(AutomaticBiometricCoordinator.class).tick();f.waitFor(()->f.captures.get()>0);f.scan(900001);f.result(ClassAttendanceService.BiometricStatus.RECORDED);
        assertThat(f.repo.attendance(l.id())).hasSize(1);
        assertThatThrownBy(f.monitor::pause).isInstanceOf(IllegalStateException.class);
        assertThat(f.jdbc.queryForObject("SELECT count(*) FROM attendance_automation_event WHERE action='SYSTEM_BIOMETRIC'",Integer.class)).isEqualTo(1);
    }
    @Test void processingDelayDoesNotMoveAReadPastTheInclusiveFinalBoundary(){
        var l=lesson();clock.at("19:30");f.start(null);
        org.mockito.Mockito.when(f.reader.information()).thenAnswer(call->{
            clock.instant=clock.now().plusNanos(1);
            return CompletableFuture.completedFuture(new br.com.wadahouse.service.biometric.BiometricReader.Information("Leitor de teste","test","mock-43"));
        });
        f.scan(900001);f.result(ClassAttendanceService.BiometricStatus.RECORDED);assertThat(f.repo.attendance(l.id())).hasSize(1);
    }
    @Test void resolvingPendingIsAtomicAndReReadCannotAssignAnotherCandidate(){
        var l=lesson();var next=overlapping(otherClass(),"19:00","20:00");clock.at("18:50");f.start(null);f.scan(900001);f.result(ClassAttendanceService.BiometricStatus.AMBIGUOUS);
        var pending=repository.pending().getFirst();
        f.jdbc.execute("CREATE TRIGGER fail_assignment BEFORE INSERT ON attendance_event BEGIN SELECT RAISE(ABORT,'assignment rollback'); END");
        assertThatThrownBy(()->f.attendance.resolveIdentification(pending.id(),l.id(),"Conferência")).isInstanceOf(RuntimeException.class);
        assertThat(repository.pending()).hasSize(1);assertThat(f.repo.attendance(l.id())).isEmpty();
        f.jdbc.execute("DROP TRIGGER fail_assignment");
        f.attendance.resolveIdentification(pending.id(),l.id(),"Conferência final");
        f.waitFor(()->f.captures.get()==2);f.scan(900001);f.result(ClassAttendanceService.BiometricStatus.ALREADY_PRESENT);
        assertThat(repository.pending()).isEmpty();assertThat(f.repo.attendance(l.id())).hasSize(1);assertThat(f.repo.attendance(next.id())).isEmpty();
    }
    @Test void deactivatingClassPreventsAutomaticAbsencesEvenWithPositiveReaderCoverage(){
        var l=lesson();tickAt("19:00");prove(l);f.classes.setActive(f.group.id(),false);tickAt("20:00");
        assertThat(f.current(l.id()).status()).isEqualTo(TrainingSession.Status.IN_PROGRESS);assertThat(f.repo.attendance(l.id())).isEmpty();
    }
    @Test void dashboardCannotAssignAnIdentificationUsingAPreviousLogin(){
        var l=lesson();overlapping(otherClass(),"19:00","20:00");clock.at("18:50");f.start(null);f.scan(900001);f.result(ClassAttendanceService.BiometricStatus.AMBIGUOUS);f.monitor.stop().join();
        var dashboard=f.context.getBean(OperationalDashboardService.class);long stamp=dashboard.sessionStamp();var pending=repository.pending().getFirst();
        TestSupport.loginDeveloper(f.context);
        assertThatThrownBy(()->dashboard.resolve(stamp,pending.id(),l.id(),"Tela de login anterior")).isInstanceOf(SecurityException.class);
        assertThat(repository.pending()).hasSize(1);assertThat(f.repo.attendance(l.id())).isEmpty();
        dashboard.resolve(dashboard.sessionStamp(),pending.id(),l.id(),"Conferência na sessão atual");assertThat(repository.pending()).isEmpty();
    }
    @Test void nativeCompletionAtDeadlineRemainsValidWhenPollingWorkerObservesItLate(){
        var l=lesson();clock.at("19:30");
        var workerClock=org.mockito.Mockito.spy(clock);var advance=new java.util.concurrent.atomic.AtomicBoolean();
        org.mockito.Mockito.doAnswer(call->{
            if(Thread.currentThread().getName().equals("biometric-attendance-monitor")&&advance.getAndSet(false))clock.instant=clock.now().plusNanos(1);
            return clock.now();
        }).when(workerClock).now();
        ReflectionTestUtils.setField(f.monitor,"time",workerClock);
        f.start(null);advance.set(true);f.scan(900001);f.result(ClassAttendanceService.BiometricStatus.RECORDED);
        assertThat(f.repo.attendance(l.id())).hasSize(1);assertThat(clock.now()).isAfter(clock.at(l.date(),java.time.LocalTime.of(19,30)));
    }
    @Test void backwardsClockCannotReusePreviouslyPositiveAvailability(){
        var l=lesson();prove(l);var window=CollectionWindow.of(l,clock,50);
        availability.confirmed(window.through().plusSeconds(1),window.from().minusSeconds(1));
        assertThat(availability.covers(window)).isFalse();
    }
    @Test void futureLessonsAndNotifiedReviewsDoNotContinuouslyAcquireAcademicWriteLock(){
        var l=lesson();lifecycle.reconcile();long baseline=f.jdbc.queryForObject("SELECT revision FROM academic_write_lock WHERE id=1",Long.class);
        tickAt("18:44:01");assertThat(f.jdbc.queryForObject("SELECT revision FROM academic_write_lock WHERE id=1",Long.class)).isEqualTo(baseline);
        repository.notice("review:"+l.id(),l.id(),"Conferência administrativa pendente",clock.now());
        tickAt("18:46");assertThat(f.jdbc.queryForObject("SELECT revision FROM academic_write_lock WHERE id=1",Long.class)).isEqualTo(baseline);
    }
    @Test void idleCaptureTimeoutConfirmsTheReaderWhileKeepingItsExclusiveLease(){
        lesson();clock.at("18:50");
        var unknown=new java.util.concurrent.atomic.AtomicInteger();f.monitor.subscribe(s->{if(s.message().startsWith("Digital não reconhecida"))unknown.incrementAndGet();});
        f.start(null);f.waitFor(()->f.captures.get()>0);
        f.pending.get().completeExceptionally(new br.com.wadahouse.service.biometric.BiometricException(br.com.wadahouse.service.biometric.BiometricException.Reason.TIMEOUT,"identificar","ERROR_CAPTURE_TIMEOUT"));
        f.waitFor(()->f.captures.get()>=2);
        assertThat(f.jdbc.queryForObject("SELECT count(*) FROM biometric_availability WHERE healthy=1",Integer.class)).isPositive();
        assertThat(f.jdbc.queryForObject("SELECT count(*) FROM biometric_availability WHERE healthy=0",Integer.class)).isZero();
        assertThatThrownBy(f.biometrics::inspect).hasMessageContaining("ocupado");
        assertThat(f.repo.attendance(f.repo.openSessions().getFirst().id())).isEmpty();
        assertThat(unknown).hasValue(0);
    }
    @Test void failedIdleDeviceQueryDoesNotCertifyCollection(){
        var l=lesson();clock.at("18:50");
        f.start(null);f.waitFor(()->f.captures.get()>0);
        org.mockito.Mockito.when(f.reader.information()).thenReturn(CompletableFuture.failedFuture(new br.com.wadahouse.service.biometric.BiometricException(br.com.wadahouse.service.biometric.BiometricException.Reason.COMMUNICATION,"teste","IDLE_QUERY")));
        f.pending.get().completeExceptionally(new br.com.wadahouse.service.biometric.BiometricException(br.com.wadahouse.service.biometric.BiometricException.Reason.TIMEOUT,"teste","ERROR_CAPTURE_TIMEOUT"));
        f.waitFor(()->!f.monitor.running());
        assertThat(f.monitor.snapshot().state()).isEqualTo(BiometricAttendanceMonitor.State.DISCONNECTED);
        assertThat(f.jdbc.queryForObject("SELECT count(*) FROM biometric_availability WHERE healthy=1",Integer.class)).isZero();
        assertThat(f.repo.attendance(l.id())).isEmpty();assertThat(repository.notices()).isNotEmpty();
    }
    @Test void pendingAssignmentOverManualPresencePreservesOriginAndAuditsDecision(){
        var l=lesson();overlapping(otherClass(),"19:00","20:00");clock.at("18:50");f.start(null);f.scan(900001);f.result(ClassAttendanceService.BiometricStatus.AMBIGUOUS);f.monitor.stop().join();
        var pending=repository.pending().getFirst();clock.at("19:00");f.sessions.start(l.id(),f.current(l.id()).revision());
        var manual=f.attendance.recordManual(l.id(),f.current(l.id()).revision(),f.pupil.id(),ClassAttendance.Status.PRESENT,"Lista conferida durante manutenção",false);
        assertThat(f.attendance.resolveIdentification(pending.id(),l.id(),"Vinculada à presença já conferida").status()).isEqualTo(ClassAttendanceService.BiometricStatus.ALREADY_PRESENT);
        assertThat(f.repo.attendance(l.id())).containsExactly(manual);assertThat(repository.pending()).isEmpty();
        assertThat(f.repo.events(l.id())).filteredOn(e->e.action().equals("PENDING_ASSIGNED")).singleElement().satisfies(e->{assertThat(e.actorId()).isEqualTo(manual.recordedBy());assertThat(e.occurredAt()).isNotNull();assertThat(e.justification()).contains("Identificação #"+pending.id());});
    }
    @org.junit.jupiter.params.ParameterizedTest @org.junit.jupiter.params.provider.EnumSource(TrainingSession.Type.class)
    void collectionAssignsAbsencesBeforeEndAndAllowsJustifiedCorrection(TrainingSession.Type type){
        var l=typedLesson(type);tickAt("09:40");prove(l);tickAt("09:45:01");
        assertThat(f.current(l.id()).status()).isEqualTo(TrainingSession.Status.IN_PROGRESS);
        var absence=f.repo.attendance(l.id(),f.pupil.id()).orElseThrow();
        assertThat(absence.status()).isEqualTo(ClassAttendance.Status.ABSENT);
        clock.at("09:47");f.attendance.correct(absence.id(),absence.revision(),ClassAttendance.Status.PRESENT,"Presença conferida pelo responsável");
        tickAt("09:50");assertThat(f.current(l.id()).status()).isEqualTo(TrainingSession.Status.COMPLETED);
        assertThat(f.repo.attendance(l.id(),f.pupil.id()).orElseThrow().status()).isEqualTo(ClassAttendance.Status.PRESENT);
    }
    @Test void outageAndSchedulerGapAfterSettledCollectionDoNotInvalidateAbsences(){
        var l=lesson();tickAt("19:00");prove(l);tickAt("19:30:01");
        assertThat(f.repo.attendance(l.id())).hasSize(1);
        clock.at("19:35");availability.interrupted("USB desconectado após apuração");
        clock.at("20:00");lifecycle.tick();
        assertThat(f.current(l.id()).status()).isEqualTo(TrainingSession.Status.COMPLETED);
    }

    Student requiredStudent(){var p=f.context.getBean(StudentService.class).save(new Student(null,"Outro aluno obrigatório","","",null,null,null,true));f.classes.enroll(f.group.id(),p.id(),"");return p;}
    void proveUntil(TrainingSession l,Instant until){
        var w=CollectionWindow.of(l,clock,50);
        new org.springframework.transaction.support.TransactionTemplate(f.context.getBean(org.springframework.transaction.PlatformTransactionManager.class)).executeWithoutResult(tx->{
            for(var from=w.from();from.isBefore(until);){var end=from.plusSeconds(30);if(end.isAfter(until))end=until;availability.confirmed(from,end);from=end;}
        });
    }
    @org.junit.jupiter.params.ParameterizedTest @org.junit.jupiter.params.provider.ValueSource(longs={4,6})
    void nativeBudgetExcludesSuccessfulQueriesButStillBoundsVerification(long verificationSeconds){
        lesson();clock.at("18:45");f.start(null);var from=clock.now();
        var advanced=new java.util.concurrent.atomic.AtomicBoolean();
        org.mockito.Mockito.when(f.reader.information()).thenAnswer(i->{if(advanced.compareAndSet(false,true))clock.instant=clock.now().plusSeconds(verificationSeconds);return CompletableFuture.completedFuture(new br.com.wadahouse.service.biometric.BiometricReader.Information("Teste","test","mock-43"));});
        clock.instant=from.plusSeconds(32);f.pending.get().complete(OptionalLong.empty());f.waitFor(()->f.captures.get()>=2);
        assertThat(availability.covers(new CollectionWindow(from,from.plusSeconds(32)))).isEqualTo(verificationSeconds<=5);
        assertThat(f.jdbc.queryForObject("SELECT count(*) FROM biometric_availability WHERE healthy=0",Integer.class)).isEqualTo(verificationSeconds<=5?0:1);
    }
    @Test void slowPositivePreflightDoesNotCreateArtificialBetweenCycleGap(){
        lesson();clock.at("18:45");var from=clock.now();availability.confirmed(from,from);
        var queries=new java.util.concurrent.atomic.AtomicInteger();
        org.mockito.Mockito.when(f.reader.information()).thenAnswer(i->{if(queries.incrementAndGet()==2)clock.instant=clock.now().plusSeconds(3);return CompletableFuture.completedFuture(new br.com.wadahouse.service.biometric.BiometricReader.Information("Teste","test","mock-43"));});
        f.start(null);f.pending.get().complete(OptionalLong.empty());f.waitFor(()->f.captures.get()>=2);
        assertThat(availability.covers(new CollectionWindow(from,from.plusSeconds(2)))).isTrue();
    }
    @Test void deadlineIdentificationIsDrainedBeforeAnyAutomaticAbsence(){
        var l=lesson();var absent=requiredStudent();tickAt("19:00");clock.at("19:29:50");proveUntil(l,clock.now());f.start(null);
        var query=new CompletableFuture<br.com.wadahouse.service.biometric.BiometricReader.Information>();var queried=new java.util.concurrent.atomic.AtomicBoolean();org.mockito.Mockito.when(f.reader.information()).thenAnswer(i->{queried.set(true);return query;});
        clock.at("19:30");f.scan(900001);f.waitFor(queried::get);
        tickAt("19:30:01");assertThat(f.repo.attendance(l.id(),absent.id())).isEmpty();
        assertThat(repository.notices()).anyMatch(n->n.message().contains("CAPTURE_IN_FLIGHT"));
        query.complete(new br.com.wadahouse.service.biometric.BiometricReader.Information("Teste","test","mock-43"));f.waitFor(()->f.captures.get()>=2);
        tickAt("19:30:02");assertThat(f.repo.attendance(l.id(),absent.id()).orElseThrow().status()).isEqualTo(ClassAttendance.Status.ABSENT);
        assertThat(f.repo.attendance(l.id(),f.pupil.id()).orElseThrow().source()).isEqualTo(ClassAttendance.Source.BIOMETRIC);
        tickAt("20:00");assertThat(f.current(l.id()).status()).isEqualTo(TrainingSession.Status.COMPLETED);
    }
    @org.junit.jupiter.params.ParameterizedTest @org.junit.jupiter.params.provider.ValueSource(booleans={false,true})
    void wholeWindowOfNormalTimeoutsAndUnknownFingersRemainsOperational(boolean mixed){
        var l=f.create(f.group.id(),"19:00","19:02");var absent=requiredStudent();
        var late=requiredStudent();enrollmentAt(late.id(),"19:00:00.500");
        clock.at("18:45");lifecycle.reconcile();f.start(null);
        for(int cycle=1;cycle<=33;cycle++){
            clock.instant=clock.now().plusSeconds(30);
            if(cycle==30)tickAt("19:00");
            if(mixed && cycle==30)f.scan(900001);
            else if(mixed && cycle%3==0)f.pending.get().complete(OptionalLong.empty());
            else f.pending.get().completeExceptionally(new br.com.wadahouse.service.biometric.BiometricException(br.com.wadahouse.service.biometric.BiometricException.Reason.TIMEOUT,"identificar","ERROR_CAPTURE_TIMEOUT"));
            int next=cycle+1;f.waitFor(()->f.captures.get()>=next);
        }
        tickAt("19:01:30");
        assertThat(f.current(l.id()).status()).isEqualTo(TrainingSession.Status.IN_PROGRESS);
        assertThat(f.repo.attendance(l.id(),absent.id()).orElseThrow().status()).isEqualTo(ClassAttendance.Status.ABSENT);
        assertThat(f.repo.attendance(l.id(),f.pupil.id()).orElseThrow().status()).isEqualTo(mixed?ClassAttendance.Status.PRESENT:ClassAttendance.Status.ABSENT);
        assertThat(f.repo.attendance(l.id(),late.id())).isEmpty();
        assertThat(f.jdbc.queryForObject("SELECT count(*) FROM biometric_availability WHERE healthy=0",Integer.class)).isZero();
        tickAt("19:02");assertThat(f.current(l.id()).status()).isEqualTo(TrainingSession.Status.COMPLETED);
    }
    @org.junit.jupiter.params.ParameterizedTest @org.junit.jupiter.params.provider.EnumSource(value=ClassAttendanceService.BiometricStatus.class,names={"NO_ENROLLMENT","ALREADY_PRESENT","UNASSOCIATED","NO_LESSON"})
    void academicRejectionsDoNotInvalidateDeviceAvailability(ClassAttendanceService.BiometricStatus expected){
        var l=lesson();tickAt("19:00");clock.at("19:10");long template=900001;
        if(expected==ClassAttendanceService.BiometricStatus.NO_ENROLLMENT)enrollmentAt(f.pupil.id(),"19:11");
        if(expected==ClassAttendanceService.BiometricStatus.ALREADY_PRESENT)present(l);
        if(expected==ClassAttendanceService.BiometricStatus.UNASSOCIATED)template=999999;
        if(expected==ClassAttendanceService.BiometricStatus.NO_LESSON)clock.at("19:40");
        var from=clock.now();f.start(null);f.scan(template);f.result(expected);clock.instant=clock.now().plusNanos(1);f.waitFor(()->f.captures.get()>=2);
        assertThat(availability.covers(new CollectionWindow(from,from))).isTrue();
        assertThat(f.jdbc.queryForObject("SELECT count(*) FROM biometric_availability WHERE healthy=0",Integer.class)).isZero();
    }
    @Test void settlementAuditFailureRollsBackAbsencesAndCheckpoint(){
        var l=lesson();tickAt("19:00");prove(l);
        f.jdbc.execute("CREATE TRIGGER reject_settlement BEFORE INSERT ON attendance_automation_event WHEN NEW.action='SYSTEM_ABSENCES_SETTLED' BEGIN SELECT RAISE(ABORT,'test rollback'); END");
        assertThatThrownBy(()->tickAt("19:30:01")).isInstanceOf(RuntimeException.class);
        assertThat(f.repo.attendance(l.id())).isEmpty();
        assertThat(f.jdbc.queryForObject("SELECT count(*) FROM attendance_automation_event WHERE action='SYSTEM_COLLECTION_SETTLED'",Integer.class)).isZero();
        assertThat(repository.notices()).anyMatch(n->n.message().contains("AUTOMATION_FAILURE"));
    }

    @Test void resolvingAmbiguityReevaluatesSettlementWithoutNewFingerprint(){
        var l=lesson();var other=overlapping(otherClass(),"19:00","20:00");tickAt("19:00");prove(l);
        var pending=repository.pend(f.pupil.id(),f.pupil.fullName(),"mock-43",900001,clock.now(),List.of(l.id(),other.id()));
        tickAt("19:30:01");assertThat(f.repo.attendance(l.id())).isEmpty();assertThat(f.repo.attendance(other.id())).isEmpty();
        f.attendance.resolveIdentification(pending,l.id(),"Aula escolhida após conferência autorizada");tickAt("19:30:02");
        assertThat(f.repo.attendance(l.id(),f.pupil.id()).orElseThrow().status()).isEqualTo(ClassAttendance.Status.PRESENT);
        assertThat(f.repo.attendance(other.id(),f.pupil.id()).orElseThrow().status()).isEqualTo(ClassAttendance.Status.ABSENT);
        tickAt("20:00");assertThat(f.current(l.id()).status()).isEqualTo(TrainingSession.Status.COMPLETED);assertThat(f.current(other.id()).status()).isEqualTo(TrainingSession.Status.COMPLETED);
    }

    @org.junit.jupiter.params.ParameterizedTest @org.junit.jupiter.params.provider.ValueSource(longs={3,6})
    void boundedTelemetryCommitIsNotAnArtificialIdleGap(long seconds){
        clock.at("18:45");var from=clock.now();var delegate=org.mockito.Mockito.spy(new AttendanceAutomationRepository(f.jdbc,f.repo));
        var delayed=new java.util.concurrent.atomic.AtomicBoolean();
        org.mockito.Mockito.doAnswer(i->{var result=i.callRealMethod();if(delayed.compareAndSet(false,true))clock.instant=clock.now().plusSeconds(seconds);return result;}).when(delegate).availability(org.mockito.ArgumentMatchers.anyString(),org.mockito.ArgumentMatchers.any(),org.mockito.ArgumentMatchers.any(),org.mockito.ArgumentMatchers.eq(true),org.mockito.ArgumentMatchers.anyString());
        var proof=new OperationalAvailability(delegate,clock);clock.instant=from.plusSeconds(30);proof.confirmed(from,clock.now());
        clock.instant=clock.now().plusSeconds(1);var next=clock.now();clock.instant=next.plusSeconds(30);proof.confirmed(next,clock.now());
        assertThat(proof.covers(new CollectionWindow(from,clock.now()))).isEqualTo(seconds<=5);
    }

    @Test void telemetryNoticePersistenceFailureCannotLeaveUsableCoverage(){
        clock.at("18:45");var from=clock.now();var delegate=org.mockito.Mockito.spy(new AttendanceAutomationRepository(f.jdbc,f.repo));
        org.mockito.Mockito.doThrow(new org.springframework.dao.DataAccessResourceFailureException("test telemetry failure")).when(delegate).resolve("reader");
        var proof=new OperationalAvailability(delegate,clock);
        assertThatThrownBy(()->proof.confirmed(from,from.plusSeconds(30))).isInstanceOf(org.springframework.dao.DataAccessResourceFailureException.class);
        assertThat(proof.covers(new CollectionWindow(from,from.plusSeconds(30)))).isFalse();
    }

}
