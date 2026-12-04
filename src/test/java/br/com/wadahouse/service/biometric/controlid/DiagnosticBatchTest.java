package br.com.wadahouse.service.biometric.controlid;

import CIDBio.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import static CIDBio.RetCode.*;
import static org.mockito.Mockito.*;
import static org.assertj.core.api.Assertions.*;

class DiagnosticBatchTest {
    ControlIdSdk sdk;
    @BeforeEach void setup(){
        sdk=mock(ControlIdSdk.class);
        when(sdk.template(1)).thenReturn(new Template(SUCCESS,"REFERENCE_SECRET"));
        when(sdk.templateIds()).thenReturn(new TemplateIDs(SUCCESS,new long[]{1,2}));
        when(sdk.captureTemplate()).thenReturn(new Template(SUCCESS,"SAMPLE_SECRET",50));
        when(sdk.matchTemplates(anyString(),anyString())).thenReturn(new MatchResult(SUCCESS,16000));
        when(sdk.matchTemplateById(anyLong(),anyString())).thenReturn(new MatchResult(SUCCESS,17000));
        when(sdk.identify()).thenReturn(new IdentifyResult(SUCCESS,1,18000,60));
    }
    String run(String command,String input)throws Exception {
        var bytes=new ByteArrayOutputStream();
        DiagnosticBatch.run(command,null,sdk,id->id==1,new BufferedReader(new StringReader(input)),new PrintStream(bytes,true,StandardCharsets.UTF_8),id->Optional.empty());
        verify(sdk,never()).enroll(anyLong());verify(sdk,never()).saveTemplate(anyLong(),anyString());verify(sdk,never()).deleteTemplate(anyLong());verify(sdk,never()).setBuzzer(anyString());verify(sdk,never()).cancelCapture();
        String output=bytes.toString(StandardCharsets.UTF_8);assertThat(output).doesNotContain("REFERENCE_SECRET","SAMPLE_SECRET");return output;
    }
    @ParameterizedTest @ValueSource(strings={"0","-1","1.5","abc","2147483648","","99999999999999999999999"})
    void invalidCountIsRepromptedAndNeverConsumesAnAttempt(String invalid)throws Exception {
        assertThat(run("INVENTARIO",invalid+"\n2\n")).contains("Entrada inválida","programadas=2 realizadas=2 sucessos=2");
        verify(sdk,times(2)).templateIds();verify(sdk,never()).captureTemplate();
    }
    @Test void invalidFingerAndUnauthorizedIdAreRepromptedBeforeAnyCall()throws Exception {
        assertThat(run("IDENTIFICAR","0\n11\nabc\n2\n99\n1\n1\n\n"))
            .contains("Indicador direito","programadas=1 realizadas=1 sucessos=1");
        verify(sdk,times(1)).identify();
    }
    @Test void menuCommandsAndWhitespaceDuringReadinessCannotChangeCountersOrInvokeSdk()throws Exception {
        String out=run("IDENTIFICAR","2\n1\n2\nINVENTARIO\nCADASTRAR 2\n \n\nAUTOCOMPARAR\n\n");
        assertThat(out).contains(DiagnosticBatch.INVALID,"programadas=2 realizadas=2 sucessos=2","taxa=2/2");
        verify(sdk,times(2)).identify();verify(sdk,never()).templateIds();
    }
    @Test void partialCancellationPreservesIndividualResultsAndUnperformedCount()throws Exception {
        assertThat(run("IDENTIFICAR","2\n1\n3\n\nSAIR\n"))
            .contains("programadas=3 realizadas=1 sucessos=1 falhas=0","não realizadas=2 taxa=1/1","situação=cancelada","INDIVIDUAL comando=IDENTIFICAR tentativa=1/3");
        verify(sdk,times(1)).identify();
    }
    @Test void cancelingConfigurationDoesNotInventASuccessRateOrCallSdk()throws Exception {
        assertThat(run("INVENTARIO","SAIR\n")).contains("programadas=0 realizadas=0","taxa=0/0 (N/A)","situação=cancelada");
        verifyNoInteractions(sdk);
    }
    @Test void cancelingSecondCaptureRecordsPartialAttemptWithoutInventingInvalidCapture()throws Exception {
        assertThat(run("TESTAR_CAPTURA","2\n2\n\nSAIR\n"))
            .contains("programadas=2 realizadas=1 sucessos=0 falhas=1 capturas inválidas=0 não realizadas=1","situação=cancelada");
        verify(sdk,times(1)).captureTemplate();verify(sdk,times(1)).matchTemplates(anyString(),anyString());
    }
    @Test void timeoutContinuesOnlyAfterAnotherExplicitEnterAndExcludesErrorScoresAndQuality()throws Exception {
        when(sdk.captureTemplate()).thenReturn(new Template(ERROR_CAPTURE_TIMEOUT,"",0),new Template(SUCCESS,"SAMPLE_SECRET",40));
        assertThat(run("COMPARAR","2\n1\n2\n\nIDENTIFICAR\n\n"))
            .contains("capturas inválidas=1","realizadas=2 sucessos=1 falhas=1","n=2 mínimo=16000 máximo=17000 média=16500.00","n=1 mínimo=40 máximo=40 média=40.00");
        verify(sdk,times(2)).captureTemplate();verify(sdk,never()).identify();
    }
    @Test void criticalCommunicationStopsBeforeFurtherReadinessOrNativeCalls()throws Exception {
        when(sdk.captureTemplate()).thenReturn(new Template(ERROR_COMM_USB,"",0));
        assertThat(run("COMPARAR","2\n1\n3\n\n\n\n"))
            .contains("programadas=3 realizadas=1 sucessos=0 falhas=1","não realizadas=2","situação=interrompida por erro crítico","mínimo=N/A");
        verify(sdk,times(1)).captureTemplate();verify(sdk,never()).template(anyLong());
    }
    @Test void nullOrThrownNativeResultPreservesAnInterruptedAttempt()throws Exception {
        when(sdk.identify()).thenThrow(new IllegalStateException("SECRET_NATIVE_ARGUMENT"));
        assertThat(run("IDENTIFICAR","2\n1\n2\n\n"))
            .contains("realizadas=1 sucessos=0 falhas=1","situação=interrompida por erro crítico").doesNotContain("SECRET_NATIVE_ARGUMENT");
    }
    @Test void statisticsDistinguishWrongIdFromNativeMatchingSuccessAndIgnoreErrorZero()throws Exception {
        when(sdk.identify()).thenReturn(new IdentifyResult(SUCCESS,1,14000,60),new IdentifyResult(SUCCESS,2,16000,80),new IdentifyResult(ERROR_NOT_IDENTIFIED,0,0,0));
        assertThat(run("IDENTIFICAR","2\n1\n3\n\n\n\n"))
            .contains("realizadas=3 sucessos=1 falhas=2","taxa=1/3","n=2 mínimo=14000 máximo=16000 média=15000.00","n=2 mínimo=60 máximo=80 média=70.00","IDs incorretamente identificados=[2]");
    }
    @Test void negativeRejectionSucceedsExperimentWithoutTurningErrorZeroIntoMeasurement()throws Exception {
        when(sdk.matchTemplates(anyString(),anyString())).thenReturn(new MatchResult(ERROR_MATCHING,0));
        assertThat(run("TESTAR_DISTINTOS","2\n2\n7\n1\n\n\n"))
            .contains("Escolha outro dedo","sucessoNativo=false","sucessoExperimental=true","realizadas=1 sucessos=1","Scores de correspondências nativas SUCCESS: n=0 mínimo=N/A");
        verify(sdk,times(2)).captureTemplate();verify(sdk,times(1)).matchTemplates(anyString(),anyString());
    }
    @Test void falseAcceptanceFailsNegativeControl()throws Exception {
        assertThat(run("TESTAR_DISTINTOS","2\n7\n1\n\n\n")).contains("sucessoNativo=true","realizadas=1 sucessos=0 falhas=1");
    }
    @Test void inputIsNotReadWhileNativeCallIsBlocking()throws Exception {
        AtomicBoolean capturing=new AtomicBoolean();
        when(sdk.identify()).thenAnswer(invocation->{assertThat(capturing.compareAndSet(false,true)).isTrue();try{Thread.sleep(20);return new IdentifyResult(SUCCESS,1,16000,70);}finally{capturing.set(false);}});
        var input=new BufferedReader(new StringReader("2\n1\n2\n\nINVENTARIO\n\n")) {
            @Override public String readLine()throws IOException {assertThat(capturing.get()).isFalse();return super.readLine();}
        };
        DiagnosticBatch.run("IDENTIFICAR",null,sdk,id->true,input,new PrintStream(OutputStream.nullOutputStream()),id->Optional.empty());
        verify(sdk,times(2)).identify();verify(sdk,never()).templateIds();verify(sdk,never()).cancelCapture();
    }
    @ParameterizedTest @ValueSource(strings={"CADASTRAR","IMPORTAR","RESTAURAR","TESTAR_INTERFERENCIA"})
    void writeOperationsCannotBeRepeated(String command) {
        assertThatThrownBy(()->run(command,"100\n")).hasMessageContaining("Somente comandos de leitura");verifyNoInteractions(sdk);
    }
}
