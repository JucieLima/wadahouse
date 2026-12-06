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
        @Override public Instant now(){return instant;}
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
    void tickAt(String time){clock.at(time);ReflectionTestUtils.setField(lifecycle,"previous",clock.now().minusSeconds(1));lifecycle.tick();}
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
        try(var workers=new TestTasks()){
            var first=workers.call(()->{lifecycle.tick();return null;});var second=workers.call(()->{other.tick();return null;});first.get(10,TimeUnit.SECONDS);second.get(10,TimeUnit.SECONDS);
            assertThat(f.repo.events(l.id())).filteredOn(e->e.action().equals("SYSTEM_STARTED")).hasSize(1);
            prove(l);clock.at("20:00");ReflectionTestUtils.setField(lifecycle,"previous",clock.now().minusSeconds(1));ReflectionTestUtils.setField(other,"previous",clock.now().minusSeconds(1));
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
}
