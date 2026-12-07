package br.com.wadahouse;

import br.com.wadahouse.model.*;
import br.com.wadahouse.repository.*;
import br.com.wadahouse.service.*;
import br.com.wadahouse.service.biometric.*;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class ManagedEnrollmentTest {
    private final TestTasks tasks=new TestTasks();
    @TempDir Path directory;
    ConfigurableApplicationContext context;StudentBiometricService service;BiometricReader reader;
    Student student;JdbcTemplate jdbc;BiometricTemplateRepository vault;
    final Set<Long> ids=new HashSet<>(Set.of(900001L));final Map<Long,String> contents=new HashMap<>();
    final List<SoundEvent> sounds=new ArrayList<>();final List<EnrollmentSession.Progress> progress=new ArrayList<>();
    final AtomicReference<EnrollmentSession> flow=new AtomicReference<>();final AtomicInteger captures=new AtomicInteger();
    static final String REFERENCE="UkVGRVJFTkNF";
    static final String A="QQ==",B="Qg==",C="Qw==",D="RA==",M="TQ==";
    @BeforeEach void start(){
        TestSupport.biometricKey(directory);context=TestSupport.start(directory);TestSupport.loginDeveloper(context);
        jdbc=context.getBean(JdbcTemplate.class);service=context.getBean(StudentBiometricService.class);vault=context.getBean(BiometricTemplateRepository.class);
        student=context.getBean(StudentService.class).save(new Student(null,"Aluno de teste gerenciado","","",null,Belt.BLUE,null,true));
        contents.put(900001L,REFERENCE);
        reader=mock(BiometricReader.class);when(reader.initialize()).thenReturn(CompletableFuture.completedFuture(null));
        when(reader.information()).thenReturn(CompletableFuture.completedFuture(new BiometricReader.Information("mock","test","managed-test")));
        when(reader.templateCompatibility()).thenReturn(CompletableFuture.completedFuture("test"));
        when(reader.templateIds()).thenAnswer(i->CompletableFuture.completedFuture(Set.copyOf(ids)));
        when(reader.supportsManagedEnrollment()).thenReturn(true);
        when(reader.sensorFree()).thenReturn(CompletableFuture.completedFuture(true));
        doAnswer(i->{int n=captures.getAndIncrement();assertThat(vault.ids("managed-test")).isEmpty();assertThat(ids).containsExactly(900001L);return CompletableFuture.completedFuture(new BiometricReader.Sample(List.of(A,B,C,D).get(n%4),0));}).when(reader).captureSample();
        when(reader.matches(anyString(),anyString())).thenAnswer(i->{String a=i.getArgument(0),b=i.getArgument(1);return CompletableFuture.completedFuture(a.equals(b)||!a.equals(REFERENCE)&&!b.equals(REFERENCE));});
        when(reader.merge(anyString(),anyString(),anyString())).thenReturn(CompletableFuture.completedFuture(M));
        doAnswer(i->{long id=i.getArgument(0);assertThat(captures.get()).isGreaterThanOrEqualTo(4);assertThat(sounds).doesNotContain(SoundEvent.ENROLLMENT_SUCCESS);assertThat(vault.read("managed-test",id)).contains(M);assertThat(service.list(student.id())).isEmpty();assertThat(ids.add(id)).isTrue();contents.put(id,i.getArgument(1));return CompletableFuture.completedFuture(null);}).when(reader).saveNewTemplate(anyLong(),anyString());
        when(reader.exportTemplate(anyLong())).thenAnswer(i->CompletableFuture.completedFuture(contents.get(i.getArgument(0))));
        when(reader.matchesById(anyLong(),anyString())).thenReturn(CompletableFuture.completedFuture(true));
        when(reader.cancelCapture()).thenReturn(CompletableFuture.completedFuture(null));
        context.getBeanFactory().registerSingleton("managedTestReader",reader);
        var feedback=mock(OperationFeedback.class);doAnswer(i->{sounds.add(i.getArgument(0));return null;}).when(feedback).emit(any());
        org.springframework.test.util.ReflectionTestUtils.setField(service,"feedback",feedback);
        service.connect();flow.set(new EnrollmentSession(p->{progress.add(p);if(p.decision())flow.get().proceed();}));
    }
    @AfterEach void stop(){try{tasks.close();}finally{if(context!=null)context.close();}}
    StudentBiometric enroll(){return service.enroll(student.id(),"Indicador direito",flow.get());}
    @Test void fourIndependentCapturesPersistOnlyValidatedCompoundAndConfirmHash(){
        var a=enroll();assertThat(captures.get()).isEqualTo(4);assertThat(ids).contains(900001L,a.templateId());
        assertThat(vault.read(a.deviceSerial(),a.templateId())).contains(M);
        assertThat(new String(jdbc.queryForObject("SELECT encrypted FROM biometric_template",byte[].class),java.nio.charset.StandardCharsets.UTF_8)).doesNotContain(M);
        assertThat(service.list(student.id())).hasSize(1);assertThat(service.pending()).isEmpty();
        assertThat(sounds).containsExactly(SoundEvent.ENROLLMENT_CAPTURE_SUCCESS,SoundEvent.ENROLLMENT_CAPTURE_SUCCESS,SoundEvent.ENROLLMENT_CAPTURE_SUCCESS,SoundEvent.ENROLLMENT_CAPTURE_SUCCESS,SoundEvent.ENROLLMENT_SUCCESS);
        verify(reader).merge(A,B,C);verify(reader).matches(M,D);verify(reader).matchesById(a.templateId(),D);verify(reader,never()).enroll(anyLong());
    }
    @Test void missingDeviceTemplateCanBeRecoveredIndividuallyWithoutOverwritingOthers(){
        var linked=enroll();ids.remove(linked.templateId());contents.remove(linked.templateId());clearInvocations(reader);
        doAnswer(i->{long id=i.getArgument(0);assertThat(ids.add(id)).isTrue();contents.put(id,i.getArgument(1));return CompletableFuture.completedFuture(null);}).when(reader).saveNewTemplate(anyLong(),anyString());
        service.recoverMissing(linked.id(),true);assertThat(contents.get(linked.templateId())).isEqualTo(M);assertThat(ids).contains(900001L,linked.templateId());
        verify(reader).saveNewTemplate(linked.templateId(),M);verify(reader,never()).deleteTemplate(anyLong());verify(reader,never()).captureSample();
        assertThatThrownBy(()->service.recoverMissing(linked.id(),true)).hasMessageContaining("já existe");
    }
    @Test void recoveryRefusesGlobalDuplicateBeforeWriting(){
        var linked=enroll();ids.remove(linked.templateId());contents.remove(linked.templateId());ids.add(55L);contents.put(55L,A);clearInvocations(reader);
        assertThatThrownBy(()->service.recoverMissing(linked.id(),true)).hasMessageContaining("já existe");verify(reader,never()).saveNewTemplate(anyLong(),anyString());assertThat(vault.read("managed-test",linked.templateId())).contains(M);
    }
    @Test void legacyLocalContentImportRequiresPhysicalProofAndNeverWritesDevice(){
        var linked=enroll();vault.delete("managed-test",linked.templateId());clearInvocations(reader);
        doReturn(CompletableFuture.completedFuture(new BiometricReader.Sample(REFERENCE,80))).when(reader).captureSample();
        assertThatThrownBy(()->service.importLocalContent(linked.id(),true)).hasMessageContaining("não confirmou a titularidade");assertThat(vault.read("managed-test",linked.templateId())).isEmpty();
        doReturn(CompletableFuture.completedFuture(new BiometricReader.Sample(M,80))).when(reader).captureSample();service.importLocalContent(linked.id(),true);
        assertThat(vault.read("managed-test",linked.templateId())).contains(M);verify(reader,never()).saveNewTemplate(anyLong(),anyString());verify(reader,never()).deleteTemplate(anyLong());
        assertThat(service.verifyLocalIntegrity().complete()).isTrue();assertThat(service.details(linked.id(),false).text()).doesNotContain(M).contains("GCM");
    }
    @ParameterizedTest @ValueSource(ints={0,1,2,3}) void captureRejectionRetriesSamePositionWithoutAdvancing(int position){
        AtomicBoolean rejected=new AtomicBoolean();AtomicInteger index=new AtomicInteger();
        // Rejection must occur at the selected position, rather than consume the marker early.
        rejected.set(false);doAnswer(i->{captures.incrementAndGet();if(index.get()==position && rejected.compareAndSet(false,true))return CompletableFuture.failedFuture(new BiometricException(BiometricException.Reason.CAPTURE,"capture","ERROR_CAPTURE"));return CompletableFuture.completedFuture(new BiometricReader.Sample(List.of(A,B,C,D).get(index.getAndIncrement()),70));}).when(reader).captureSample();
        enroll();assertThat(captures.get()).isEqualTo(5);assertThat(sounds).filteredOn(s->s==SoundEvent.ENROLLMENT_CAPTURE_ERROR).hasSize(1);
        assertThat(progress).filteredOn(p->p.stage()==EnrollmentSession.Stage.REJECTED).extracting(EnrollmentSession.Progress::accepted).containsExactly(position);
    }
    @ParameterizedTest @ValueSource(ints={1,2,3}) void nonmatchingBOrCOrIndependentDCanBeRetried(int position){
        AtomicBoolean once=new AtomicBoolean();String rejected=List.of(A,B,C,D).get(position);
        when(reader.matches(anyString(),anyString())).thenAnswer(i->CompletableFuture.completedFuture((i.getArgument(0).equals(i.getArgument(1))||!i.getArgument(0).equals(REFERENCE)&&!i.getArgument(1).equals(REFERENCE))&&!(i.getArgument(1).equals(rejected)&&once.compareAndSet(false,true))));
        AtomicInteger index=new AtomicInteger();doAnswer(i->{captures.incrementAndGet();int n=index.getAndIncrement();return CompletableFuture.completedFuture(new BiometricReader.Sample(List.of(A,B,C,D).get(n>position?n-1:n),80));}).when(reader).captureSample();
        enroll();assertThat(captures.get()).isEqualTo(5);assertThat(sounds).contains(SoundEvent.ENROLLMENT_CAPTURE_ERROR).doesNotContain(SoundEvent.ENROLLMENT_ERROR);
    }
    @ParameterizedTest @ValueSource(strings={"error","empty","invalid","training"}) void invalidMergeNeverWrites(String mode){
        if(mode.equals("error"))when(reader.merge(anyString(),anyString(),anyString())).thenReturn(CompletableFuture.failedFuture(new BiometricException(BiometricException.Reason.CAPTURE,"merge","ERROR_MERGING")));
        if(mode.equals("empty")||mode.equals("invalid"))when(reader.merge(anyString(),anyString(),anyString())).thenReturn(CompletableFuture.completedFuture(mode.equals("empty")?"":"!invalid"));
        if(mode.equals("training"))when(reader.matches(eq(M),anyString())).thenReturn(CompletableFuture.completedFuture(false));
        assertThatThrownBy(this::enroll).isInstanceOf(RuntimeException.class);verify(reader,never()).saveNewTemplate(anyLong(),anyString());
        assertThat(vault.ids("managed-test")).isEmpty();assertThat(sounds).contains(SoundEvent.ENROLLMENT_ERROR).doesNotContain(SoundEvent.ENROLLMENT_CAPTURE_ERROR,SoundEvent.ENROLLMENT_SUCCESS);
    }
    @ParameterizedTest @ValueSource(strings={"save","hash","local","byId","occupied"}) void intermediateWriteFailureLeavesDurableEncryptedRecoveryWithoutAssociation(String mode){
        if(mode.equals("save"))doReturn(CompletableFuture.failedFuture(new BiometricException(BiometricException.Reason.COMMUNICATION,"save","ERROR_COMM_USB"))).when(reader).saveNewTemplate(anyLong(),anyString());
        if(mode.equals("hash"))when(reader.exportTemplate(longThat(id->id!=900001L))).thenReturn(CompletableFuture.completedFuture(A));
        if(mode.equals("byId"))when(reader.matchesById(anyLong(),anyString())).thenReturn(CompletableFuture.completedFuture(false));
        if(mode.equals("local"))jdbc.execute("CREATE TRIGGER fail_link BEFORE INSERT ON student_biometrics BEGIN SELECT RAISE(ABORT,'test'); END");
        if(mode.equals("occupied"))when(reader.templateIds()).thenAnswer(i->{var all=new HashSet<>(ids);all.addAll(vault.ids("managed-test"));return CompletableFuture.completedFuture(all);});
        assertThatThrownBy(this::enroll).isInstanceOf(StudentBiometricService.EnrollmentFailure.class);
        assertThat(service.list(student.id())).isEmpty();assertThat(service.pending()).hasSize(1);assertThat(vault.ids("managed-test")).hasSize(1);
        verify(reader,never()).deleteTemplate(anyLong());assertThat(sounds).doesNotContain(SoundEvent.ENROLLMENT_SUCCESS);
        if(mode.equals("occupied"))verify(reader,never()).saveNewTemplate(anyLong(),anyString());
        if(mode.equals("local")){
            jdbc.execute("DROP TRIGGER fail_link");long id=vault.ids("managed-test").iterator().next();
            doReturn(CompletableFuture.completedFuture(new BiometricReader.Sample(M,80))).when(reader).captureSample();
            service.linkExisting(student.id(),id,"Indicador direito",true);
            assertThat(service.pending()).isEmpty();assertThat(service.list(student.id())).hasSize(1);assertThat(vault.read("managed-test",id)).contains(M);
        }
    }
    @Test void localPreparationRollbackDoesNotWriteDevice(){
        jdbc.execute("CREATE TRIGGER fail_store BEFORE INSERT ON biometric_template BEGIN SELECT RAISE(ABORT,'test'); END");
        assertThatThrownBy(this::enroll).isInstanceOf(RuntimeException.class);verify(reader,never()).saveNewTemplate(anyLong(),anyString());
        assertThat(vault.ids("managed-test")).isEmpty();assertThat(service.pending()).isEmpty();
    }
    @Test void deviceReplacementDuringWriteCannotAssociateToOriginalSerial(){
        when(reader.matchesById(anyLong(),anyString())).thenAnswer(i->{when(reader.information()).thenReturn(CompletableFuture.completedFuture(new BiometricReader.Information("mock","test","another-device")));return CompletableFuture.completedFuture(true);});
        assertThatThrownBy(this::enroll).isInstanceOf(StudentBiometricService.EnrollmentFailure.class);
        assertThat(service.list(student.id())).isEmpty();assertThat(service.pending()).hasSize(1);assertThat(sounds).doesNotContain(SoundEvent.ENROLLMENT_SUCCESS);
    }
    @ParameterizedTest @ValueSource(ints={0,1,2,3}) void voluntaryCancellationBetweenSamplesIsSilentAndKeepsExistingTemplates(int position){
        flow.set(new EnrollmentSession(p->{if(p.decision()){if(p.accepted()==position)flow.get().cancel();else flow.get().proceed();}}));
        assertThatThrownBy(this::enroll).isInstanceOf(BiometricException.class);verify(reader,never()).saveNewTemplate(anyLong(),anyString());
        assertThat(ids).containsExactly(900001L);assertThat(sounds).hasSize(position).allMatch(s->s==SoundEvent.ENROLLMENT_CAPTURE_SUCCESS);
    }
    @Tag("concurrency")
    @Test void cancellationDuringNativeCaptureWaitsForItsReturnAndWritesNothing() throws Exception {
        var entered=new CountDownLatch(1);var nativeCapture=new CompletableFuture<BiometricReader.Sample>();
        doAnswer(i->{entered.countDown();return nativeCapture;}).when(reader).captureSample();
        when(reader.cancelCapture()).thenAnswer(i->{nativeCapture.completeExceptionally(new BiometricException(BiometricException.Reason.CANCELED,"capture","ERROR_CAPTURE_CANCELED"));return CompletableFuture.completedFuture(null);});
        var work=tasks.submit(this::enroll);
        try{
        assertThat(entered.await(5,TimeUnit.SECONDS)).isTrue();
        assertThat(service.gateFree()).isFalse();service.cancelCapture();assertThatThrownBy(()->work.get(5,TimeUnit.SECONDS)).hasCauseInstanceOf(BiometricException.class);
        assertThat(service.gateFree()).isTrue();verify(reader,never()).saveNewTemplate(anyLong(),anyString());assertThat(sounds).isEmpty();
        }finally{nativeCapture.completeExceptionally(new IllegalStateException("test cleanup"));}
    }
    @Test void restartDiscardsABCAndDIsNotMerged(){
        AtomicBoolean restart=new AtomicBoolean();flow.set(new EnrollmentSession(p->{if(p.decision()){if(p.accepted()==3&&restart.compareAndSet(false,true))flow.get().restart();else flow.get().proceed();}}));
        enroll();assertThat(captures.get()).isEqualTo(7);verify(reader,times(2)).merge(anyString(),anyString(),anyString());
    }
    @Test void unavailableCapabilityNeverFallsBack(){
        when(reader.supportsManagedEnrollment()).thenReturn(false);assertThatThrownBy(this::enroll).isInstanceOf(BiometricException.class);
        verify(reader,never()).enroll(anyLong());verify(reader,never()).captureSample();
    }
    @Test void selectedStrategyIsFrozenAndPersistenceIgnoresLateCancel(){
        flow.set(new EnrollmentSession(p->{if(p.decision()){context.getBean(AcademySettingsRepository.class).updateEnrollmentStrategy(EnrollmentStrategy.CONVENTIONAL);flow.get().proceed();}if(p.stage()==EnrollmentSession.Stage.SAVING)service.cancelCapture();}));
        enroll();verify(reader,never()).enroll(anyLong());verify(reader,never()).cancelCapture();assertThat(sounds).endsWith(SoundEvent.ENROLLMENT_SUCCESS);
    }
    @Test void sameFingerInDatabaseOnlyBlocksBeforeAnyDurableWrite(){
        var existing=new StudentBiometric(UUID.randomUUID().toString(),student.id(),"other-device",77,"Nome diferente",java.time.Instant.now());vault.store(existing,M,"test");
        assertThatThrownBy(this::enroll).hasMessageContaining("já existe");assertThat(captures.get()).isEqualTo(4);
        assertThat(vault.ids("managed-test")).isEmpty();assertThat(service.list(student.id())).isEmpty();verify(reader,never()).saveNewTemplate(anyLong(),anyString());
    }
    @Test void sameFingerInUnassociatedReaderTemplateBlocksBeforeDatabaseWrite(){
        contents.put(900001L,M);assertThatThrownBy(this::enroll).hasMessageContaining("sem vínculo");assertThat(captures.get()).isEqualTo(4);
        assertThat(vault.ids("managed-test")).isEmpty();verify(reader,never()).saveNewTemplate(anyLong(),anyString());
    }
    @Test void comparisonFailureNeverBecomesPermissionToEnroll(){
        when(reader.matches(M,REFERENCE)).thenReturn(CompletableFuture.failedFuture(new BiometricException(BiometricException.Reason.SDK_ERROR,"compare","ERROR_INVALID_ARGUMENT")));
        assertThatThrownBy(this::enroll).isInstanceOf(BiometricException.class);verify(reader,never()).saveNewTemplate(anyLong(),anyString());assertThat(vault.ids("managed-test")).isEmpty();
    }
    @Test void existingIdRequiresActualFingerprintProof(){
        when(reader.captureSample()).thenReturn(CompletableFuture.completedFuture(new BiometricReader.Sample(A,80)));
        assertThatThrownBy(()->service.linkExisting(student.id(),900001,"Indicador direito",true)).hasMessageContaining("não corresponde");assertThat(service.list(student.id())).isEmpty();
        when(reader.captureSample()).thenReturn(CompletableFuture.completedFuture(new BiometricReader.Sample(REFERENCE,80)));
        var linked=service.linkExisting(student.id(),900001,"Indicador direito",true);assertThat(linked.templateId()).isEqualTo(900001);assertThat(vault.read("managed-test",900001)).contains(REFERENCE);
    }

}
