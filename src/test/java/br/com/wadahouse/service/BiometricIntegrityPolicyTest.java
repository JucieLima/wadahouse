package br.com.wadahouse.service;

import br.com.wadahouse.model.*;
import br.com.wadahouse.repository.*;
import br.com.wadahouse.service.biometric.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class BiometricIntegrityPolicyTest {
    static final String CANDIDATE="Q0FORElEQVRF",SAME="T1VUUkEgQU1PU1RSQQ==",DISTINCT="T1VUUk8gREVETw==";
    final BiometricTemplateRepository templates=mock(BiometricTemplateRepository.class);
    final StudentBiometricRepository links=mock(StudentBiometricRepository.class);
    final StudentRepository students=mock(StudentRepository.class);
    final BiometricReader reader=mock(BiometricReader.class);
    final BiometricIntegrityService policy=new BiometricIntegrityService(templates,links,students,mock(AuthorizationService.class));
    @BeforeEach void setup(){
        when(templates.references()).thenReturn(List.of());when(reader.templateIds()).thenReturn(CompletableFuture.completedFuture(Set.of()));
        when(reader.matches(anyString(),anyString())).thenAnswer(i->CompletableFuture.completedFuture(i.getArgument(0).equals(i.getArgument(1))||!i.getArgument(0).equals(DISTINCT)&&!i.getArgument(1).equals(DISTINCT)));
        when(students.find(anyLong())).thenAnswer(i->Optional.of(new Student(i.getArgument(0),"Aluno fictício "+i.getArgument(0),"","",null,Belt.WHITE,null,true)));
    }
    void local(long student,String serial,long id,String content){
        when(templates.references()).thenReturn(List.of(new BiometricTemplateRepository.Reference(serial,id,student,"Outro rótulo","2026-12-01T00:00:00Z","test")));
        when(templates.read(serial,id)).thenReturn(Optional.of(content));
    }
    void unique(){policy.requireUnique(reader,"reader",CANDIDATE,null,()->{},p->{});}
    @Test void missingDatabaseAndDeviceContentCannotBeIgnored(){
        when(links.all()).thenReturn(List.of(new StudentBiometric("legacy",1,"other-reader",77,"Indicador",java.time.Instant.now())));
        assertThatThrownBy(this::unique).hasMessageContaining("Comparação inconclusiva").hasMessageContaining("77");verify(reader,never()).saveNewTemplate(anyLong(),anyString());
    }
    @Test void newFingerIsAllowedWithoutWritingAnything(){unique();verify(reader,never()).saveNewTemplate(anyLong(),anyString());verify(templates,never()).store(any(),anyString(),anyString());}
    @ParameterizedTest @ValueSource(longs={1,2}) void sameAndDifferentOwnerAreBlockedEvenWithAnotherLabelAndOnlyDatabase(long owner){
        local(owner,"other-device",42,SAME);assertThatThrownBy(this::unique).hasMessageContaining("já existe").hasMessageContaining("42");verify(reader).matches(CANDIDATE,SAME);verify(reader,never()).saveNewTemplate(anyLong(),anyString());
    }
    @Test void unassociatedGlobalReaderTemplateIsIncluded(){when(reader.templateIds()).thenReturn(CompletableFuture.completedFuture(Set.of(900001L)));when(reader.exportTemplate(900001)).thenReturn(CompletableFuture.completedFuture(SAME));assertThatThrownBy(this::unique).hasMessageContaining("sem vínculo");}
    @Test void differentFingerOfSameOwnerIsAllowed(){local(1,"reader",10,DISTINCT);unique();verify(reader).matches(CANDIDATE,DISTINCT);}
    @Test void exactDatabaseReaderCopyIsComparedOnlyOnce(){local(1,"reader",10,DISTINCT);when(reader.templateIds()).thenReturn(CompletableFuture.completedFuture(Set.of(10L)));when(reader.exportTemplate(10)).thenReturn(CompletableFuture.completedFuture(DISTINCT));unique();verify(reader,times(1)).matches(CANDIDATE,DISTINCT);}
    @Test void technicalFailureIsNotANegativeMatch(){local(1,"reader",10,DISTINCT);when(reader.matches(CANDIDATE,DISTINCT)).thenReturn(CompletableFuture.failedFuture(new BiometricException(BiometricException.Reason.COMMUNICATION,"compare","ERROR_IO_ON_HOST")));assertThatThrownBy(this::unique).isInstanceOf(BiometricException.class);}
    @Test void corruptedLocalTemplateFailsClosed(){local(1,"reader",10,DISTINCT);when(templates.read("reader",10)).thenThrow(new IllegalStateException("Integridade inválida"));assertThatThrownBy(this::unique).hasMessageContaining("Integridade");verify(reader,never()).matches(anyString(),anyString());}
    @Test void invalidReferenceIsNotTreatedAsANonMatch(){local(1,"reader",10,DISTINCT);when(reader.matches(DISTINCT,DISTINCT)).thenReturn(CompletableFuture.completedFuture(false));assertThatThrownBy(this::unique).hasMessageContaining("autoconferência");}
    @Test void changedGlobalInventoryFailsClosed(){when(reader.templateIds()).thenReturn(CompletableFuture.completedFuture(Set.of()),CompletableFuture.completedFuture(Set.of(99L)));assertThatThrownBy(this::unique).hasMessageContaining("inventário mudou");}
    @Test void linkingOneIdDoesNotIgnoreAnotherMatchingId(){when(reader.templateIds()).thenReturn(CompletableFuture.completedFuture(Set.of(1L,2L)));when(reader.exportTemplate(anyLong())).thenReturn(CompletableFuture.completedFuture(SAME));assertThatThrownBy(()->policy.requireUnique(reader,"reader",SAME,1L,()->{},p->{})).hasMessageContaining("já existe");}
    @Test void divergentContentAtExcludedIdCannotBeAdopted(){local(1,"reader",1,DISTINCT);assertThatThrownBy(()->policy.requireUnique(reader,"reader",SAME,1L,()->{},p->{})).hasMessageContaining("Conteúdo divergente");}
    @Test void auditReportsUnassociatedConflictAndDoesNotMutate(){when(reader.templateIds()).thenReturn(CompletableFuture.completedFuture(Set.of(1L,2L)));when(reader.exportTemplate(anyLong())).thenReturn(CompletableFuture.completedFuture(SAME));var audit=policy.audit(reader,"reader",()->false,p->{},()->{});assertThat(audit.complete()).isTrue();assertThat(audit.conflicts()).singleElement().satisfies(c->assertThat(c.situation()).contains("sem vínculo"));verify(reader,never()).deleteTemplate(anyLong());verify(links,never()).insert(any());}
    @Test void canceledAuditIsExplicitlyPartial(){var canceled=new AtomicBoolean(true);var audit=policy.audit(reader,"reader",canceled::get,p->{},()->{});assertThat(audit.complete()).isFalse();assertThat(audit.message()).contains("interrompida");}
    @Test void failedComparisonProducesInconclusiveAudit(){when(reader.templateIds()).thenReturn(CompletableFuture.completedFuture(Set.of(1L,2L)));when(reader.exportTemplate(anyLong())).thenReturn(CompletableFuture.completedFuture(SAME));when(reader.matches(anyString(),anyString())).thenReturn(CompletableFuture.failedFuture(new IllegalStateException("fake")));assertThat(policy.audit(reader,"reader",()->false,p->{},()->{}).complete()).isFalse();}
}
