package br.com.wadahouse.service.biometric.controlid;

import CIDBio.*;
import br.com.wadahouse.repository.*;
import br.com.wadahouse.service.biometric.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import static CIDBio.RetCode.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class InterferenceDiagnosticTest {
    private static final String T=encoded("REFERENCE_TEMPLATE_TEST_ONLY");
    private static final String A=encoded("SAMPLE_A_TEST_ONLY");
    private static final String N=encoded("NEW_TEMPLATE_TEST_ONLY");
    private static final String[] B={encoded("B1_TEST_ONLY"),encoded("B2_TEST_ONLY"),encoded("B3_TEST_ONLY"),encoded("B4_TEST_ONLY"),encoded("B5_TEST_ONLY")};
    @TempDir Path directory;
    private final ControlIdSdk sdk=mock(ControlIdSdk.class);
    private final BiometricTemplateRepository vault=mock(BiometricTemplateRepository.class);
    private final StudentBiometricRepository links=mock(StudentBiometricRepository.class);
    private final AtomicBoolean enrolled=new AtomicBoolean();
    private TemplateCipher cipher;
    private DiagnosticEvidenceStore store;

    private static String encoded(String value){return Base64.getEncoder().encodeToString(value.getBytes(StandardCharsets.UTF_8));}
    @BeforeEach void setup(){
        var files=mock(BiometricKeyFiles.class);
        when(files.load()).thenAnswer(i->new byte[32]); // Disposable in-memory test key, never a production key.
        cipher=spy(new TemplateCipher(files));store=new DiagnosticEvidenceStore(directory,cipher);
        when(sdk.setSerialPort("COM5")).thenReturn(SUCCESS);when(sdk.initialize()).thenReturn(SUCCESS);when(sdk.terminate()).thenReturn(SUCCESS);
        when(sdk.information()).thenReturn(new DeviceInfo(SUCCESS,"1.6.4","serial","iDBio Pro"));
        when(sdk.getParameter(any())).thenReturn(new ParameterResult(SUCCESS,"0"));
        when(sdk.getParameter(ConfigParam.TEMPLATE_FORMAT)).thenReturn(new ParameterResult(SUCCESS,"ICS"));
        when(sdk.templateIds()).thenAnswer(i->new TemplateIDs(SUCCESS,enrolled.get()?new long[]{1,2}:new long[]{1}));
        when(sdk.template(1)).thenReturn(new Template(SUCCESS,T));
        when(sdk.template(2)).thenAnswer(i->new Template(enrolled.get()?SUCCESS:ERROR_NO_TEMPLATE_WITH_ID,enrolled.get()?N:""));
        when(vault.ids("serial")).thenReturn(Set.of(1L));when(vault.read("serial",1)).thenReturn(Optional.of(T));
        when(sdk.captureTemplate()).thenReturn(new Template(SUCCESS,A,70),new Template(SUCCESS,B[0],71),new Template(SUCCESS,B[1],72),
            new Template(SUCCESS,B[2],73),new Template(SUCCESS,B[3],74),new Template(SUCCESS,B[4],75));
        when(sdk.matchTemplates(anyString(),anyString())).thenReturn(new MatchResult(SUCCESS,16000));
        when(sdk.matchTemplateById(anyLong(),anyString())).thenReturn(new MatchResult(SUCCESS,17000));
        when(sdk.enroll(2)).thenAnswer(i->{enrolled.set(true);return SUCCESS;});
        when(sdk.identify()).thenReturn(new IdentifyResult(SUCCESS,1,18000,80),new IdentifyResult(SUCCESS,2,19000,81));
    }
    private String fullInput(){return "TESTAR_INTERFERENCIA 1 2\n\nCADASTRAR 2\n"+"\n".repeat(7)+"SAIR\n";}
    @Test void menuCommandsDuringReadinessDoNotCancelOrStartAdditionalOperations()throws Exception {
        String commands=fullInput().replace("1 2\n\nCADASTRAR","1 2\nINVENTARIO\nCADASTRAR 99\n\nCADASTRAR");
        assertThat(run(commands)).contains(DiagnosticBatch.INVALID,"Comparações concluídas");
        verify(sdk,times(6)).captureTemplate();verify(sdk,times(1)).enroll(2);
    }
    @Test void invalidEnrollmentAuthorizationIsRepromptedWithoutRepeatingTheWrite()throws Exception {
        assertThat(run(fullInput().replace("CADASTRAR 2\n","INVENTARIO\nSIM\nCADASTRAR 2\n")))
            .contains("Autorize somente com CADASTRAR 2","Dedos DECLARADOS referência=Indicador direito novo=Indicador esquerdo")
            .doesNotContain("Número de execuções");
        verify(sdk,times(1)).enroll(2);verify(sdk,times(6)).captureTemplate();
    }
    private String run(String commands)throws Exception{
        var bytes=new ByteArrayOutputStream();
        TemplateDiagnostic.run(sdk,"COM5",vault,links,new BufferedReader(new StringReader(commands.replace("TESTAR_INTERFERENCIA 1 2\n","TESTAR_INTERFERENCIA 1 2\n2\n7\n"))),new PrintStream(bytes,true,StandardCharsets.UTF_8),store);
        verify(sdk,times(1)).initialize();verify(sdk,times(1)).terminate();
        verify(sdk,never()).setBuzzer(anyString());verify(sdk,never()).deleteTemplate(anyLong());verify(sdk,never()).saveTemplate(anyLong(),anyString());
        verify(vault,never()).store(any(),anyString(),anyString());verify(vault,never()).delete(anyString(),anyLong());
        verify(links,never()).insert(any());verify(sdk,never()).cancelCapture();
        String output=bytes.toString(StandardCharsets.UTF_8);
        assertThat(output).doesNotContain(T,A,N);for(String b:B)assertThat(output).doesNotContain(b);
        return output;
    }
    private Path session()throws IOException{
        try(var entries=Files.list(directory.resolve("diagnostic-interference"))){return entries.findFirst().orElseThrow();}
    }
    private String report()throws IOException{return Files.readString(session().resolve("report.log"));}

    @Test void completeExperimentKeepsOneSessionAndUsesIdenticalIndependentSamplesBeforeNewCaptures()throws Exception{
        String output=run(fullInput());
        assertThat(output).contains("ETAPA 1","ETAPA 2","ETAPA 3","ETAPA 4","ETAPA 5","igualdadeExata=true","Memória T","Memória A",
            "tentativasEscrita=0 chamadasEscritaSDK=0 ausênciaEscrita=true","DEDO DE REFERÊNCIA","DEDO RECÉM-CADASTRADO","correspondeEsperado=true");
        var order=inOrder(sdk);
        order.verify(sdk).captureTemplate();order.verify(sdk).matchTemplates(T,A);order.verify(sdk).matchTemplateById(1,A);
        order.verify(sdk).enroll(2);order.verify(sdk).template(2);order.verify(sdk).template(1);
        order.verify(sdk).matchTemplates(T,A);order.verify(sdk).matchTemplateById(1,A);
        order.verify(sdk).matchTemplates(T,T);order.verify(sdk).matchTemplates(A,A);order.verify(sdk).captureTemplate();
        var preserved=mockingDetails(sdk).getInvocations().stream().filter(i->i.getMethod().getName().equals("matchTemplates")
            && T.equals(i.getArgument(0)) && A.equals(i.getArgument(1))).toList();
        assertThat(preserved).hasSize(2);
        assertThat((String)preserved.get(0).getArgument(0)).isNotSameAs(T).isSameAs(preserved.get(1).getArgument(0));
        assertThat((String)preserved.get(0).getArgument(1)).isNotSameAs(A).isSameAs(preserved.get(1).getArgument(1));
        for(String b:B){verify(sdk).matchTemplates(T,b);verify(sdk).matchTemplates(A,b);verify(sdk).matchTemplateById(1,b);verify(sdk).matchTemplates(b,b);}
        verify(sdk,times(6)).captureTemplate();verify(sdk,times(2)).identify();verify(sdk,times(1)).enroll(2);
        Properties metadata=new Properties();try(var in=Files.newInputStream(session().resolve("new-template.properties"))){metadata.load(in);}
        assertThat(metadata.getProperty("template.id")).isEqualTo("2");assertThat(metadata.getProperty("sha256")).isEqualTo(TemplateCipher.hash(N));
        byte[] encrypted=Files.readAllBytes(session().resolve("new-template.enc"));
        assertThat(cipher.decrypt(encrypted,metadata.getProperty("aad"))).isEqualTo(N);
        assertThat(new String(encrypted,StandardCharsets.ISO_8859_1)).doesNotContain(N,T,A);
        assertThat(report()).contains("score=16000","qualidade=75","SHA-256="+TemplateCipher.hash(A)).doesNotContain(T,A,N);
        try(var files=Files.list(session())){assertThat(files.map(p->p.getFileName().toString())).containsExactlyInAnyOrder("report.log","new-template.enc","new-template.properties");}
    }

    @ParameterizedTest @ValueSource(strings={"device","vault","reservation","deletion"})
    void occupiedOrReservedIdNeverEnrolls(String source)throws Exception{
        switch(source){
            case "device" -> {enrolled.set(true);}
            case "vault" -> when(vault.ids("serial")).thenReturn(Set.of(1L,2L));
            case "reservation" -> when(links.usedIds("serial")).thenReturn(Set.of(2L));
            case "deletion" -> when(links.pendingDeletions("serial")).thenReturn(List.of(new StudentBiometricRepository.DeletionPending("op",2,"PENDING","")));
        }
        assertThat(run(fullInput())).contains("ocupado ou reservado");verify(sdk,never()).enroll(anyLong());verify(sdk,never()).captureTemplate();
        assertThat(report()).contains("ETAPA 5");
    }
    @ParameterizedTest @ValueSource(strings={"missing","different"})
    void missingOrDifferentSqliteCopyPreventsCaptureAndEnrollment(String type)throws Exception{
        when(vault.read("serial",1)).thenReturn(type.equals("missing")?Optional.empty():Optional.of(N));
        assertThat(run(fullInput())).contains(type.equals("missing")?"sem cópia SQLite":"Referência divergente");
        verify(sdk,never()).enroll(anyLong());verify(sdk,never()).captureTemplate();
    }
    @ParameterizedTest @ValueSource(strings={"templates","byId","capture"})
    void bothBaselineComparisonsMustSucceedBeforeEnrollment(String failure)throws Exception{
        if(failure.equals("templates"))when(sdk.matchTemplates(anyString(),anyString())).thenReturn(new MatchResult(ERROR_MATCHING,0));
        if(failure.equals("byId"))when(sdk.matchTemplateById(anyLong(),anyString())).thenReturn(new MatchResult(ERROR_MATCHING,0));
        if(failure.equals("capture"))when(sdk.captureTemplate()).thenReturn(new Template(ERROR_CAPTURE_TIMEOUT,"",0));
        assertThat(run(fullInput())).contains("Pré-condição não atendida");verify(sdk,never()).enroll(anyLong());
        if(!failure.equals("capture")){verify(sdk).matchTemplates(T,A);verify(sdk).matchTemplateById(1,A);}
    }
    @Test void explicitConfirmationCannotBeSubstitutedByGenericConsent()throws Exception{
        assertThat(run("TESTAR_INTERFERENCIA 1 2\n\nSIM\nSAIR\n")).contains("Cadastro cancelado");verify(sdk,never()).enroll(anyLong());
    }
    @Test void secondIdCheckAfterOperatorWaitPreventsOverwrite()throws Exception{
        var lists=new java.util.concurrent.atomic.AtomicInteger();
        when(sdk.templateIds()).thenAnswer(i->new TemplateIDs(SUCCESS,lists.incrementAndGet()>=3?new long[]{1,2}:new long[]{1}));
        assertThat(run(fullInput())).contains("ocupado ou reservado");verify(sdk,never()).enroll(anyLong());
    }
    @Test void nativeExceptionAfterEnrollmentStillArchivesAndComparesWithoutLeakingArguments()throws Exception{
        doAnswer(i->{enrolled.set(true);throw new IllegalStateException("SENSITIVE "+N);}).when(sdk).enroll(2);
        assertThat(run(fullInput())).contains("retCode=SEM_RETORNO","Novo template criptografado preservado","DEPOIS T versus A").doesNotContain("SENSITIVE");
        verify(sdk,times(6)).captureTemplate();assertThat(report()).doesNotContain(N,"SENSITIVE");
    }
    @Test void errorsInOldSampleMatchingDoNotSkipSelfComparisonsOrNewSamples()throws Exception{
        when(sdk.matchTemplates(T,A)).thenAnswer(i->{if(enrolled.get())throw new IllegalStateException("SENSITIVE "+A);return new MatchResult(SUCCESS,15000);});
        assertThat(run(fullInput())).contains("DEPOIS T versus A preservados retCode=SEM_RETORNO","autocomparação T","autocomparação A","T versus B5").doesNotContain("SENSITIVE");
        verify(sdk,times(6)).captureTemplate();
    }
    @Test void observedMatchingRegressionUsesOldDataAndDoesNotSuppressAnyLaterComparison()throws Exception{
        when(sdk.matchTemplates(T,A)).thenAnswer(i->new MatchResult(enrolled.get()?ERROR_MATCHING:SUCCESS,enrolled.get()?0:16000));
        when(sdk.matchTemplateById(1,A)).thenAnswer(i->new MatchResult(enrolled.get()?ERROR_MATCHING:SUCCESS,enrolled.get()?0:17000));
        assertThat(run(fullInput())).contains("ANTES T versus A retCode=SUCCESS","DEPOIS T versus A preservados retCode=ERROR_MATCHING score=0",
            "DEPOIS A preservada versus ID_REFERENCIA ID=1 retCode=ERROR_MATCHING score=0","autocomparação A retCode=SUCCESS","T versus B5");
        verify(sdk,times(6)).captureTemplate();
    }
    @Test void changedDeviceTemplateIsReportedButPreservedInputsAreStillCompared()throws Exception{
        when(sdk.template(1)).thenAnswer(i->new Template(SUCCESS,enrolled.get()?N:T));
        assertThat(run(fullInput())).contains("T relido versus T anterior igualdadeExata=false","DEPOIS T versus A preservados","Controle ID=1");
        verify(sdk,times(2)).matchTemplates(T,A);verify(sdk,never()).matchTemplates(N,A);
    }
    @Test void finalInventoryFailureIsInconclusiveAndDoesNotStopOtherEvidence()throws Exception{
        when(sdk.templateIds()).thenAnswer(i->new TemplateIDs(enrolled.get()?ERROR_COMM_USB:SUCCESS,enrolled.get()?null:new long[]{1}));
        assertThat(run(fullInput())).contains("T versus B5","Controle final INCONCLUSIVO","igualdade=NÃO_CONFIRMADA","ausênciaEscrita=true");
        assertThat(report()).contains("ERROR_COMM_USB");
    }
    @Test void failedIndependentCaptureIsNotRetriedAndDoesNotSkipOtherSamples()throws Exception{
        when(sdk.captureTemplate()).thenReturn(new Template(SUCCESS,A,70),new Template(SUCCESS,B[0],71),new Template(ERROR_CAPTURE,"",0),
            new Template(SUCCESS,B[2],73),new Template(SUCCESS,B[3],74),new Template(SUCCESS,B[4],75));
        assertThat(run(fullInput())).contains("B2 sem amostra válida","T versus B5","ETAPA 5");
        verify(sdk,times(6)).captureTemplate();verify(sdk,never()).matchTemplates(T,B[1]);
    }
    @Test void encryptionFailureAfterCaptureDoesNotDeleteOrRestoreAndKeepsResults()throws Exception{
        doThrow(new IllegalStateException("SENSITIVE "+N)).when(cipher).encrypt(anyString(),anyString());
        assertThat(run(fullInput())).contains("arquivamento criptografado do novo template retCode=SEM_RETORNO","DEPOIS T versus A","ETAPA 5").doesNotContain("SENSITIVE");
        verify(sdk,times(6)).captureTemplate();assertThat(report()).contains("ETAPA 5");
    }
    @Test void operatorMayStopAfterEnrollmentButFinalIntegrityStillRuns()throws Exception{
        assertThat(run("TESTAR_INTERFERENCIA 1 2\n\nCADASTRAR 2\nSAIR\nSAIR\n")).contains("cancelada pelo operador","ETAPA 5","Controle ID=1");
        verify(sdk,times(1)).captureTemplate();verify(sdk,never()).identify();assertThat(report()).contains("ausênciaEscrita=true");
    }
    @Test void invalidArgumentsNeverCaptureOrEnroll()throws Exception{
        assertThat(run("TESTAR_INTERFERENCIA 1\nTESTAR_INTERFERENCIA 1 1\nTESTAR_INTERFERENCIA -1 2\nTESTAR_INTERFERENCIA x 2\nSAIR\n")).contains("IDs positivos","IDs positivos distintos");
        verify(sdk,never()).captureTemplate();verify(sdk,never()).enroll(anyLong());
    }
    @ParameterizedTest @org.junit.jupiter.params.provider.EnumSource(value=RetCode.class,names={"ERROR_CAPTURE_CANCELED","ERROR_COMM_USB"})
    void failedNativeReturnIsRecordedAndDoesNotTriggerRecovery(RetCode code)throws Exception{
        doAnswer(i->{enrolled.set(true);return code;}).when(sdk).enroll(2);
        assertThat(run(fullInput())).contains("CaptureAndEnroll TÉRMINO ID=2 retCode="+code,"Novo template criptografado preservado","DEPOIS T versus A");
        verify(sdk,times(1)).enroll(2);
    }
    @Test void unsuccessfulEnrollmentWithoutTemplateStillCollectsComparisons()throws Exception{
        doReturn(ERROR_CAPTURE).when(sdk).enroll(2);
        assertThat(run(fullInput())).contains("Novo template NÃO ARQUIVADO","DEPOIS T versus A","T versus B5","ETAPA 5");
        assertThat(session().resolve("new-template.enc")).doesNotExist();
    }
    @Test void managedSessionIsRejectedBeforeAnyExperimentOperation()throws Exception{
        assertThatThrownBy(()->InterferenceDiagnostic.run(new BuzzerPolicySdk(sdk,BuzzerMode.MANAGED),vault,links,store,
            new BufferedReader(new StringReader("")),System.out,"serial","ICS",new String[]{"TESTAR_INTERFERENCIA","1","2"}))
            .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("PASSIVE");
        verifyNoInteractions(vault,links);verify(sdk,never()).enroll(anyLong());
    }
}
