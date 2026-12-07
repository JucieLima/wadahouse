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
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

/** The central manager must hand the single native gate to enrollment without stopping monitoring
 * by force, cancelling an idle capture, duplicating a reader owner or creating false absences. */
@Tag("concurrency")
class BiometricDeviceManagerTest {
    private final TestTasks tasks=new TestTasks();
    @TempDir Path directory;
    ConfigurableApplicationContext context;
    BiometricDeviceManager manager;
    BiometricAttendanceMonitor monitor;
    StudentBiometricService biometrics;
    BiometricReader reader;
    final java.util.Map<Long,String> storedContents=new java.util.concurrent.ConcurrentHashMap<>();
    final AtomicReference<String> managedCandidate=new AtomicReference<>(ManagedReaderFixture.content("manager-distinct-finger"));
    private StudentBiometric guardedEnrollment(){return biometrics.enroll(pupil.id(),"Indicador direito",ManagedReaderFixture.interaction());}
    TrainingSessionRepository sessions;
    AcademicTime time;
    Student pupil;
    long lessonId;
    final AtomicReference<CompletableFuture<OptionalLong>> pending = new AtomicReference<>();
    final AtomicReference<CompletableFuture<Void>> enrollment = new AtomicReference<>();
    final AtomicBoolean diagnostic = new AtomicBoolean();
    final AtomicBoolean enrollmentFails = new AtomicBoolean();
    final AtomicInteger activeNative = new AtomicInteger();
    final AtomicInteger maxNative = new AtomicInteger();
    final List<SoundEvent> sounds = new CopyOnWriteArrayList<>();

    @BeforeEach void setup() {
        TestSupport.biometricKey(directory);
        context = TestSupport.start(directory);
        TestSupport.loginDeveloper(context);
        context.getBean(br.com.wadahouse.repository.AcademySettingsRepository.class).updateEnrollmentStrategy(EnrollmentStrategy.CONVENTIONAL);
        time = spy(context.getBean(AcademicTime.class));
        var now = time.at(time.today(), LocalTime.of(0, 0, 20));
        doReturn(now).when(time).now();
        for (Object service : List.of(context.getBean(ClassAttendanceService.class),
                context.getBean(TrainingSessionService.class), context.getBean(BiometricAttendanceMonitor.class),
                context.getBean(OperationalAvailability.class)))
            org.springframework.test.util.ReflectionTestUtils.setField(service, "time", time);

        manager = context.getBean(BiometricDeviceManager.class);
        monitor = context.getBean(BiometricAttendanceMonitor.class);
        biometrics = context.getBean(StudentBiometricService.class);
        sessions = context.getBean(TrainingSessionRepository.class);
        var jdbc = context.getBean(JdbcTemplate.class);
        long teacher = context.getBean(UserRepository.class).insert("manager-teacher", "Professor do gestor",
                TestSupport.HASH, Role.TEACHER, true, null);
        jdbc.update("UPDATE app_user SET must_change_password=0 WHERE id=?", teacher);
        var group = context.getBean(TrainingClassService.class)
                .save(new TrainingClass(null, "Turma do gestor", "", "Jiu-Jitsu", "Livre", null, true, null, null));
        context.getBean(TrainingClassService.class).assignTeacher(group.id(), teacher, true);
        pupil = context.getBean(StudentService.class)
                .save(new Student(null, "Aluno do gestor biométrico", "", "", null, Belt.BLUE, null, true));
        context.getBean(TrainingClassService.class).enroll(group.id(), pupil.id(), "");
        jdbc.update("UPDATE class_enrollment SET enrolled_at=?", now.minus(Duration.ofDays(3)).toString());
        context.getBean(StudentBiometricRepository.class).insert(new StudentBiometric(UUID.randomUUID().toString(),
                pupil.id(), "MANAGER-DEVICE", 900001, "Indicador direito", Instant.now()));
        context.getBean(BiometricTemplateRepository.class).store(context.getBean(StudentBiometricRepository.class).find("MANAGER-DEVICE",900001).orElseThrow(),ManagedReaderFixture.content("existing-fixture-900001"),"test-format");
        var lesson = context.getBean(TrainingSessionService.class).create(new TrainingSessionService.Draft(
                group.id(), time.today(), LocalTime.of(0, 0), LocalTime.of(0, 1), teacher,
                TrainingSession.Type.EXTRAORDINARY, null, "Aula do gestor", false), Set.of());
        lessonId = context.getBean(TrainingSessionService.class).start(lesson.id(), lesson.revision()).id();

        reader = mock(BiometricReader.class);
        ManagedReaderFixture.configure(reader,managedCandidate,id->storedContents.getOrDefault(id,ManagedReaderFixture.content("existing-fixture-"+id)));
        when(reader.templateCompatibility()).thenReturn(CompletableFuture.completedFuture("test-format"));
        when(reader.initialize()).thenReturn(CompletableFuture.completedFuture(null));
        when(reader.information()).thenReturn(CompletableFuture.completedFuture(
                new BiometricReader.Information("Leitor do gestor", "1.6.4", "MANAGER-DEVICE")));
        when(reader.disconnect()).thenReturn(CompletableFuture.completedFuture(null));
        when(reader.templateIds()).thenAnswer(i->CompletableFuture.completedFuture(Set.copyOf(storedContents.keySet())));
        when(reader.diagnostics()).thenReturn(Map.of("Porta serial", "COM5", "SDK", "SDK real",
                "Timeout de captura", "30000ms", "Buzzer físico", "0"));
        when(reader.identifyTimed(any())).thenCallRealMethod();
        when(reader.identify()).thenAnswer(invocation -> {
            if (diagnostic.get()) return CompletableFuture.completedFuture(OptionalLong.of(900001L));
            enterNative();
            var future = new CompletableFuture<OptionalLong>();
            future.whenComplete((value, failure) -> activeNative.decrementAndGet());
            pending.set(future);
            return future;
        });
        when(reader.saveNewTemplate(anyLong(),anyString())).thenAnswer(invocation -> {
            enterNative();
            var future = new CompletableFuture<Void>();
            future.whenComplete((value, failure) -> {activeNative.decrementAndGet();if(failure==null)storedContents.put(invocation.getArgument(0),invocation.getArgument(1));});
            if (enrollmentFails.get()) {
                future.completeExceptionally(new BiometricException(
                        BiometricException.Reason.CAPTURE, "cadastrar", "ERROR_MERGING"));
            } else {
                enrollment.set(future);
            }
            return future;
        });
        when(reader.cancelCapture()).thenAnswer(invocation -> {
            var pendingCapture = pending.get();
            if (pendingCapture != null) pendingCapture.completeExceptionally(
                    new BiometricException(BiometricException.Reason.CANCELED, "identificar", "TEST_CANCEL"));
            return CompletableFuture.completedFuture(null);
        });
        context.getBeanFactory().registerSingleton("testManagerReader", reader);

        var feedback = mock(OperationFeedback.class);
        doAnswer(invocation -> { sounds.add(invocation.getArgument(0)); return null; }).when(feedback).emit(any());
        org.springframework.test.util.ReflectionTestUtils.setField(biometrics, "feedback", feedback);
        org.springframework.test.util.ReflectionTestUtils.setField(monitor, "feedback", feedback);

        monitor.connect();
        monitor.start(lessonId);
        await(() -> pending.get() != null);
    }

    @AfterEach void shutdown() throws Exception {
        var pendingCapture = pending.get();
        if (pendingCapture != null) pendingCapture.complete(OptionalLong.empty());
        var capture = enrollment.get();
        if (capture != null) capture.completeExceptionally(
                new BiometricException(BiometricException.Reason.CANCELED, "cadastrar", "TEST_CANCEL"));
        try { if(monitor!=null)monitor.stop().get(5, TimeUnit.SECONDS); }
        finally {try { tasks.close(); } finally { if(context!=null)context.close(); }}
    }

    private void enterNative() {
        int running = activeNative.incrementAndGet();
        maxNative.accumulateAndGet(running, Math::max);
    }

    private CompletableFuture<?> enrollWithMonitor() {
        return tasks.submit(() -> manager.exclusive(BiometricDeviceManager.ENROLLMENT,
                () -> guardedEnrollment(), () -> false));
    }
    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings={"success","cancel","error"})
    void managedEnrollmentKeepsOneHandoffAcrossAllSamples(String outcome){
        context.getBean(br.com.wadahouse.repository.AcademySettingsRepository.class).updateEnrollmentStrategy(EnrollmentStrategy.MANAGED);
        when(reader.supportsManagedEnrollment()).thenReturn(true);when(reader.sensorFree()).thenReturn(CompletableFuture.completedFuture(true));
        var captures=new AtomicInteger();var stored=new AtomicReference<String>();
        when(reader.captureSample()).thenAnswer(i->{enterNative();try{captures.incrementAndGet();return CompletableFuture.completedFuture(new br.com.wadahouse.service.biometric.BiometricReader.Sample("QQ==",80));}finally{activeNative.decrementAndGet();}});
        when(reader.matches(anyString(),anyString())).thenAnswer(i->CompletableFuture.completedFuture(!i.getArgument(0).equals(ManagedReaderFixture.content("existing-fixture-900001"))&&!i.getArgument(1).equals(ManagedReaderFixture.content("existing-fixture-900001"))||i.getArgument(0).equals(i.getArgument(1))));
        when(reader.merge(anyString(),anyString(),anyString())).thenReturn(outcome.equals("error")?CompletableFuture.failedFuture(new BiometricException(BiometricException.Reason.CAPTURE,"merge","ERROR_MERGING")):CompletableFuture.completedFuture("TQ=="));
        doAnswer(i->{stored.set(i.getArgument(1));return CompletableFuture.completedFuture(null);}).when(reader).saveNewTemplate(anyLong(),anyString());
        when(reader.exportTemplate(anyLong())).thenAnswer(i->CompletableFuture.completedFuture(stored.get()));
        when(reader.matchesById(anyLong(),anyString())).thenReturn(CompletableFuture.completedFuture(true));
        var interaction=new AtomicReference<br.com.wadahouse.service.biometric.EnrollmentSession>();
        interaction.set(new br.com.wadahouse.service.biometric.EnrollmentSession(p->{
            assertThat(monitor.snapshot().state()).isEqualTo(BiometricAttendanceMonitor.State.EXCLUSIVE_OPERATION);
            assertThat(biometrics.gateFree()).isFalse();
            if(p.decision()){if(outcome.equals("cancel")&&p.accepted()==1)interaction.get().cancel();else interaction.get().proceed();}
        }));
        var operation=tasks.submit(()->manager.exclusive(BiometricDeviceManager.ENROLLMENT,()->biometrics.enroll(pupil.id(),"Indicador direito",interaction.get()),()->false));
        await(()->monitor.snapshot().state()==BiometricAttendanceMonitor.State.PREPARING_EXCLUSIVE);
        verify(reader,never()).captureSample();verify(reader,never()).cancelCapture();
        pending.get().complete(OptionalLong.empty());
        if(outcome.equals("success"))assertThat(join(operation)).isInstanceOf(StudentBiometric.class);
        else assertThatThrownBy(()->operation.get(10,TimeUnit.SECONDS)).hasCauseInstanceOf(BiometricException.class);
        assertThat(captures.get()).isEqualTo(outcome.equals("success")?4:outcome.equals("cancel")?1:3);
        await(()->monitor.running()&&monitor.snapshot().state()==BiometricAttendanceMonitor.State.WAITING);
        assertThat(maxNative.get()).isEqualTo(1);verify(reader,never()).enroll(anyLong());
        assertThat(sounds).doesNotContain(SoundEvent.READER_DISCONNECTED,SoundEvent.READER_RECONNECTED);
    }

    @Test void handoffRequestedAfterLoopCheckCannotQueueAnotherCapture() throws Exception {
        monitor.stop().get(5,TimeUnit.SECONDS);
        var blocked=new CompletableFuture<BiometricReader.Information>();var calls=new AtomicInteger();
        var entered=new CountDownLatch(1);var info=new BiometricReader.Information("Leitor do gestor","1.6.4","MANAGER-DEVICE");
        doAnswer(i->{if(calls.incrementAndGet()==2){entered.countDown();return blocked;}return CompletableFuture.completedFuture(info);}).when(reader).information();
        clearInvocations(reader);monitor.allowAutomatic();monitor.start(lessonId);assertThat(entered.await(5,TimeUnit.SECONDS)).isTrue();
        var exclusiveEntered=new CountDownLatch(1);var release=new CompletableFuture<Void>();
        var operation=tasks.submit(()->manager.exclusive("Teste de passagem de controle",()->{exclusiveEntered.countDown();release.join();return true;},()->false));
        try{
            await(monitor::exclusiveHold);blocked.complete(info);
            assertThat(exclusiveEntered.await(5,TimeUnit.SECONDS)).isTrue();
            verify(reader,never()).identify();assertThat(activeNative.get()).isZero();
            release.complete(null);assertThat(operation.get(5,TimeUnit.SECONDS)).isEqualTo(true);
            await(()->activeNative.get()==1);assertThat(maxNative.get()).isEqualTo(1);
        }finally{blocked.complete(info);release.complete(null);}
    }

    @Test void enrollmentWaitsForNaturalCaptureEndAndResumesMonitoring() {
        var operation = enrollWithMonitor();
        await(() -> monitor.snapshot().state() == BiometricAttendanceMonitor.State.PREPARING_EXCLUSIVE);
        assertThat(operation.isDone()).isFalse();
        verify(reader, never()).enroll(anyLong());

        pending.get().complete(OptionalLong.empty());
        await(() -> enrollment.get() != null);
        assertThat(monitor.snapshot().message())
                .isEqualTo("Leitor temporariamente ocupado. Aguarde a conclusão do cadastro.");
        assertThat(operation.isDone()).isFalse();

        enrollment.get().complete(null);
        var association = (StudentBiometric) join(operation);
        assertThat(association.fingerLabel()).isEqualTo("Indicador direito");
        await(() -> monitor.running() && monitor.snapshot().state() == BiometricAttendanceMonitor.State.WAITING);
        assertThat(maxNative.get()).isEqualTo(1);
        assertThat(sounds).filteredOn(s->s!=SoundEvent.ENROLLMENT_CAPTURE_SUCCESS).containsExactly(SoundEvent.ENROLLMENT_SUCCESS);
        assertThat(sounds).doesNotContain(SoundEvent.READER_DISCONNECTED, SoundEvent.READER_RECONNECTED);
        assertThat(sessions.attendance(lessonId)).isEmpty();
    }
    @Test void fingerFinishingIdentificationDuringHandoffDoesNotRecordAttendanceOrEmitItsResult(){
        var operation=enrollWithMonitor();
        await(()->monitor.snapshot().state()==BiometricAttendanceMonitor.State.PREPARING_EXCLUSIVE);
        pending.get().complete(OptionalLong.of(900001L));
        await(()->enrollment.get()!=null);
        assertThat(sessions.attendance(lessonId)).isEmpty();assertThat(sounds).filteredOn(s->s!=SoundEvent.ENROLLMENT_CAPTURE_SUCCESS).isEmpty();
        enrollment.get().complete(null);join(operation);
        assertThat(sounds).filteredOn(s->s!=SoundEvent.ENROLLMENT_CAPTURE_SUCCESS).containsExactly(SoundEvent.ENROLLMENT_SUCCESS);
        assertThat(sessions.attendance(lessonId)).isEmpty();verify(reader,never()).cancelCapture();
    }

    @Test void cancelWhileWaitingForHandoffDoesNotStartCaptureAndKeepsMonitor() {
        var operation = enrollWithMonitor();
        await(() -> monitor.snapshot().state() == BiometricAttendanceMonitor.State.PREPARING_EXCLUSIVE);
        manager.cancelRequest();
        assertThatThrownBy(operation::join).hasCauseInstanceOf(BiometricDeviceManager.OperationCanceled.class);
        verify(reader, never()).enroll(anyLong());
        assertThat(monitor.running()).isTrue();
        assertThat(monitor.snapshot().state()).isEqualTo(BiometricAttendanceMonitor.State.WAITING);
        assertThat(sounds).filteredOn(s->s!=SoundEvent.ENROLLMENT_CAPTURE_SUCCESS).isEmpty();
    }

    @Test void recoverableEnrollmentFailureResumesMonitoringWithoutAttendance() {
        enrollmentFails.set(true);
        var operation = enrollWithMonitor();
        await(() -> monitor.snapshot().state() == BiometricAttendanceMonitor.State.PREPARING_EXCLUSIVE);
        pending.get().complete(OptionalLong.empty());
        assertThatThrownBy(operation::join).hasCauseInstanceOf(StudentBiometricService.EnrollmentFailure.class);
        await(() -> monitor.running() && monitor.snapshot().state() == BiometricAttendanceMonitor.State.WAITING);
        assertThat(sounds).contains(SoundEvent.ENROLLMENT_ERROR);
        assertThat(sounds).doesNotContain(SoundEvent.ENROLLMENT_SUCCESS,
                SoundEvent.READER_DISCONNECTED, SoundEvent.READER_RECONNECTED);
        assertThat(sessions.attendance(lessonId)).isEmpty();
        assertThat(maxNative.get()).isEqualTo(1);
    }

    @Test void localUnlinkRemainsAvailableWhileMonitoringIsActive() {
        var repository = context.getBean(StudentBiometricRepository.class);
        var association = repository.find("MANAGER-DEVICE", 900001L).orElseThrow();
        assertThat(monitor.running()).isTrue();

        biometrics.unlink(association.id(), true);

        assertThat(repository.find(association.id())).isEmpty();
        assertThat(monitor.running()).isTrue();
        assertThat(maxNative.get()).isEqualTo(1);
    }

    @Test void localUnlinkRemainsAvailableWhenReaderIsDisconnected() {
        var repository = context.getBean(StudentBiometricRepository.class);
        var association = repository.find("MANAGER-DEVICE", 900001L).orElseThrow();
        monitor.stop().join();
        when(reader.information()).thenReturn(CompletableFuture.failedFuture(
                new BiometricException(BiometricException.Reason.COMMUNICATION, "consultar", "ERROR_COMM_USB")));

        biometrics.unlink(association.id(), true);

        assertThat(repository.find(association.id())).isEmpty();
    }

    @Test void inspectionAndInternalQueriesInsideOneExclusiveOperationDoNotRestartMonitoring() {
        var operation = tasks.submit(() -> manager.exclusive(BiometricDeviceManager.MAINTENANCE, () -> {
            manager.inspect();
            return biometrics.listChecked(pupil.id()).size();
        }, () -> false));
        await(() -> monitor.snapshot().state() == BiometricAttendanceMonitor.State.PREPARING_EXCLUSIVE);
        pending.get().complete(OptionalLong.empty());

        assertThat(join(operation)).isEqualTo(1);
        await(() -> monitor.running() && monitor.snapshot().state() == BiometricAttendanceMonitor.State.WAITING);
        assertThat(maxNative.get()).isEqualTo(1);
    }

    @Test void deletesOnlySelectedTemplateWhileMonitoringRemainsActive() {
        var templates = new CopyOnWriteArraySet<Long>();
        templates.add(900001L);
        var repository = context.getBean(StudentBiometricRepository.class);
        var second = new StudentBiometric(UUID.randomUUID().toString(), pupil.id(), "MANAGER-DEVICE",
                900002, "Médio direito", Instant.now());
        repository.insert(second);
        templates.add(second.templateId());
        when(reader.templateIds()).thenAnswer(invocation -> CompletableFuture.completedFuture(Set.copyOf(templates)));
        when(reader.deleteTemplate(anyLong())).thenAnswer(invocation -> {
            templates.remove(invocation.getArgument(0));
            return CompletableFuture.completedFuture(null);
        });

        var operation = tasks.submit(() -> manager.exclusive(BiometricDeviceManager.MAINTENANCE,
                () -> { biometrics.deleteFromDevice("MANAGER-DEVICE", second.templateId(), second.id(), true);
                    return Boolean.TRUE; }, () -> false));
        await(() -> monitor.snapshot().state() == BiometricAttendanceMonitor.State.PREPARING_EXCLUSIVE);
        pending.get().complete(OptionalLong.empty());

        assertThat(join(operation)).isEqualTo(Boolean.TRUE);
        assertThat(templates).containsExactly(900001L);
        assertThat(repository.find(second.id())).isEmpty();
        assertThat(repository.find("MANAGER-DEVICE", 900001L)).hasValueSatisfying(
                association -> assertThat(association.studentId()).isEqualTo(pupil.id()));
        await(() -> monitor.running() && monitor.snapshot().state() == BiometricAttendanceMonitor.State.WAITING);
        assertThat(maxNative.get()).isEqualTo(1);
    }

    @Test void diagnosticIdentificationRecordsNothingAndResumesMonitoring() {
        var operation = tasks.submit(manager::testIdentification);
        await(() -> monitor.snapshot().state() == BiometricAttendanceMonitor.State.PREPARING_EXCLUSIVE);
        diagnostic.set(true);
        pending.get().complete(OptionalLong.empty());
        var identification = (StudentBiometricService.Identification) join(operation);
        assertThat(identification.status()).isEqualTo(StudentBiometricService.IdentificationStatus.IDENTIFIED);
        assertThat(sessions.attendance(lessonId)).isEmpty();
        await(() -> monitor.running() && monitor.snapshot().state() == BiometricAttendanceMonitor.State.WAITING);
        assertThat(maxNative.get()).isEqualTo(1);
        assertThat(sounds).doesNotContain(SoundEvent.READER_DISCONNECTED, SoundEvent.READER_RECONNECTED);
    }

    private static Object join(CompletableFuture<?> future) {
        try { return future.get(10, TimeUnit.SECONDS); }
        catch (InterruptedException failure) { Thread.currentThread().interrupt(); throw new AssertionError(failure); }
        catch (ExecutionException | TimeoutException failure) { throw new AssertionError(failure.getCause()); }
    }

    private static void await(BooleanSupplier condition) {
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(8);
        while (!condition.getAsBoolean() && System.nanoTime() < end) {
            try { Thread.sleep(25); } catch (InterruptedException failure) { throw new AssertionError(failure); }
        }
        assertThat(condition.getAsBoolean()).isTrue();
    }
}
