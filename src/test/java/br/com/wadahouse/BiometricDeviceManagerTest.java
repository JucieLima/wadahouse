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
class BiometricDeviceManagerTest {
    @TempDir Path directory;
    ConfigurableApplicationContext context;
    BiometricDeviceManager manager;
    BiometricAttendanceMonitor monitor;
    StudentBiometricService biometrics;
    BiometricReader reader;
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
        var lesson = context.getBean(TrainingSessionService.class).create(new TrainingSessionService.Draft(
                group.id(), time.today(), LocalTime.of(0, 0), LocalTime.of(0, 1), teacher,
                TrainingSession.Type.EXTRAORDINARY, null, "Aula do gestor", false), Set.of());
        lessonId = context.getBean(TrainingSessionService.class).start(lesson.id(), lesson.revision()).id();

        reader = mock(BiometricReader.class);
        when(reader.exportTemplate(anyLong())).thenAnswer(i->CompletableFuture.completedFuture("TEST-ONLY-TEMPLATE-"+i.getArgument(0)));
        when(reader.templateCompatibility()).thenReturn(CompletableFuture.completedFuture("test-format"));
        when(reader.initialize()).thenReturn(CompletableFuture.completedFuture(null));
        when(reader.information()).thenReturn(CompletableFuture.completedFuture(
                new BiometricReader.Information("Leitor do gestor", "1.6.4", "MANAGER-DEVICE")));
        when(reader.disconnect()).thenReturn(CompletableFuture.completedFuture(null));
        when(reader.templateIds()).thenReturn(CompletableFuture.completedFuture(Set.of()));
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
        when(reader.enroll(anyLong())).thenAnswer(invocation -> {
            enterNative();
            var future = new CompletableFuture<Void>();
            future.whenComplete((value, failure) -> activeNative.decrementAndGet());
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
        monitor.stop().get(5, TimeUnit.SECONDS);
        context.close();
    }

    private void enterNative() {
        int running = activeNative.incrementAndGet();
        maxNative.accumulateAndGet(running, Math::max);
    }

    private CompletableFuture<?> enrollWithMonitor() {
        return CompletableFuture.supplyAsync(() -> manager.exclusive(BiometricDeviceManager.ENROLLMENT,
                () -> biometrics.enroll(pupil.id(), "Indicador direito"), () -> false));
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
        assertThat(sounds).containsExactly(SoundEvent.ENROLLMENT_SUCCESS);
        assertThat(sounds).doesNotContain(SoundEvent.READER_DISCONNECTED, SoundEvent.READER_RECONNECTED);
        assertThat(sessions.attendance(lessonId)).isEmpty();
    }

    @Test void cancelWhileWaitingForHandoffDoesNotStartCaptureAndKeepsMonitor() {
        var operation = enrollWithMonitor();
        await(() -> monitor.snapshot().state() == BiometricAttendanceMonitor.State.PREPARING_EXCLUSIVE);
        manager.cancelRequest();
        assertThatThrownBy(operation::join).hasCauseInstanceOf(BiometricDeviceManager.OperationCanceled.class);
        verify(reader, never()).enroll(anyLong());
        assertThat(monitor.running()).isTrue();
        assertThat(monitor.snapshot().state()).isEqualTo(BiometricAttendanceMonitor.State.WAITING);
        assertThat(sounds).isEmpty();
    }

    @Test void recoverableEnrollmentFailureResumesMonitoringWithoutAttendance() {
        enrollmentFails.set(true);
        var operation = enrollWithMonitor();
        await(() -> monitor.snapshot().state() == BiometricAttendanceMonitor.State.PREPARING_EXCLUSIVE);
        pending.get().complete(OptionalLong.empty());
        assertThatThrownBy(operation::join).hasCauseInstanceOf(StudentBiometricService.EnrollmentFailure.class);
        await(() -> monitor.running() && monitor.snapshot().state() == BiometricAttendanceMonitor.State.WAITING);
        assertThat(sounds).contains(SoundEvent.ENROLLMENT_CAPTURE_ERROR);
        assertThat(sounds).doesNotContain(SoundEvent.ENROLLMENT_ERROR, SoundEvent.ENROLLMENT_SUCCESS,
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
        var operation = CompletableFuture.supplyAsync(() -> manager.exclusive(BiometricDeviceManager.MAINTENANCE, () -> {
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

        var operation = CompletableFuture.supplyAsync(() -> manager.exclusive(BiometricDeviceManager.MAINTENANCE,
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
        var operation = CompletableFuture.supplyAsync(manager::testIdentification);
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
