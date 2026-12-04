package br.com.wadahouse.service.biometric.controlid;

import CIDBio.*;
import java.io.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import static org.mockito.Mockito.*;
import static org.assertj.core.api.Assertions.*;
import static CIDBio.RetCode.*;

class ReadOnlySdkExperimentTest {
    ControlIdSdk sdk;
    @BeforeEach void setup() {
        sdk=mock(ControlIdSdk.class);
        when(sdk.setSerialPort("COM_TEST")).thenReturn(SUCCESS);when(sdk.initialize()).thenReturn(SUCCESS);when(sdk.terminate()).thenReturn(SUCCESS);
        when(sdk.information()).thenReturn(new DeviceInfo(SUCCESS,"mock","mock","mock"));
        when(sdk.getParameter(any())).thenReturn(new ParameterResult(SUCCESS,"ICS"));
        when(sdk.templateIds()).thenReturn(new TemplateIDs(SUCCESS,new long[]{900001,900002}));
        when(sdk.template(900001)).thenReturn(new Template(SUCCESS,"REFERENCE_SECRET"));
        when(sdk.matchTemplates(anyString(),anyString())).thenReturn(new MatchResult(SUCCESS,20000));
        when(sdk.matchTemplateById(anyLong(),anyString())).thenReturn(new MatchResult(SUCCESS,20000));
    }
    String run(String commands)throws Exception {
        var bytes=new ByteArrayOutputStream();
        ReadOnlySdkExperiment.run(sdk,"COM_TEST",new BufferedReader(new StringReader(commands)),new PrintStream(bytes,true,java.nio.charset.StandardCharsets.UTF_8));
        verify(sdk,never()).enroll(anyLong());verify(sdk,never()).deleteTemplate(anyLong());verify(sdk,never()).saveTemplate(anyLong(),anyString());verify(sdk,never()).setBuzzer(anyString());verify(sdk,never()).cancelCapture();
        return bytes.toString(java.nio.charset.StandardCharsets.UTF_8);
    }
    @ParameterizedTest
    @EnumSource(value=RetCode.class,names={"ERROR_CAPTURE_TIMEOUT","ERROR_CAPTURE_CANCELED","ERROR_CAPTURE","ERROR_COMM_USB","SUCCESS"})
    void failedOrEmptyCaptureNeverTriggersDependentMatches(RetCode code)throws Exception {
        when(sdk.captureTemplate()).thenReturn(new Template(code,code==SUCCESS?"":"UNTRUSTED_SECRET",-1));
        assertThat(run("900001\nCONTEXTO 900001 indicador direito\nCOMPARAR\n\nTESTAR_CAPTURA\n\nSAIR\n"))
            .contains(code.name(),"comparações dependentes não executadas").doesNotContain("UNTRUSTED_SECRET");
        verify(sdk,never()).matchTemplates(anyString(),anyString());verify(sdk,never()).matchTemplateById(anyLong(),anyString());
    }
    @Test void inventoryOnlyReadsAuthorizedContentAndDoesNotExposeIt()throws Exception {
        assertThat(run("900001\nINVENTARIO\nSAIR\n")).contains("ID existente=900002","SHA-256=").doesNotContain("REFERENCE_SECRET");
        verify(sdk,never()).template(900002);
    }
    @Test void malformedAuthorizationIsContextualAndNeverStartsASession() {
        assertThatThrownBy(()->run("abc\n")).isInstanceOf(IllegalArgumentException.class)
            .hasMessageContaining("IDs numéricos positivos autorizados");
        verifyNoInteractions(sdk);
    }
    @Test void identificationRequiresContextAndExplicitReadiness()throws Exception {
        when(sdk.identify()).thenReturn(new IdentifyResult(SUCCESS,900001,15000,42));
        assertThat(run("900001\nIDENTIFICAR\nCONTEXTO 900001 indicador direito\nIDENTIFICAR\nSAIR\nIDENTIFICAR\n\nSAIR\n"))
            .contains("Defina CONTEXTO","Captura cancelada","APRESENTE AGORA","correspondeIDEsperado=true","dedo DECLARADO=indicador direito");
        verify(sdk,times(1)).identify();
    }
    @Test void sameAndDifferentFingerTestsRecordDeclaredLabelsAndDoNotPersistSamples()throws Exception {
        when(sdk.captureTemplate()).thenReturn(new Template(SUCCESS,"FIRST_SECRET",40),new Template(SUCCESS,"SECOND_SECRET",70));
        assertThat(run("900001\nCONTEXTO 900001 indicador direito\nTESTAR_DISTINTOS\n\nindicador esquerdo\n\nSAIR\n"))
            .contains("OUTRO dedo","indicador esquerdo","dedos DECLARADOS distintos").doesNotContain("FIRST_SECRET","SECOND_SECRET");
        verify(sdk).matchTemplates("FIRST_SECRET","SECOND_SECRET");verify(sdk,times(2)).captureTemplate();
    }
}
