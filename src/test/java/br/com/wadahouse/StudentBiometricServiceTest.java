package br.com.wadahouse;

import br.com.wadahouse.model.*;
import br.com.wadahouse.repository.*;
import br.com.wadahouse.service.*;
import br.com.wadahouse.service.biometric.*;
import java.nio.file.Path;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import static br.com.wadahouse.service.StudentBiometricService.IdentificationStatus.*;
import static br.com.wadahouse.service.StudentBiometricService.Presence.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class StudentBiometricServiceTest {
    private final TestTasks tasks=new TestTasks();
    @TempDir Path directory;
    private ConfigurableApplicationContext context;
    private StudentBiometricService service;
    private StudentBiometricRepository associations;
    private JdbcTemplate jdbc;
    private Student student;
    private BiometricReader reader;
    private final java.util.Map<Long,String> contents=new java.util.concurrent.ConcurrentHashMap<>();
    private final AtomicReference<String> candidate=new AtomicReference<>(ManagedReaderFixture.content("fixture-initial"));
    private final java.util.concurrent.atomic.AtomicInteger captureSequence=new java.util.concurrent.atomic.AtomicInteger();
    private String content(long id){return contents.getOrDefault(id,ManagedReaderFixture.content("external-fixture-"+id));}
    private StudentBiometric guardedEnroll(long studentId,String finger){candidate.set(ManagedReaderFixture.content("distinct-fixture-finger-"+captureSequence.incrementAndGet()));return service.enroll(studentId,finger,ManagedReaderFixture.interaction());}
    private StudentBiometric guardedLink(long studentId,long id,String finger,boolean confirmed){candidate.set(content(id));return service.linkExisting(studentId,id,finger,confirmed);}
    private StudentBiometric guardedLink(long studentId,String serial,long id,String finger,boolean confirmed){candidate.set(content(id));return service.linkExisting(studentId,serial,id,finger,confirmed);}
    private final Set<Long> deviceIds = ConcurrentHashMap.newKeySet();
    private final AtomicReference<String> serial = new AtomicReference<>("fake-device-A");

    java.util.List<br.com.wadahouse.model.SoundEvent> sounds=new java.util.concurrent.CopyOnWriteArrayList<>();
    @BeforeEach void start() {
        TestSupport.biometricKey(directory);
        context = TestSupport.start(directory);
        TestSupport.loginDeveloper(context);
        service = context.getBean(StudentBiometricService.class);
        context.getBean(br.com.wadahouse.repository.AcademySettingsRepository.class).updateEnrollmentStrategy(EnrollmentStrategy.CONVENTIONAL);
        var feedback=mock(OperationFeedback.class);
        doAnswer(i->{sounds.add(i.getArgument(0));return null;}).when(feedback).emit(any());
        org.springframework.test.util.ReflectionTestUtils.setField(service,"feedback",feedback);
        associations = context.getBean(StudentBiometricRepository.class);
        jdbc = context.getBean(JdbcTemplate.class);
        student = context.getBean(StudentService.class).save(new Student(null, "Aluno fictício", "", "", null, Belt.BLUE, null, true));
        reader = mock(BiometricReader.class);
        ManagedReaderFixture.configure(reader,candidate,this::content);
        when(reader.templateCompatibility()).thenReturn(CompletableFuture.completedFuture("test-format"));
        when(reader.initialize()).thenReturn(CompletableFuture.completedFuture(null));
        when(reader.information()).thenAnswer(i -> CompletableFuture.completedFuture(new BiometricReader.Information("simulado", "test", serial.get())));
        when(reader.templateIds()).thenAnswer(i -> CompletableFuture.completedFuture(Set.copyOf(deviceIds)));
        when(reader.saveNewTemplate(anyLong(),anyString())).thenAnswer(i -> {
            long id = i.getArgument(0);contents.put(id,i.getArgument(1));
            if (!deviceIds.add(id)) return CompletableFuture.failedFuture(new BiometricException(BiometricException.Reason.ID_OCCUPIED, "cadastrar", "ERROR_BUSY_ID"));
            return CompletableFuture.completedFuture(null);
        });
        when(reader.cancelCapture()).thenReturn(CompletableFuture.completedFuture(null));
        when(reader.deleteTemplate(anyLong())).thenAnswer(i -> {
            deviceIds.remove(i.getArgument(0)); return CompletableFuture.completedFuture(null);
        });
        when(reader.identify()).thenReturn(CompletableFuture.completedFuture(OptionalLong.empty()));
        // Register a pure Java mock only after startup. The production SDK is never initialized by these tests.
        context.getBeanFactory().registerSingleton("testBiometricReader", reader);
    }

    @AfterEach void stop() { try { tasks.close(); } finally { if (context != null) context.close(); } }

    private StudentBiometric enroll() { service.connect(); return guardedEnroll(student.id(), "Indicador direito"); }

    @Test void encryptsTemplatesAndDetectsMetadataOrCiphertextTampering() {
        var a=enroll();var vault=context.getBean(BiometricTemplateRepository.class);
        String value=content(a.templateId());
        assertThat(vault.read(a.deviceSerial(),a.templateId())).contains(value);
        byte[] encrypted=jdbc.queryForObject("SELECT encrypted FROM biometric_template",byte[].class);
        assertThat(new String(encrypted,java.nio.charset.StandardCharsets.UTF_8)).doesNotContain(value);
        jdbc.update("UPDATE biometric_template SET finger_label='alterado'");
        assertThatThrownBy(()->vault.read(a.deviceSerial(),a.templateId())).hasMessageContaining("proteção");
    }

    @Test void failedExtractionPreservesHardwareAndJournalWithoutAnnouncingSuccess() {
        service.connect();when(reader.exportTemplate(anyLong())).thenReturn(CompletableFuture.failedFuture(new IllegalStateException("Extração indisponível")));
        assertThatThrownBy(()->guardedEnroll(student.id(),"Indicador")).isInstanceOf(StudentBiometricService.EnrollmentFailure.class);
        assertThat(deviceIds).hasSize(1);assertThat(service.pending()).hasSize(1);
        assertThat(service.list(student.id())).isEmpty();assertThat(sounds).doesNotContain(SoundEvent.ENROLLMENT_SUCCESS);
        assertThat(context.getBean(BiometricTemplateRepository.class).ids(serial.get())).containsExactly(service.pending().getFirst().templateId());
    }

    @Test void divergentImportNeverOverwritesValidOriginal() {
        var a=enroll();var vault=context.getBean(BiometricTemplateRepository.class);
        assertThatThrownBy(()->vault.store(a,"DIVERGENT","test-format")).hasMessageContaining("preservado");
        assertThat(vault.read(a.deviceSerial(),a.templateId())).contains(content(a.templateId()));
    }

    @Test void coordinatedDeletionRetainsCiphertextUntilLocalTransactionCanCommit() {
        var a=enroll();var vault=context.getBean(BiometricTemplateRepository.class);
        jdbc.execute("CREATE TRIGGER fail_vault_delete BEFORE DELETE ON biometric_template BEGIN SELECT RAISE(ABORT,'test'); END");
        assertThatThrownBy(()->service.deleteFromDevice(a.deviceSerial(),a.templateId(),a.id(),true)).isInstanceOf(StudentBiometricService.DeletionFailure.class);
        assertThat(deviceIds).doesNotContain(a.templateId());assertThat(vault.ids(a.deviceSerial())).contains(a.templateId());
        assertThat(associations.find(a.id())).contains(a);
        jdbc.execute("DROP TRIGGER fail_vault_delete");
        service.deleteFromDevice(a.deviceSerial(),a.templateId(),a.id(),true);
        assertThat(vault.ids(a.deviceSerial())).isEmpty();assertThat(associations.find(a.id())).isEmpty();
        verify(reader,times(1)).deleteTemplate(a.templateId());
    }

    @Test void enrollsMultipleFingersAndPersistsIndependentReferences() {
        deviceIds.add(900001L);
        var first = enroll();
        var second = guardedEnroll(student.id(), "Indicador esquerdo");
        assertThat(first.id()).isNotEqualTo(second.id());
        assertThat(first.templateId()).isNotEqualTo(student.id()).isNotEqualTo(900001L);
        assertThat(second.templateId()).isNotEqualTo(first.templateId());
        assertThat(service.list(student.id())).hasSize(2);
        assertThat(sounds).filteredOn(s->s!=SoundEvent.ENROLLMENT_CAPTURE_SUCCESS).containsExactly(br.com.wadahouse.model.SoundEvent.ENROLLMENT_SUCCESS,br.com.wadahouse.model.SoundEvent.ENROLLMENT_SUCCESS);
        assertThat(associations.find(serial.get(), first.templateId())).contains(first);
        assertThat(jdbc.queryForList("SELECT state FROM biometric_operation", String.class)).containsOnly("LINKED");
        assertThat(jdbc.queryForList("SELECT actor_id FROM biometric_operation", Long.class)).doesNotContainNull();
        assertThat(jdbc.queryForList("SELECT name FROM sqlite_master WHERE type='table' AND name='access_attempt'", String.class)).isEmpty();
        assertThat(jdbc.query("PRAGMA table_info(student_biometrics)", (rs, row) -> rs.getString("name")))
                .containsExactly("id", "student_id", "device_serial", "template_id", "finger_label", "created_at");
    }

    @Test void associationSurvivesApplicationRestartWithoutHardware() {
        var association = enroll();
        context.close();
        context = TestSupport.start(directory);
        TestSupport.loginDeveloper(context);
        var afterRestart = context.getBean(StudentBiometricService.class);
        assertThat(afterRestart.enabled()).isFalse();
        assertThat(afterRestart.list(student.id())).extracting(row -> row.association().id()).containsExactly(association.id());
        assertThatThrownBy(afterRestart::connect).isInstanceOf(IllegalStateException.class).hasMessageContaining("desabilitada");
    }

    @Test void requiresSavedActiveStudentAndConnectedReader() {
        assertThatThrownBy(() -> guardedEnroll(999999, "")).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("não encontrado");
        assertThatThrownBy(() -> guardedEnroll(student.id(), "")).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("conexão é automática");
        context.getBean(StudentService.class).deactivate(student.id());
        assertThatThrownBy(() -> guardedEnroll(student.id(), "")).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("inativo");
        verify(reader, never()).saveNewTemplate(anyLong(),anyString());
        verify(reader, never()).initialize();
    }

    @Test void refusesUnavailableReaderAndDoesNotAutomaticallyInitializeIt() {
        when(reader.initialize()).thenReturn(CompletableFuture.failedFuture(new BiometricException(BiometricException.Reason.COMMUNICATION, "inicializar", "ERROR_NO_DEVICE")));
        assertThatThrownBy(service::connect).isInstanceOf(BiometricException.class);
        assertThat(service.list(student.id())).isEmpty();
        verify(reader, never()).saveNewTemplate(anyLong(),anyString());
    }

    @Test void linkingAnExistingTemplateRequiresConfirmationAndNeverCaptures() {
        deviceIds.add(900001L);
        service.connect();
        assertThatThrownBy(() -> guardedLink(student.id(), 900001, "Teste", false)).hasMessageContaining("Confirmação");
        assertThat(service.list(student.id())).isEmpty();
        var association = guardedLink(student.id(), 900001, "Teste confirmado", true);
        assertThat(association.templateId()).isEqualTo(900001);
        assertThatThrownBy(() -> guardedLink(student.id(), 900001, "", true)).hasMessageContaining("já possui");
        assertThatThrownBy(() -> guardedLink(student.id(), 999, "", true)).hasMessageContaining("não existe");
        verify(reader, never()).saveNewTemplate(anyLong(),anyString());
    }

    @Test void uniquenessIsEnforcedByDatabaseForSameOrDifferentStudent() {
        var first = enroll();
        Student other = context.getBean(StudentService.class).save(new Student(null, "Outro aluno", "", "", null, null, null, true));
        for (long id : List.of(student.id(), other.id())) {
            var duplicate = new StudentBiometric(UUID.randomUUID().toString(), id, first.deviceSerial(), first.templateId(), "", Instant.now());
            assertThatThrownBy(() -> associations.insert(duplicate)).isInstanceOf(DataAccessException.class);
        }
        assertThat(service.list(student.id())).hasSize(1);
        assertThat(service.list(other.id())).isEmpty();
    }

    @Test void identificationResolvesOnlyTheOriginatingDeviceAndHandlesUnknownTemplates() {
        var association = enroll();
        when(reader.identify()).thenReturn(CompletableFuture.completedFuture(OptionalLong.of(association.templateId())));
        var result = service.identify();
        assertThat(result.status()).isEqualTo(IDENTIFIED);
        assertThat(result.student().fullName()).isEqualTo(student.fullName());
        assertThat(result.student().belt()).isEqualTo(Belt.BLUE);
        when(reader.identify()).thenReturn(CompletableFuture.completedFuture(OptionalLong.of(900001)));
        assertThat(service.identify().status()).isEqualTo(UNASSOCIATED);
        when(reader.identify()).thenReturn(CompletableFuture.completedFuture(OptionalLong.empty()));
        assertThat(service.identify().status()).isEqualTo(NOT_RECOGNIZED);
        serial.set("fake-device-B");
        assertThatThrownBy(service::identify).hasMessageContaining("dispositivo mudou");
        service.connect();
        when(reader.identify()).thenReturn(CompletableFuture.completedFuture(OptionalLong.of(association.templateId())));
        assertThat(service.identify().status()).isEqualTo(UNASSOCIATED);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM sqlite_master WHERE type='table' AND name='access_attempt'", Integer.class)).isZero();
    }

    @Test void missingTemplateIsReportedWithoutDeletingLocalLink() {
        var association = enroll();
        deviceIds.remove(association.templateId());
        assertThat(service.listChecked(student.id())).extracting(StudentBiometricService.Listed::presence).containsExactly(MISSING);
        assertThat(service.list(student.id())).hasSize(1);
        assertThat(service.list(student.id()).getFirst().presence()).isEqualTo(NOT_CHECKED);
    }

    @Test void deactivationPreservesLinkButBlocksEnrollmentAndReportsInactiveIdentification() {
        var association = enroll();
        context.getBean(StudentService.class).deactivate(student.id());
        assertThat(service.list(student.id())).hasSize(1);
        assertThatThrownBy(() -> guardedEnroll(student.id(), "")).hasMessageContaining("inativo");
        assertThatThrownBy(() -> guardedLink(student.id(), 900001, "", true)).hasMessageContaining("inativo");
        when(reader.identify()).thenReturn(CompletableFuture.completedFuture(OptionalLong.of(association.templateId())));
        assertThat(service.identify().status()).isEqualTo(INACTIVE_STUDENT);
    }

    @Test void localUnlinkPreservesPrimaryTemplateUntilCoordinatedDeletion() {
        var association = enroll();
        assertThatThrownBy(() -> jdbc.update("DELETE FROM student WHERE id = ?", student.id())).isInstanceOf(DataAccessException.class);
        assertThatThrownBy(() -> service.unlink(association.id(), false)).hasMessageContaining("Confirmação");
        service.unlink(association.id(), true);
        assertThat(deviceIds).contains(association.templateId());
        assertThat(service.inspect().unassociatedIds()).contains(association.templateId());
        assertThat(service.list(student.id())).isEmpty();
        assertThatThrownBy(() -> jdbc.update("DELETE FROM student WHERE id = ?", student.id())).isInstanceOf(DataAccessException.class);
        service.deleteFromDevice(serial.get(),association.templateId(),null,true);
        jdbc.update("DELETE FROM student WHERE id = ?", student.id());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM biometric_operation WHERE student_id IS NULL", Integer.class)).isEqualTo(2);
        verify(reader, times(1)).saveNewTemplate(anyLong(),anyString());
    }

    @ParameterizedTest @EnumSource(value = BiometricException.Reason.class, names = {"ID_OCCUPIED", "CAPTURE", "COMMUNICATION", "CANCELED", "TIMEOUT", "UNAVAILABLE"})
    void failedCaptureDoesNotCreateAssociationAndKeepsRecoveryMetadata(BiometricException.Reason reason) {
        service.connect();
        doReturn(CompletableFuture.failedFuture(new BiometricException(reason, "cadastrar", reason.name()))).when(reader).saveNewTemplate(anyLong(),anyString());
        assertThatThrownBy(() -> guardedEnroll(student.id(), "")).isInstanceOf(StudentBiometricService.EnrollmentFailure.class);
        assertThat(service.list(student.id())).isEmpty();
        assertThat(service.pending()).hasSize(1);
        assertThat(service.pending().getFirst().state()).isEqualTo("REVIEW_REQUIRED");
        var expectedSound = switch (reason) {
            case CANCELED -> null;
            case CAPTURE, TIMEOUT -> br.com.wadahouse.model.SoundEvent.ENROLLMENT_ERROR;
            default -> br.com.wadahouse.model.SoundEvent.ENROLLMENT_ERROR;
        };
        if (expectedSound == null) assertThat(sounds).filteredOn(s->s!=SoundEvent.ENROLLMENT_CAPTURE_SUCCESS).isEmpty(); else assertThat(sounds).filteredOn(s->s!=SoundEvent.ENROLLMENT_CAPTURE_SUCCESS).containsExactly(expectedSound);
        assertThat(jdbc.queryForObject("SELECT detail_code FROM biometric_operation", String.class)).isEqualTo(reason.name());
    }

    @Test void databaseFailureAfterEnrollmentIsRecoverableWithoutCompensatingDeletion() {
        service.connect();
        jdbc.execute("""
                CREATE TRIGGER simulate_failed_association BEFORE INSERT ON student_biometrics
                BEGIN SELECT RAISE(ABORT, 'simulated database failure'); END
                """);
        assertThatThrownBy(() -> guardedEnroll(student.id(), "Teste"))
                .isInstanceOf(StudentBiometricService.EnrollmentFailure.class).hasMessageContaining("Não repita");
        assertThat(service.list(student.id())).isEmpty();
        var pending = service.pending().getFirst();
        assertThat(deviceIds).contains(pending.templateId());
        assertThat(service.inspect().unassociatedIds()).contains(pending.templateId());
        jdbc.execute("DROP TRIGGER simulate_failed_association");
        assertThatThrownBy(()->guardedLink(student.id(), pending.templateId(), "Recuperado", true)).hasMessageContaining("preservado");
        guardedLink(student.id(), pending.templateId(), "Teste", true);
        assertThat(service.pending()).isEmpty();
        assertThat(service.list(student.id())).hasSize(1);
        verify(reader, times(1)).saveNewTemplate(anyLong(),anyString());
    }

    @Test void failureToReserveInDatabasePreventsHardwareCapture() {
        service.connect();
        jdbc.execute("""
                CREATE TRIGGER fail_reservation BEFORE INSERT ON biometric_operation
                BEGIN SELECT RAISE(ABORT, 'simulated reservation failure'); END
                """);
        assertThatThrownBy(() -> guardedEnroll(student.id(), "")).isInstanceOf(DataAccessException.class);
        verify(reader, never()).saveNewTemplate(anyLong(),anyString());
    }

    @Test void inventoryListsLinkedAndOrphanTemplatesFromOnlyTheConnectedDevice() {
        var linked = enroll();
        deviceIds.add(900001L);
        var inventory = service.inspect();
        assertThat(inventory.templates()).hasSize(2);
        var owned = inventory.templates().stream().filter(row -> row.templateId() == linked.templateId()).findFirst().orElseThrow();
        assertThat(owned.student().id()).isEqualTo(student.id());
        assertThat(owned.association().fingerLabel()).isEqualTo("Indicador direito");
        var orphan = inventory.templates().stream().filter(row -> row.templateId() == 900001).findFirst().orElseThrow();
        assertThat(orphan.association()).isNull(); assertThat(orphan.student()).isNull();
        assertThat(inventory.unassociatedIds()).containsExactly(900001L);
    }

    @Test void successfulRetryClosesEarlierDeletionReview() {
        var linked = enroll();
        doReturn(CompletableFuture.failedFuture(
                new BiometricException(BiometricException.Reason.TIMEOUT, "excluir", "ERROR_CAPTURE_TIMEOUT")))
                .when(reader).deleteTemplate(linked.templateId());
        assertThatThrownBy(() -> service.deleteFromDevice(serial.get(), linked.templateId(), linked.id(), true))
                .isInstanceOf(StudentBiometricService.DeletionFailure.class);
        assertThat(service.inspect().pendingDeletions()).hasSize(1);

        doAnswer(i -> { deviceIds.remove(i.getArgument(0)); return CompletableFuture.completedFuture(null); })
                .when(reader).deleteTemplate(linked.templateId());
        service.deleteFromDevice(serial.get(), linked.templateId(), linked.id(), true);

        assertThat(associations.find(linked.id())).isEmpty();
        assertThat(service.inspect().pendingDeletions()).isEmpty();
        assertThat(jdbc.queryForList("SELECT state FROM biometric_deletion", String.class)).containsOnly("COMPLETED");
        assertThat(jdbc.queryForList("SELECT detail_code FROM biometric_deletion", String.class))
                .containsExactlyInAnyOrder("SUCCESS", "RECONCILED_RETRY");
    }

    @Test void retryAfterPhysicalDeletionReconcilesWithoutSendingAnotherNativeCommand() {
        var linked = enroll();
        jdbc.execute("CREATE TRIGGER fail_local_delete BEFORE DELETE ON student_biometrics BEGIN SELECT RAISE(ABORT, 'test failure'); END");
        assertThatThrownBy(() -> service.deleteFromDevice(serial.get(), linked.templateId(), linked.id(), true))
                .isInstanceOf(StudentBiometricService.DeletionFailure.class);
        jdbc.execute("DROP TRIGGER fail_local_delete");
        assertThat(deviceIds).doesNotContain(linked.templateId());
        assertThat(associations.find(linked.id())).contains(linked);
        assertThat(service.inspect().pendingDeletions()).hasSize(1);
        clearInvocations(reader);

        service.deleteFromDevice(serial.get(), linked.templateId(), linked.id(), true);

        verify(reader, never()).deleteTemplate(anyLong());
        assertThat(associations.find(linked.id())).isEmpty();
        assertThat(service.inspect().pendingDeletions()).isEmpty();
        assertThat(jdbc.queryForObject("SELECT detail_code FROM biometric_deletion", String.class))
                .isEqualTo("RECONCILED_ABSENT");
    }

    @Test void deletesOnlySelectedTemplateAndItsOwnLocalAssociation() {
        var first = enroll();
        var second = guardedEnroll(student.id(), "Outro dedo");
        deviceIds.add(900001L);
        service.deleteFromDevice(serial.get(), first.templateId(), first.id(), true);
        assertThat(deviceIds).containsExactlyInAnyOrder(second.templateId(), 900001L);
        assertThat(associations.find(first.id())).isEmpty();
        assertThat(associations.find(second.id())).contains(second);
        assertThat(jdbc.queryForObject("SELECT state FROM biometric_deletion", String.class)).isEqualTo("COMPLETED");
        assertThat(service.inspect().pendingDeletions()).isEmpty();
        verify(reader).deleteTemplate(first.templateId());
    }

    @Test void deletesOrphanTemplateWithoutSelectingAStudent() {
        deviceIds.add(900001L); service.connect();
        service.deleteFromDevice(serial.get(), 900001, null, true);
        assertThat(deviceIds).isEmpty(); assertThat(service.list(student.id())).isEmpty();
        verify(reader).deleteTemplate(900001);
    }

    @Test void refusesDeletionWithoutConfirmationWithWrongDeviceOrStaleAssociation() {
        var linked = enroll();
        assertThatThrownBy(() -> service.deleteFromDevice(serial.get(), linked.templateId(), linked.id(), false)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.deleteFromDevice("other-reader", linked.templateId(), linked.id(), true)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> service.deleteFromDevice(serial.get(), linked.templateId(), null, true)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> service.deleteFromDevice(serial.get(), 999, null, true)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> guardedLink(student.id(), "other-reader", linked.templateId(), "", true)).isInstanceOf(IllegalStateException.class);
        verify(reader, never()).deleteTemplate(anyLong());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM biometric_deletion", Integer.class)).isZero();
    }

    @Test void deviceFailurePreservesLinkAndRecordsDeletionForReview() {
        var linked = enroll();
        doReturn(CompletableFuture.failedFuture(
                new BiometricException(BiometricException.Reason.TIMEOUT, "excluir", "ERROR_CAPTURE_TIMEOUT")))
                .when(reader).deleteTemplate(linked.templateId());
        assertThatThrownBy(() -> service.deleteFromDevice(serial.get(), linked.templateId(), linked.id(), true))
                .isInstanceOf(StudentBiometricService.DeletionFailure.class);
        assertThat(associations.find(linked.id())).contains(linked); assertThat(deviceIds).contains(linked.templateId());
        assertThat(service.inspect().pendingDeletions()).hasSize(1);
    }

    @Test void refusesToRemoveLocalLinkIfReaderStillListsDeletedId() {
        var linked = enroll();
        doReturn(CompletableFuture.completedFuture(null)).when(reader).deleteTemplate(linked.templateId());
        assertThatThrownBy(() -> service.deleteFromDevice(serial.get(), linked.templateId(), linked.id(), true))
                .isInstanceOf(StudentBiometricService.DeletionFailure.class);
        assertThat(associations.find(linked.id())).contains(linked);
    }

    @Test void databaseFailureAfterPhysicalDeletionKeepsRecoveryReferenceAndLink() {
        var linked = enroll();
        jdbc.execute("CREATE TRIGGER fail_local_delete BEFORE DELETE ON student_biometrics BEGIN SELECT RAISE(ABORT, 'test failure'); END");
        assertThatThrownBy(() -> service.deleteFromDevice(serial.get(), linked.templateId(), linked.id(), true))
                .isInstanceOf(StudentBiometricService.DeletionFailure.class).hasMessageContaining("Referência");
        assertThat(deviceIds).doesNotContain(linked.templateId());
        assertThat(associations.find(linked.id())).contains(linked);
        assertThat(service.listChecked(student.id()).getFirst().presence()).isEqualTo(MISSING);
        assertThat(service.inspect().pendingDeletions()).hasSize(1);
    }

    @Test void journalFailurePreventsPhysicalDeletion() {
        var linked = enroll();
        jdbc.execute("CREATE TRIGGER fail_delete_journal BEFORE INSERT ON biometric_deletion BEGIN SELECT RAISE(ABORT, 'test failure'); END");
        assertThatThrownBy(() -> service.deleteFromDevice(serial.get(), linked.templateId(), linked.id(), true)).isInstanceOf(DataAccessException.class);
        verify(reader, never()).deleteTemplate(anyLong());
    }

    @Test void sessionReplacementDuringDeletionPreservesLinkAndSignalsReview() {
        var linked = enroll();
        doAnswer(i -> {
            deviceIds.remove(linked.templateId());
            context.getBean(AuthenticationService.class).logout(); TestSupport.loginDeveloper(context);
            return CompletableFuture.completedFuture(null);
        }).when(reader).deleteTemplate(linked.templateId());
        assertThatThrownBy(() -> service.deleteFromDevice(serial.get(), linked.templateId(), linked.id(), true))
                .isInstanceOf(StudentBiometricService.DeletionFailure.class);
        assertThat(associations.find(linked.id())).contains(linked);
        assertThat(service.inspect().pendingDeletions()).hasSize(1);
    }

    @org.junit.jupiter.api.Tag("concurrency") @org.junit.jupiter.api.Timeout(20)
    @Test void cancellationAndConcurrentOperationsAreControlled() throws Exception {
        service.connect();
        var entered = new CountDownLatch(1);
        var capture = new CompletableFuture<BiometricReader.Sample>();
        when(reader.captureSample()).thenAnswer(i -> { entered.countDown(); return capture; });
        when(reader.cancelCapture()).thenAnswer(i -> {
            capture.completeExceptionally(new BiometricException(BiometricException.Reason.CANCELED, "capturar", "ERROR_CAPTURE_CANCELED"));
            return CompletableFuture.completedFuture(null);
        });
        var enrollment = tasks.submit(() -> guardedEnroll(student.id(), ""));
        try {
            if(!entered.await(3,TimeUnit.SECONDS)){
                if(enrollment.isDone())enrollment.join();
                fail("A captura não foi alcançada. Threads:\n"+TestTasks.threadDump());
            }
            assertThatThrownBy(service::identify).hasMessageContaining("ocupado");
            assertThatThrownBy(() -> service.deleteFromDevice(serial.get(), 900001, null, true)).hasMessageContaining("ocupado");
            service.cancelCapture();
            assertThatThrownBy(() -> enrollment.get(3, TimeUnit.SECONDS)).hasCauseInstanceOf(BiometricException.class);
            assertThat(service.list(student.id())).isEmpty();assertThat(sounds).filteredOn(s->s!=SoundEvent.ENROLLMENT_CAPTURE_SUCCESS).isEmpty();
        } finally { capture.completeExceptionally(new IllegalStateException("test cleanup")); }
    }

    @Test void sessionReplacementDuringCaptureDoesNotBindToAnotherOperator() throws Exception {
        assertChangeDuringCapture(() -> {
            context.getBean(AuthenticationService.class).logout();
            TestSupport.loginDeveloper(context); // Same user, different authenticated session.
        });
    }

    @Test void deactivationDuringCaptureLeavesRecoveryReferenceRatherThanAssociatingInactiveStudent() throws Exception {
        assertChangeDuringCapture(() -> context.getBean(StudentService.class).deactivate(student.id()));
    }

    private void assertChangeDuringCapture(Runnable change) throws Exception {
        service.connect();
        var entered = new CountDownLatch(1);
        var capture = new CompletableFuture<Void>();
        doAnswer(i -> { deviceIds.add(i.getArgument(0)); contents.put(i.getArgument(0),i.getArgument(1)); entered.countDown(); return capture; }).when(reader).saveNewTemplate(anyLong(),anyString());
        var enrollment = tasks.submit(() -> guardedEnroll(student.id(), ""));
        try {
            assertThat(entered.await(3, TimeUnit.SECONDS)).isTrue();
            change.run(); capture.complete(null);
            assertThatThrownBy(() -> enrollment.get(3, TimeUnit.SECONDS)).hasCauseInstanceOf(StudentBiometricService.EnrollmentFailure.class);
            assertThat(service.list(student.id())).isEmpty();
            assertThat(service.pending()).hasSize(1);
        } finally { capture.complete(null); }
    }

    @ParameterizedTest @EnumSource(value = Role.class, names = {"TEACHER", "STUDENT"})
    void serviceRejectsNonAdministrativeRoles(Role role) {
        jdbc.update("UPDATE app_user SET role = ? WHERE username = 'jucie'", role.name());
        assertThatThrownBy(service::connect).isInstanceOf(SecurityException.class);
        assertThatThrownBy(() -> guardedEnroll(student.id(), "")).isInstanceOf(SecurityException.class);
        assertThatThrownBy(() -> guardedLink(student.id(), 900001, "", true)).isInstanceOf(SecurityException.class);
        assertThatThrownBy(() -> service.unlink("any", true)).isInstanceOf(SecurityException.class);
        assertThatThrownBy(() -> service.deleteFromDevice("any", 900001, null, true)).isInstanceOf(SecurityException.class);
        assertThatThrownBy(() -> service.list(student.id())).isInstanceOf(SecurityException.class);
        assertThatThrownBy(service::identify).isInstanceOf(SecurityException.class);
        assertThatThrownBy(service::pending).isInstanceOf(SecurityException.class);
        assertThatThrownBy(service::cancelCapture).isInstanceOf(SecurityException.class);
        verifyNoInteractions(reader);
    }

    @Test void logoutAndRequiredPasswordChangeAlsoBlockSensitiveOperations() {
        jdbc.update("UPDATE app_user SET must_change_password = 1 WHERE username = 'jucie'");
        assertThatThrownBy(service::connect).isInstanceOf(SecurityException.class);
        context.getBean(AuthenticationService.class).logout();
        assertThatThrownBy(service::connect).isInstanceOf(IllegalStateException.class);
        verifyNoInteractions(reader);
    }
}
