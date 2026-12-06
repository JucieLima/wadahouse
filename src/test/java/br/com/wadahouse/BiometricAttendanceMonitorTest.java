package br.com.wadahouse;

import br.com.wadahouse.model.*;
import br.com.wadahouse.repository.*;
import br.com.wadahouse.service.*;
import br.com.wadahouse.service.biometric.*;
import java.nio.file.Path;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import java.util.function.BooleanSupplier;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import static br.com.wadahouse.service.ClassAttendanceService.BiometricStatus.*;
import static br.com.wadahouse.service.BiometricAttendanceMonitor.State.*;

class BiometricAttendanceMonitorTest {
    private final TestTasks tasks=new TestTasks();
    @TempDir Path directory;
    ConfigurableApplicationContext context;
    BiometricAttendanceMonitor monitor;
    BiometricReader reader;
    StudentBiometricService biometrics;
    TrainingClassService classes;
    TrainingSessionService sessions;
    TrainingSessionRepository repo;
    ClassAttendanceService attendance;
    JdbcTemplate jdbc;
    AcademicTime time;
    Student pupil;
    TrainingClass group;
    long teacher;
    AtomicReference<CompletableFuture<OptionalLong>> pending=new AtomicReference<>();
    AtomicBoolean cancelCompletes=new AtomicBoolean(true);
    AtomicInteger captures=new AtomicInteger();
    List<SoundEvent> sounds=new CopyOnWriteArrayList<>();
    @BeforeEach void setup() {
        context=TestSupport.start(directory);TestSupport.loginDeveloper(context);
        jdbc=context.getBean(JdbcTemplate.class);time=spy(context.getBean(AcademicTime.class));
        var now=time.at(time.today(),LocalTime.of(0,0,20));doReturn(now).when(time).now();
        for(Object service:List.of(context.getBean(ClassAttendanceService.class),context.getBean(TrainingSessionService.class),context.getBean(BiometricAttendanceMonitor.class),context.getBean(OperationalAvailability.class)))org.springframework.test.util.ReflectionTestUtils.setField(service,"time",time);
        classes=context.getBean(TrainingClassService.class);sessions=context.getBean(TrainingSessionService.class);
        repo=context.getBean(TrainingSessionRepository.class);attendance=context.getBean(ClassAttendanceService.class);
        biometrics=context.getBean(StudentBiometricService.class);monitor=context.getBean(BiometricAttendanceMonitor.class);
        teacher=context.getBean(UserRepository.class).insert("teacher43","Professor teste",TestSupport.HASH,Role.TEACHER,true,null);
        jdbc.update("UPDATE app_user SET must_change_password=0 WHERE id=?",teacher);
        group=classes.save(new TrainingClass(null,"Turma 43","","Jiu-Jitsu","Livre",null,true,null,null));
        classes.assignTeacher(group.id(),teacher,true);
        pupil=context.getBean(StudentService.class).save(new Student(null,"Aluno fictício 43","","",null,Belt.BLUE,null,true));
        classes.enroll(group.id(),pupil.id(),"");
        jdbc.update("UPDATE class_enrollment SET enrolled_at=?",time.now().minus(Duration.ofDays(3)).toString());
        context.getBean(StudentBiometricRepository.class).insert(new StudentBiometric(UUID.randomUUID().toString(),pupil.id(),"mock-43",900001,"Indicador",Instant.now()));
        reader=mock(BiometricReader.class);
        when(reader.identifyTimed(any())).thenCallRealMethod();
        when(reader.initialize()).thenReturn(CompletableFuture.completedFuture(null));
        when(reader.information()).thenReturn(CompletableFuture.completedFuture(new BiometricReader.Information("Leitor de teste","test","mock-43")));
        when(reader.templateIds()).thenReturn(CompletableFuture.completedFuture(Set.of(900001L)));
        when(reader.disconnect()).thenReturn(CompletableFuture.completedFuture(null));
        when(reader.identify()).thenAnswer(invocation -> {
            var future=new CompletableFuture<OptionalLong>();pending.set(future);captures.incrementAndGet();return future;
        });
        when(reader.cancelCapture()).thenAnswer(invocation -> {
            if(cancelCompletes.get() && pending.get()!=null)pending.get().completeExceptionally(new BiometricException(BiometricException.Reason.CANCELED,"identificar","TEST_CANCEL"));
            return CompletableFuture.completedFuture(null);
        });
        context.getBeanFactory().registerSingleton("testMonitorReader",reader);
        var feedback=mock(OperationFeedback.class);
        doAnswer(i->{sounds.add(i.getArgument(0));return null;}).when(feedback).emit(any());
        org.springframework.test.util.ReflectionTestUtils.setField(monitor,"feedback",feedback);
        monitor.connect();
    }
    @AfterEach void shutdown() throws Exception {
        cancelCompletes.set(true);
        if(pending.get()!=null)pending.get().complete(OptionalLong.empty());
        try{if(monitor!=null)monitor.stop().get(5,TimeUnit.SECONDS);}
        finally{try{tasks.close();}finally{if(context!=null)context.close();}}
    }
    TrainingSession create(long classId,String start,String end){return sessions.create(new TrainingSessionService.Draft(classId,time.today(),LocalTime.parse(start),LocalTime.parse(end),teacher,TrainingSession.Type.EXTRAORDINARY,null,"Aula fictícia",false),Set.of());}
    TrainingSession running(){var lesson=create(group.id(),"00:00","00:01");return sessions.start(lesson.id(),lesson.revision());}
    TrainingSession current(long id){return repo.find(id).orElseThrow();}
    void start(Long fixed){monitor.start(fixed);waitFor(() -> captures.get()>0 && pending.get().getNumberOfDependents()>0);}
    void scan(long id){pending.get().complete(OptionalLong.of(id));}
    void result(ClassAttendanceService.BiometricStatus status){waitFor(() -> monitor.snapshot().result()!=null && monitor.snapshot().result().status()==status);}
    static void waitFor(BooleanSupplier condition){long end=System.nanoTime()+TimeUnit.SECONDS.toNanos(8);while(!condition.getAsBoolean() && System.nanoTime()<end){try{Thread.sleep(25);}catch(InterruptedException e){throw new RuntimeException(e);}}assertThat(condition.getAsBoolean()).isTrue();}

    @Test void recordsCommittedBiometricAttendanceAuditAndRepeatedFingerIsIdempotent() {
        var l=running();start(l.id());scan(900001);result(RECORDED);assertThat(sounds).containsExactly(SoundEvent.ATTENDANCE_SUCCESS);
        var row=repo.attendance(l.id(),pupil.id()).orElseThrow();
        assertThat(row.source()).isEqualTo(ClassAttendance.Source.BIOMETRIC);assertThat(row.status()).isEqualTo(ClassAttendance.Status.PRESENT);
        assertThat(repo.events(l.id()).stream().filter(e -> e.action().equals("RECORDED")).toList()).singleElement().satisfies(e -> assertThat(e.newValue()).contains("BIOMETRIC"));
        waitFor(() -> captures.get()==2);scan(900001);result(ALREADY_PRESENT);assertThat(sounds).contains(SoundEvent.ATTENDANCE_DUPLICATE);
        assertThat(repo.attendance(l.id())).hasSize(1);assertThat(repo.events(l.id()).stream().filter(e -> e.action().equals("RECORDED"))).hasSize(1);
        monitor.stop().join();TestSupport.loginDeveloper(context);
        var nextSession=monitor.snapshot(context.getBean(SessionService.class).generation());
        assertThat(nextSession.result()).isNull();assertThat(nextSession.message()).doesNotContain("Presença registrada");
    }
    @Test void noEnrollmentCannotCreateExceptionalParticipation(){var l=running();jdbc.update("UPDATE class_enrollment SET enrolled_at=?",time.now().plusSeconds(60).toString());start(l.id());scan(900001);result(NO_ENROLLMENT);assertThat(repo.attendance(l.id())).isEmpty();}
    @Test void inactivePupilCannotRecord(){var l=running();context.getBean(StudentService.class).deactivate(pupil.id());start(l.id());scan(900001);result(INACTIVE_STUDENT);assertThat(repo.attendance(l.id())).isEmpty();}
    @Test void unknownFingerDoesNotRecord(){var l=running();start(l.id());pending.get().complete(OptionalLong.empty());waitFor(() -> monitor.snapshot().message().contains("Digital não reconhecida"));assertThat(sounds).containsExactly(SoundEvent.FINGERPRINT_UNKNOWN);assertThat(repo.attendance(l.id())).isEmpty();}
    @Test void unassociatedTemplateDoesNotRecord(){var l=running();start(l.id());scan(900002);result(UNASSOCIATED);assertThat(repo.attendance(l.id())).isEmpty();}
    @ParameterizedTest @EnumSource(value=TrainingSession.Status.class,names={"CANCELLED","COMPLETED"})
    void closedAndCancelledSessionsAreIneligible(TrainingSession.Status status) {
        var l=create(group.id(),"00:00","00:01");
        if(status==TrainingSession.Status.CANCELLED)sessions.cancel(l.id(),l.revision(),"Cancelamento teste");
        if(status==TrainingSession.Status.COMPLETED){l=sessions.start(l.id(),l.revision());sessions.close(l.id(),l.revision(),false,"Fim teste");}
        final long id=l.id();assertThatThrownBy(() -> monitor.start(id)).hasMessageContaining("andamento");
        start(null);scan(900001);result(NO_LESSON);assertThat(repo.attendance(id)).isEmpty();
    }
    @Test void automaticModeSelectsMostRecentStartIncludingAdvanceWindow() throws Exception {
        var l=running();var next=create(group.id(),"00:02","00:03");
        start(null);scan(900001);result(RECORDED);assertThat(repo.attendance(l.id())).isEmpty();
        monitor.stop().get(5,TimeUnit.SECONDS);int before=captures.get();monitor.start(next.id());waitFor(() -> captures.get()>before);scan(900001);result(ALREADY_PRESENT);assertThat(sounds).contains(SoundEvent.ATTENDANCE_DUPLICATE);
        assertThat(repo.attendance(l.id())).isEmpty();assertThat(repo.attendance(next.id())).hasSize(1);
    }
    @Test void automaticModeUsesOnlyClassesWithValidEnrollment() {
        var l=running();var other=classes.save(new TrainingClass(null,"Outra turma 43","","Jiu-Jitsu","Livre",null,true,null,null));classes.assignTeacher(other.id(),teacher,true);
        var next=create(other.id(),"00:02","00:03");
        start(null);scan(900001);result(RECORDED);assertThat(repo.attendance(l.id())).hasSize(1);assertThat(repo.attendance(next.id())).isEmpty();
    }
    @Test void closingFixedLessonSuspendsAndCancelsCapture() {
        var l=running();start(l.id());sessions.close(l.id(),l.revision(),false,"Encerrada em outra operação");
        waitFor(() -> monitor.snapshot().state()==PAUSED);verify(reader,atLeastOnce()).cancelCapture();
        assertThatThrownBy(monitor::resume).hasMessageContaining("encerrada");assertThat(repo.attendance(l.id())).isEmpty();
    }
    @Test void existingAbsenceIsNeverOverwritten(){var l=running();attendance.recordManual(l.id(),l.revision(),pupil.id(),ClassAttendance.Status.ABSENT,"Ausência conferida",false);start(l.id());scan(900001);result(ABSENCE_EXISTS);assertThat(repo.attendance(l.id()).getFirst().status()).isEqualTo(ClassAttendance.Status.ABSENT);}
    @Test void databaseFailureRollsBackAttendanceAuditAndRevisionAndStopsInsteadOfRetrying() {
        var l=running();jdbc.execute("CREATE TRIGGER fail_bio_audit BEFORE INSERT ON attendance_event BEGIN SELECT RAISE(ABORT,'synthetic failure'); END");
        start(l.id());scan(900001);waitFor(() -> !monitor.running());
        assertThat(monitor.snapshot().state()).isEqualTo(ERROR);assertThat(repo.attendance(l.id())).isEmpty();assertThat(current(l.id()).revision()).isEqualTo(l.revision());
        assertThat(repo.events(l.id()).stream().filter(e -> e.action().equals("RECORDED"))).isEmpty();assertThat(captures).hasValue(1);
    }
    @Test void databaseFailureWhileWaitingCancelsCaptureAndDoesNotReportPermissionRevocation() {
        var l=running();start(l.id());var observed=spy(org.springframework.test.util.AopTestUtils.<TrainingSessionRepository>getUltimateTargetObject(repo));
        doThrow(new org.springframework.dao.DataAccessResourceFailureException("synthetic read failure")).when(observed).find(l.id());
        org.springframework.test.util.ReflectionTestUtils.setField(attendance,"lessons",observed);
        waitFor(() -> !monitor.running());assertThat(monitor.snapshot().state()).isEqualTo(ERROR);assertThat(repo.attendance(l.id())).isEmpty();verify(reader).cancelCapture();
    }
    @Test void permissionRevocationCancelsNativeCapture(){running();start(null);jdbc.update("UPDATE app_user SET role='TEACHER' WHERE username='jucie'");waitFor(() -> !monitor.running());assertThat(monitor.snapshot().state()).isEqualTo(REVOKED);verify(reader).cancelCapture();}
    @Test void logoutDuringCaptureCannotRecordLateResult(){var l=running();start(l.id());cancelCompletes.set(false);context.getBean(AuthenticationService.class).logout();waitFor(() -> monitor.snapshot().state()==STOPPING || !monitor.running() || mockingDetails(reader).getInvocations().stream().anyMatch(i -> i.getMethod().getName().equals("cancelCapture")));scan(900001);waitFor(() -> !monitor.running());assertThat(repo.attendance(l.id())).isEmpty();assertThat(monitor.snapshot().state()).isEqualTo(REVOKED);}
    @Test void replacementLoginInvalidatesOldCaptureEvenForSameAccount(){var l=running();start(l.id());cancelCompletes.set(false);TestSupport.loginDeveloper(context);scan(900001);waitFor(() -> !monitor.running());assertThat(repo.attendance(l.id())).isEmpty();assertThat(monitor.snapshot().state()).isEqualTo(REVOKED);}
    @Test void disconnectStopsAndRequiresExplicitReconnection() {
        running();start(null);pending.get().completeExceptionally(new BiometricException(BiometricException.Reason.COMMUNICATION,"identificar","TEST_USB"));
        waitFor(() -> !monitor.running());assertThat(monitor.snapshot().state()).isEqualTo(DISCONNECTED);
        monitor.disconnect();monitor.connect();assertThat(monitor.snapshot().state()).isEqualTo(STOPPED);verify(reader).disconnect();
        when(reader.initialize()).thenReturn(CompletableFuture.failedFuture(new BiometricException(BiometricException.Reason.COMMUNICATION,"inicializar","TEST_USB")));
        assertThatThrownBy(monitor::connect).isInstanceOf(IllegalStateException.class).hasMessageContaining("Falha de comunicação").hasMessageContaining("Confira")
                .satisfies(failure -> assertThat(failure.getMessage()).doesNotContain("TEST_USB","COMMUNICATION"));
        assertThat(monitor.snapshot().state()).isEqualTo(DISCONNECTED);
        when(reader.disconnect()).thenReturn(CompletableFuture.failedFuture(new BiometricException(BiometricException.Reason.TIMEOUT,"desconectar","TEST_TIMEOUT")));
        assertThatThrownBy(monitor::disconnect).hasMessageContaining("Tempo de espera esgotado").hasMessageContaining("Confira");
    }
    @Test void replacingDeviceCannotUseAssociationFromPreviousSerial(){var l=running();start(l.id());when(reader.information()).thenReturn(CompletableFuture.completedFuture(new BiometricReader.Information("Outro leitor","test","different-serial")));scan(900001);waitFor(() -> !monitor.running());assertThat(repo.attendance(l.id())).isEmpty();assertThat(monitor.snapshot().message()).contains("dispositivo mudou");}
    @ParameterizedTest @EnumSource(value=BiometricException.Reason.class,names={"TIMEOUT","CANCELED"})
    void timeoutAndCancellationRecoverWithoutAggressiveLoop(BiometricException.Reason reason){running();start(null);long before=System.nanoTime();pending.get().completeExceptionally(new BiometricException(reason,"identificar","TEST"));waitFor(() -> captures.get()==2);assertThat(System.nanoTime()-before).isGreaterThan(TimeUnit.MILLISECONDS.toNanos(700));assertThat(monitor.running()).isTrue();assertThat(sounds).isEmpty();}
    @Test void stopWaitsForNativeReleaseAndEnrollmentInventoryCannotInterleave() throws Exception {
        running();start(null);cancelCompletes.set(false);var stopped=monitor.stop();Thread.sleep(200);
        assertThat(stopped).isNotDone();assertThatThrownBy(biometrics::inspect).hasMessageContaining("ocupado");
        assertThatThrownBy(() -> biometrics.enroll(pupil.id(),"Indicador")).hasMessageContaining("ocupado");
        scan(900001);stopped.get(5,TimeUnit.SECONDS);assertThat(monitor.snapshot().state()).isEqualTo(STOPPED);
        assertThat(biometrics.inspect().device().serialNumber()).isEqualTo("mock-43");
        int before=captures.get();monitor.start(null);waitFor(() -> captures.get()>before);assertThat(monitor.running()).isTrue();
    }
    @Test void pauseAndResumeKeepLeaseAndDoNotPersistCancelledResult() {
        var l=running();start(l.id());monitor.pause();waitFor(() -> monitor.snapshot().state()==PAUSED);
        assertThat(repo.attendance(l.id())).isEmpty();assertThatThrownBy(biometrics::inspect).hasMessageContaining("ocupado");
        int before=captures.get();monitor.resume();waitFor(() -> captures.get()>before);scan(900001);result(RECORDED);
    }
    @Test void cancellationMustAlsoCompleteBeforeReaderLeaseIsReleased() throws Exception {
        running();start(null);var cancellation=new CompletableFuture<Void>();var cancelStarted=new CountDownLatch(1);
        doAnswer(invocation -> {cancelStarted.countDown();return cancellation;}).when(reader).cancelCapture();
        var stopped=monitor.stop();
        try {
            assertThat(cancelStarted.await(5,TimeUnit.SECONDS)).isTrue();
            pending.get().complete(OptionalLong.empty());Thread.sleep(200);
            assertThat(stopped).isNotDone();assertThatThrownBy(biometrics::inspect).hasMessageContaining("ocupado");
        } finally {cancellation.complete(null);}
        stopped.get(5,TimeUnit.SECONDS);assertThat(biometrics.inspect().device().serialNumber()).isEqualTo("mock-43");
    }
    @Test void pauseDuringTransactionalWriteRollsBackAndCanResumeWithoutRevokingSession() {
        var l=running();var observed=spy(org.springframework.test.util.AopTestUtils.<TrainingSessionRepository>getUltimateTargetObject(repo));var first=new AtomicBoolean(true);
        org.springframework.test.util.ReflectionTestUtils.setField(attendance,"lessons",observed);
        doAnswer(invocation -> {invocation.callRealMethod();if(first.getAndSet(false))monitor.pause();return null;}).when(observed).touch(l.id());
        start(l.id());scan(900001);waitFor(() -> monitor.snapshot().state()==PAUSED);
        assertThat(repo.attendance(l.id())).isEmpty();assertThat(current(l.id()).revision()).isEqualTo(l.revision());
        assertThat(repo.events(l.id()).stream().filter(e -> e.action().equals("RECORDED"))).isEmpty();
        monitor.resume();waitFor(() -> captures.get()==2);scan(900001);result(RECORDED);
    }
    @Test void screenRemovalCancelsAndDiscardsLateSuccessfulCapture() {
        var l=running();var active=new AtomicBoolean(true);monitor.start(l.id(),active::get);waitFor(() -> captures.get()==1);
        cancelCompletes.set(false);active.set(false);scan(900001);waitFor(() -> !monitor.running());assertThat(repo.attendance(l.id())).isEmpty();
    }
    @Tag("concurrency") @Timeout(20)
    @Test void simultaneousManualAndBiometricWritesProduceSingleRecordAndAudit() throws Exception {
        var l=running();start(l.id());
        var bothAtWrite=new CountDownLatch(2);
        var original=context.getBean(TrainingClassRepository.class);
        var observed=spy(org.springframework.test.util.AopTestUtils.<TrainingClassRepository>getUltimateTargetObject(original));
        doAnswer(call->{bothAtWrite.countDown();assertThat(bothAtWrite.await(3,TimeUnit.SECONDS)).as("ambas as operações chegaram à transação").isTrue();return call.callRealMethod();}).when(observed).lockWrites();
        org.springframework.test.util.ReflectionTestUtils.setField(context.getBean(AcademicOperations.class),"classes",observed);
        try {
            var manual=tasks.submit(() -> {try{attendance.recordManual(l.id(),l.revision(),pupil.id(),ClassAttendance.Status.PRESENT,"Conferência concorrente",false);}catch(IllegalArgumentException expected){/* competing write or revision won */}return null;});
            scan(900001);
            try{manual.get(5,TimeUnit.SECONDS);}catch(TimeoutException failure){throw new AssertionError("Escrita concorrente bloqueada:\n"+TestTasks.threadDump(),failure);}
            waitFor(() -> monitor.snapshot().result()!=null);
            assertThat(repo.attendance(l.id())).hasSize(1);assertThat(repo.events(l.id()).stream().filter(e -> e.action().equals("RECORDED"))).hasSize(1);
        } finally {org.springframework.test.util.ReflectionTestUtils.setField(context.getBean(AcademicOperations.class),"classes",original);}
    }
    @Tag("concurrency")
    @Test void biometricWritesFromTwoApplicationContextsAreSerializedBySqlite() throws Exception {
        var l=running();
        try(var second=TestSupport.start(directory)) {
            TestSupport.loginDeveloper(second);
            var otherReader=mock(BiometricReader.class);
            when(otherReader.identifyTimed(any())).thenCallRealMethod();
            when(otherReader.initialize()).thenReturn(CompletableFuture.completedFuture(null));
            when(otherReader.information()).thenReturn(CompletableFuture.completedFuture(new BiometricReader.Information("Leitor teste","test","mock-43")));
            when(otherReader.templateIds()).thenReturn(CompletableFuture.completedFuture(Set.of(900001L)));
            var activeCapture=new AtomicReference<CompletableFuture<OptionalLong>>();
            when(otherReader.identify()).thenAnswer(i -> {var future=new CompletableFuture<OptionalLong>();activeCapture.set(future);return future;});
            when(otherReader.cancelCapture()).thenAnswer(i -> {if(activeCapture.get()!=null)activeCapture.get().complete(OptionalLong.empty());return CompletableFuture.completedFuture(null);});
            second.getBeanFactory().registerSingleton("secondMockReader",otherReader);
            var other=second.getBean(BiometricAttendanceMonitor.class);
            // This concurrency regression exercises persistence, not the native JavaFX audio adapter.
            org.springframework.test.util.ReflectionTestUtils.setField(other,"feedback",mock(OperationFeedback.class));
            for(Object service:List.of(second.getBean(ClassAttendanceService.class),other,second.getBean(OperationalAvailability.class)))org.springframework.test.util.ReflectionTestUtils.setField(service,"time",time);
            other.connect();start(l.id());other.start(l.id());
            waitFor(() -> mockingDetails(otherReader).getInvocations().stream().anyMatch(i -> i.getMethod().getName().equals("identify")));
            scan(900001);activeCapture.get().complete(OptionalLong.of(900001));
            waitFor(() -> monitor.snapshot().result()!=null && other.snapshot().result()!=null);
            assertThat(List.of(monitor.snapshot().result().status(),other.snapshot().result().status())).containsExactlyInAnyOrder(RECORDED,ALREADY_PRESENT);
            assertThat(repo.attendance(l.id())).hasSize(1);assertThat(repo.events(l.id()).stream().filter(e -> e.action().equals("RECORDED"))).hasSize(1);
            other.stop().get(5,TimeUnit.SECONDS);
        }
    }
    @Test void sameFingerCanAttendAnotherConcreteLesson() throws Exception {
        var first=running();start(first.id());scan(900001);result(RECORDED);monitor.stop().get(5,TimeUnit.SECONDS);
        var next=create(group.id(),"00:02","00:03");
        int before=captures.get();monitor.start(next.id());waitFor(() -> captures.get()>before);scan(900001);result(RECORDED);
        assertThat(repo.attendance(first.id())).hasSize(1);assertThat(repo.attendance(next.id())).hasSize(1);
    }
    @Test void disconnectionSoundsOnlyOnTransitionsAndAudioListenerFailureDoesNotStopRecording(){
        assertThat(sounds).isEmpty();
        var l=running();start(l.id());
        pending.get().completeExceptionally(new BiometricException(BiometricException.Reason.COMMUNICATION,"identificar","TEST"));
        waitFor(()->!monitor.running());assertThat(sounds).containsExactly(SoundEvent.READER_DISCONNECTED);
        when(reader.initialize()).thenReturn(CompletableFuture.failedFuture(new BiometricException(BiometricException.Reason.COMMUNICATION,"inicializar","TEST")));
        assertThatThrownBy(monitor::connect).isInstanceOf(RuntimeException.class);
        assertThatThrownBy(monitor::connect).isInstanceOf(RuntimeException.class);
        assertThat(sounds).containsExactly(SoundEvent.READER_DISCONNECTED);
        when(reader.initialize()).thenReturn(CompletableFuture.completedFuture(null));
        monitor.connect();assertThat(sounds).containsExactly(SoundEvent.READER_DISCONNECTED,SoundEvent.READER_RECONNECTED);
        var publisher=mock(org.springframework.context.ApplicationEventPublisher.class);
        doThrow(new IllegalStateException("áudio inválido")).when(publisher).publishEvent(any(Object.class));
        org.springframework.test.util.ReflectionTestUtils.setField(monitor,"feedback",new OperationFeedback(publisher));
        int count=captures.get();monitor.start(l.id());waitFor(()->captures.get()>count);scan(900001);result(RECORDED);
        assertThat(repo.attendance(l.id())).hasSize(1);assertThat(monitor.running()).isTrue();
    }
    @Test void teacherCannotStartOrConnectMonitor(){context.getBean(AuthenticationService.class).login("teacher43",TestSupport.PASSWORD);assertThatThrownBy(() -> monitor.start(null)).isInstanceOf(SecurityException.class);assertThatThrownBy(monitor::connect).isInstanceOf(SecurityException.class);}
    @Test void captureFailureKeepsMonitoringInsteadOfStopping(){
        var l=running();start(l.id());
        pending.get().completeExceptionally(new BiometricException(BiometricException.Reason.CAPTURE,"identificar","ERROR_NO_FINGER_DETECTED"));
        waitFor(() -> captures.get()==2);
        assertThat(monitor.running()).isTrue();assertThat(monitor.snapshot().state()).isEqualTo(WAITING);
        assertThat(repo.attendance(l.id())).isEmpty();
    }
    @Test void repeatedIdenticalIdentificationIsPublishedEachTime(){
        var l=running();var events=new java.util.concurrent.CopyOnWriteArrayList<BiometricAttendanceMonitor.Snapshot>();monitor.subscribe(events::add);
        start(l.id());scan(900001);result(RECORDED);
        waitFor(() -> captures.get()==2);scan(900001);result(ALREADY_PRESENT);assertThat(sounds).contains(SoundEvent.ATTENDANCE_DUPLICATE);
        waitFor(() -> captures.get()==3);scan(900001);
        waitFor(() -> events.stream().filter(e -> e.result()!=null && e.result().status()==ALREADY_PRESENT).count()==2);
    }
    @Test void automaticIdentificationWithoutOpenLessonStillNamesTheStudent(){
        context.getBean(AutomaticBiometricCoordinator.class).tick();
        waitFor(() -> captures.get()>0);scan(900001);
        waitFor(() -> monitor.snapshot().result()!=null);
        var result=monitor.snapshot().result();
        assertThat(result.status()).isEqualTo(NO_LESSON);assertThat(result.student()).isNotNull();
        assertThat(result.student().id()).isEqualTo(pupil.id());assertThat(result.message()).contains("Tente novamente");
    }
    @Test void automaticIdentificationWithoutOpenLessonReportsUnlinkedFinger(){
        context.getBean(AutomaticBiometricCoordinator.class).tick();
        waitFor(() -> captures.get()>0);scan(900002);
        waitFor(() -> monitor.snapshot().result()!=null);
        assertThat(monitor.snapshot().result().status()).isEqualTo(UNASSOCIATED);
    }
}
