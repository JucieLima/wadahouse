package br.com.wadahouse.service.biometric.controlid;

import br.com.wadahouse.repository.*;
import java.io.*;
import java.util.*;
import org.junit.jupiter.api.*;
import static CIDBio.RetCode.*;
import static org.mockito.Mockito.*;
import static org.assertj.core.api.Assertions.*;

class TemplateDiagnosticTest {
    ControlIdSdk sdk;BiometricTemplateRepository vault;StudentBiometricRepository links;
    @BeforeEach void setup() {
        sdk=mock(ControlIdSdk.class);vault=mock(BiometricTemplateRepository.class);links=mock(StudentBiometricRepository.class);
        when(sdk.setSerialPort("COM5")).thenReturn(SUCCESS);when(sdk.initialize()).thenReturn(SUCCESS);when(sdk.terminate()).thenReturn(SUCCESS);
        when(sdk.information()).thenReturn(new CIDBio.DeviceInfo(SUCCESS,"1.6.4","serial","iDBio Pro"));
        when(sdk.getParameter(any())).thenReturn(new CIDBio.ParameterResult(SUCCESS,"ICS"));
        when(sdk.templateIds()).thenReturn(new CIDBio.TemplateIDs(SUCCESS,new long[]{1}));
        when(sdk.template(1)).thenReturn(new CIDBio.Template(SUCCESS,"SECRET_DEVICE"));
        when(vault.ids("serial")).thenReturn(Set.of(1L,2L));when(vault.read("serial",1)).thenReturn(Optional.of("SECRET_DATABASE"));
        when(vault.read("serial",2)).thenReturn(Optional.of("MISSING_DEVICE"));
        when(vault.compatibility("serial",1)).thenReturn("SDK Java 1.7.0; modelo=iDBio Pro; firmware=1.6.4; formato=ICS");
    }
    String run(String commands)throws Exception {
        var output=new ByteArrayOutputStream();
        TemplateDiagnostic.run(sdk,"COM5",vault,links,new BufferedReader(new StringReader(commands)),new PrintStream(output));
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
}
