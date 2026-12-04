package br.com.wadahouse.service.biometric.controlid;

import br.com.wadahouse.repository.*;
import java.io.*;
import java.util.*;
import org.junit.jupiter.api.*;
import static CIDBio.RetCode.*;
import static org.mockito.Mockito.*;
import static org.assertj.core.api.Assertions.*;

class TemplateDiagnosticTest {
    private static final String FIRST=Base64.getEncoder().encodeToString("FIRST_TEST_ONLY".getBytes(java.nio.charset.StandardCharsets.UTF_8));
    private static final String SECOND=Base64.getEncoder().encodeToString("SECOND_TEST_ONLY".getBytes(java.nio.charset.StandardCharsets.UTF_8));
    ControlIdSdk sdk;BiometricTemplateRepository vault;StudentBiometricRepository links;
    @BeforeEach void setup() {
        sdk=mock(ControlIdSdk.class);vault=mock(BiometricTemplateRepository.class);links=mock(StudentBiometricRepository.class);
        when(sdk.setSerialPort("COM5")).thenReturn(SUCCESS);when(sdk.initialize()).thenReturn(SUCCESS);when(sdk.terminate()).thenReturn(SUCCESS);
        when(sdk.information()).thenReturn(new CIDBio.DeviceInfo(SUCCESS,"1.6.4","serial","iDBio Pro"));
        when(sdk.getParameter(any())).thenReturn(new CIDBio.ParameterResult(SUCCESS,"ICS"));
        when(sdk.templateIds()).thenReturn(new CIDBio.TemplateIDs(SUCCESS,new long[]{1}));
        when(sdk.template(1)).thenReturn(new CIDBio.Template(SUCCESS,"SECRET_DEVICE"));
        when(sdk.matchTemplates(anyString(),anyString())).thenReturn(new CIDBio.MatchResult(ERROR_MATCHING,0));
        when(vault.ids("serial")).thenReturn(Set.of(1L,2L));when(vault.read("serial",1)).thenReturn(Optional.of("SECRET_DATABASE"));
        when(vault.read("serial",2)).thenReturn(Optional.of("MISSING_DEVICE"));
        when(vault.compatibility("serial",1)).thenReturn("SDK Java 1.7.0; modelo=iDBio Pro; firmware=1.6.4; formato=ICS");
    }
    private String batteryInput(String commands) {
        return ("\n"+commands).replace("AUTOCOMPARAR 1\n","AUTOCOMPARAR 1\n1\n")
            .replace("\nCOMPARAR 1\n","\nCOMPARAR 1\n2\n1\n\n")
            .replace("IDENTIFICAR\n","IDENTIFICAR\n2\n1\n1\n\n")
            .replace("TESTAR_CAPTURA\n","TESTAR_CAPTURA\n2\n1\n\n")
            .replace("TESTAR_DISTINTOS\n","TESTAR_DISTINTOS\n2\n7\n1\n\n").substring(1);
    }
    String run(String commands)throws Exception {
        var output=new ByteArrayOutputStream();
        TemplateDiagnostic.run(sdk,"COM5",vault,links,new BufferedReader(new StringReader(batteryInput(commands))),new PrintStream(output,true,java.nio.charset.StandardCharsets.UTF_8));
        verify(sdk,never()).setBuzzer(anyString());verify(sdk,never()).enroll(anyLong());verify(sdk,never()).deleteTemplate(anyLong());verify(sdk,never()).cancelCapture();
        return output.toString(java.nio.charset.StandardCharsets.UTF_8);
    }
    @Test void comparesBothPathsAndReportsCodesWithoutSamples()throws Exception {
        when(sdk.captureTemplate()).thenReturn(new CIDBio.Template(SUCCESS,"SECRET_LIVE",80));
        when(sdk.matchTemplates("SECRET_LIVE","SECRET_DATABASE")).thenReturn(new CIDBio.MatchResult(SUCCESS,15000));
        when(sdk.matchTemplateById(1,"SECRET_LIVE")).thenReturn(new CIDBio.MatchResult(ERROR_MATCHING,30));
        when(sdk.identify()).thenReturn(new CIDBio.IdentifyResult(ERROR_NOT_IDENTIFIED,0,0,80));
        assertThat(run("COMPARAR 1\nIDENTIFICAR\nSAIR\n")).contains("DIVERGENTE","AUSENTE NO EQUIPAMENTO","score=15000","ERROR_MATCHING","ERROR_NOT_IDENTIFIED","1.6.4","1.7.0").doesNotContain("SECRET_DEVICE","SECRET_DATABASE","SECRET_LIVE");
        verify(sdk,never()).saveTemplate(anyLong(),anyString());
    }
    @Test void restorationRequiresExactAuthorizationAndChecksReadback()throws Exception {
        assertThat(run("RESTAURAR 1\nSIM\nSAIR\n")).contains("cancelada");verify(sdk,never()).saveTemplate(anyLong(),anyString());
        when(sdk.saveTemplate(1,"SECRET_DATABASE")).thenReturn(SUCCESS);
        assertThat(run("RESTAURAR 1\nRESTAURAR serial 1\nSAIR\n")).contains("SaveTemplate ID=1: SUCCESS","DIVERGENTE/PENDENTE");
        verify(sdk).saveTemplate(1,"SECRET_DATABASE");
    }
    @Test void incompatibleFormatPreventsRestoration()throws Exception {
        when(vault.compatibility("serial",1)).thenReturn("different");
        assertThat(run("RESTAURAR 1\nSAIR\n")).contains("Compatibilidade divergente");verify(sdk,never()).saveTemplate(anyLong(),anyString());
    }
    @Test void unstableExtractionIsNotImported()throws Exception {
        when(links.forDevice("serial")).thenReturn(List.of(new br.com.wadahouse.model.StudentBiometric("link",10,"serial",1,"Indicador",java.time.Instant.now())));
        when(sdk.template(1)).thenReturn(new CIDBio.Template(SUCCESS,"FIRST"),new CIDBio.Template(SUCCESS,"FIRST"),new CIDBio.Template(SUCCESS,"SECOND"));
        assertThat(run("IMPORTAR\nSAIR\n")).contains("Extração não confirmada").doesNotContain("FIRST","SECOND");
        verify(vault,never()).store(any(),anyString(),anyString());
    }
    @Test void initializationFailureDoesNotAdoptOrTerminateAnotherSession() {
        when(sdk.initialize()).thenReturn(WARNING_ALREADY_INIT);
        assertThatThrownBy(()->run("SAIR\n")).hasMessageContaining("feche outros programas");
        verify(sdk,never()).terminate();
    }

    private void matches() {
        when(sdk.matchTemplates(anyString(),anyString())).thenReturn(new CIDBio.MatchResult(ERROR_MATCHING,0));
        when(sdk.matchTemplateById(anyLong(),anyString())).thenReturn(new CIDBio.MatchResult(ERROR_MATCHING,0));
    }
    private void noWrites() {
        verify(sdk,never()).saveTemplate(anyLong(),anyString());
        verify(vault,never()).store(any(),anyString(),anyString());verify(vault,never()).delete(anyString(),anyLong());
    }
    @Test void selfComparisonUsesExtractedTemplateAndDatabaseInTheVerifiedArgumentOrderWithoutCapture()throws Exception {
        matches();
        when(sdk.template(1)).thenReturn(new CIDBio.Template(SUCCESS,FIRST));
        when(vault.read("serial",1)).thenReturn(Optional.of(SECOND));
        String output=run("AUTOCOMPARAR 1\nSAIR\n");
        assertThat(output).contains("GetTemplate ID=1: SUCCESS","Base64=VÁLIDA","igualdade exata=false",
                "MatchTemplates extraído versus ele mesmo ID=1: ERROR_MATCHING",
                "MatchTemplateByID ID=1: ERROR_MATCHING",
                "MatchTemplates extraído versus SQLite ID=1: ERROR_MATCHING").doesNotContain(FIRST,SECOND,"FIRST_TEST_ONLY","SECOND_TEST_ONLY");
        var order=inOrder(sdk,vault);
        order.verify(sdk).matchTemplates(FIRST,FIRST);order.verify(sdk).matchTemplateById(1,FIRST);
        order.verify(vault).read("serial",1);order.verify(sdk).matchTemplates(FIRST,SECOND);
        verify(sdk,never()).captureTemplate();verify(sdk,never()).identify();noWrites();
    }
    @Test void missingDatabaseCopyDoesNotPreventDeviceSelfComparisons()throws Exception {
        matches();when(vault.read("serial",1)).thenReturn(Optional.empty());
        assertThat(run("AUTOCOMPARAR 1\nSAIR\n")).contains("Cópia SQLite ID=1: AUSENTE");
        verify(sdk).matchTemplates("SECRET_DEVICE","SECRET_DEVICE");verify(sdk).matchTemplateById(1,"SECRET_DEVICE");
        verify(sdk,never()).captureTemplate();noWrites();
    }
    @Test void extractionFailureDoesNotCaptureOrMatch()throws Exception {
        when(sdk.template(1)).thenReturn(new CIDBio.Template(ERROR_NO_TEMPLATE_WITH_ID,""));
        assertThat(run("AUTOCOMPARAR 1\nSAIR\n")).contains("ERROR_NO_TEMPLATE_WITH_ID","template ausente");
        verify(sdk,never()).matchTemplates(anyString(),anyString());verify(sdk,never()).matchTemplateById(anyLong(),anyString());
        verify(sdk,never()).captureTemplate();noWrites();
    }
    @Test void captureTestReportsAllThreeMatchesEvenWhenTheFirstSelfMatchFails()throws Exception {
        matches();
        when(sdk.captureTemplate()).thenReturn(new CIDBio.Template(SUCCESS,FIRST,38),new CIDBio.Template(SUCCESS,SECOND,83));
        when(sdk.matchTemplates(FIRST,SECOND)).thenReturn(new CIDBio.MatchResult(SUCCESS,12345));
        String output=run("TESTAR_CAPTURA\n\nSAIR\n");
        assertThat(output).contains("qualidade=38","qualidade=83","tamanhoCaracteres="+FIRST.length(),
                "tamanhoDecodificadoBytes=15","Base64=VÁLIDA","Indicador direito",
                "primeira captura versus ela mesma: ERROR_MATCHING",
                "primeira versus segunda captura: SUCCESS",
                "segunda captura versus ela mesma: ERROR_MATCHING").doesNotContain(FIRST,SECOND);
        var order=inOrder(sdk);
        order.verify(sdk).captureTemplate();order.verify(sdk).matchTemplates(FIRST,FIRST);
        order.verify(sdk).captureTemplate();order.verify(sdk).matchTemplates(FIRST,SECOND);order.verify(sdk).matchTemplates(SECOND,SECOND);
        verify(sdk,times(2)).captureTemplate();verify(sdk,never()).matchTemplateById(anyLong(),anyString());noWrites();
    }
    @Test void negativeControlRequestsDifferentFingersAndOnlyComparesTheTwoSamples()throws Exception {
        matches();when(sdk.captureTemplate()).thenReturn(new CIDBio.Template(SUCCESS,FIRST,60),new CIDBio.Template(SUCCESS,SECOND,70));
        assertThat(run("TESTAR_DISTINTOS\n\nSAIR\n")).contains("Indicador esquerdo","controle negativo","mediçãoEfetiva=false","qualidade=60","qualidade=70").doesNotContain(FIRST,SECOND);
        verify(sdk,times(2)).captureTemplate();verify(sdk,times(1)).matchTemplates(FIRST,SECOND);
        verify(sdk,never()).matchTemplates(FIRST,FIRST);verify(sdk,never()).matchTemplates(SECOND,SECOND);noWrites();
    }
    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings={"TESTAR_CAPTURA","TESTAR_DISTINTOS"})
    void failedFirstCaptureSkipsAllComparisonsAndTheSecondCapture(String command)throws Exception {
        when(sdk.captureTemplate()).thenReturn(new CIDBio.Template(ERROR_CAPTURE_TIMEOUT,"",0));
        assertThat(run(command+"\nSAIR\n")).contains("ERROR_CAPTURE_TIMEOUT","comparações dependentes não executadas","capturas inválidas=1");
        verify(sdk,times(1)).captureTemplate();verify(sdk,never()).matchTemplates(anyString(),anyString());noWrites();
    }
    @Test void failedSecondCaptureSkipsCrossAndSecondSelfComparison()throws Exception {
        matches();when(sdk.captureTemplate()).thenReturn(new CIDBio.Template(SUCCESS,FIRST,50),new CIDBio.Template(ERROR_CAPTURE,"",0));
        assertThat(run("TESTAR_CAPTURA\n\nSAIR\n")).contains("CaptureImageAndTemplate dedo DECLARADO=Indicador direito: ERROR_CAPTURE");
        verify(sdk,times(1)).matchTemplates(FIRST,FIRST);verify(sdk,times(1)).matchTemplates(anyString(),anyString());noWrites();
    }
    @Test void operatorCanCancelBeforeSecondCapture()throws Exception {
        matches();when(sdk.captureTemplate()).thenReturn(new CIDBio.Template(SUCCESS,FIRST,50));
        assertThat(run("TESTAR_CAPTURA\nSAIR\nSAIR\n")).contains("situação=cancelada");
        verify(sdk,times(1)).captureTemplate();noWrites();
    }
    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings={"not_base64!", " QQ==", "QQ==\n", "QQ===", "Q"})
    void invalidBase64IsReportedWithoutNormalizingTheStringPassedToSdk(String original)throws Exception {
        matches();when(sdk.template(1)).thenReturn(new CIDBio.Template(SUCCESS,original));when(vault.read("serial",1)).thenReturn(Optional.empty());
        String output=run("AUTOCOMPARAR 1\nSAIR\n");
        assertThat(output).contains("Base64=INVÁLIDA","sem correção");
        if(original.length()>1)assertThat(output).doesNotContain(original);
        verify(sdk).matchTemplates(original,original);verify(sdk).matchTemplateById(1,original);noWrites();
    }
    @Test void invalidCommandArgumentsNeverStartCaptureOrSelfComparison()throws Exception {
        assertThat(run("AUTOCOMPARAR -1\nAUTOCOMPARAR 1 2\nTESTAR_CAPTURA 1\nTESTAR_DISTINTOS 1\nSAIR\n")).contains("ID positivo","sem argumentos");
        verify(sdk,never()).captureTemplate();verify(sdk,never()).matchTemplates(anyString(),anyString());noWrites();
    }
}
