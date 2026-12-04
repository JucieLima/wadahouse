package br.com.wadahouse.service.biometric.controlid;

import br.com.wadahouse.service.biometric.BiometricReader;
import java.io.*;
import java.util.OptionalLong;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.Test;
import static org.mockito.Mockito.*;

class ControlIdDiagnosticTest {
    private BiometricReader device(Set<Long> ids) {
        var reader = mock(BiometricReader.class);
        when(reader.initialize()).thenReturn(CompletableFuture.completedFuture(null));
        when(reader.information()).thenReturn(CompletableFuture.completedFuture(new BiometricReader.Information("fake", "fake", "fake")));
        when(reader.templateIds()).thenReturn(CompletableFuture.completedFuture(ids));
        when(reader.closeAsync()).thenReturn(CompletableFuture.completedFuture(null));
        return reader;
    }

    private void run(BiometricReader reader, String commands) throws IOException {
        ControlIdDiagnostic.run(reader, new BufferedReader(new StringReader(commands)), new PrintStream(OutputStream.nullOutputStream()));
    }

    @Test void emptyInputNeverEnrollsOrCaptures() throws Exception {
        var reader = device(Set.of());
        run(reader, "\n\n");
        verify(reader, never()).enroll(anyLong());
        verify(reader, never()).identify();
        verify(reader).closeAsync();
    }

    @Test void occupiedIdCannotBeEnrolled() throws Exception {
        var reader = device(Set.of(1234L));
        run(reader, "1234\n\n");
        verify(reader, never()).enroll(anyLong());
    }

    @Test void enrollmentNeedsExactExplicitConfirmation() throws Exception {
        var reader = device(Set.of());
        run(reader, "1234\nSIM\n\n");
        verify(reader, never()).enroll(anyLong());
        when(reader.enroll(1234)).thenReturn(CompletableFuture.completedFuture(null));
        when(reader.identify()).thenReturn(CompletableFuture.completedFuture(OptionalLong.of(1234)));
        run(reader, "1234\nCADASTRAR 1234\n\nIDENTIFICAR\n\n");
        verify(reader).enroll(1234);
        verify(reader).identify();
    }

    @Test void readOnlyReportsRawSdkResultWithoutWritingOrExposingTemplate() throws Exception {
        var sdk=mock(ControlIdSdk.class);
        when(sdk.setSerialPort("COM5")).thenReturn(CIDBio.RetCode.SUCCESS);
        when(sdk.initialize()).thenReturn(CIDBio.RetCode.SUCCESS);
        when(sdk.information()).thenReturn(new CIDBio.DeviceInfo(CIDBio.RetCode.SUCCESS,"test","serial","mock"));
        when(sdk.getParameter(any())).thenReturn(new CIDBio.ParameterResult(CIDBio.RetCode.SUCCESS,"0"));
        when(sdk.templateIds()).thenReturn(new CIDBio.TemplateIDs(CIDBio.RetCode.SUCCESS,new long[]{900001}));
        when(sdk.template(900001)).thenReturn(new CIDBio.Template(CIDBio.RetCode.SUCCESS,"SECRET_TEMPLATE"));
        when(sdk.captureTemplate()).thenReturn(new CIDBio.Template(CIDBio.RetCode.SUCCESS,"LIVE_SAMPLE",80));
        when(sdk.matchTemplates(anyString(),anyString())).thenReturn(new CIDBio.MatchResult(CIDBio.RetCode.SUCCESS,20000));
        when(sdk.identify()).thenReturn(new CIDBio.IdentifyResult(CIDBio.RetCode.ERROR_NOT_IDENTIFIED,0,0,0),new CIDBio.IdentifyResult(CIDBio.RetCode.SUCCESS,900001,12000,80));
        when(sdk.terminate()).thenReturn(CIDBio.RetCode.SUCCESS);
        var output=new ByteArrayOutputStream();
        ControlIdDiagnostic.runReadOnly(sdk,"COM5",new BufferedReader(new StringReader("IDENTIFICAR\n2\n900001\n2\n\n\nCOMPARAR\n2\n900001\n1\n\nSAIR\n")),new PrintStream(output));
        org.assertj.core.api.Assertions.assertThat(output.toString()).contains("ERROR_NOT_IDENTIFIED","ID=900001","caracteres=15").doesNotContain("SECRET_TEMPLATE","LIVE_SAMPLE");
        verify(sdk,never()).setBuzzer(anyString());verify(sdk,never()).enroll(anyLong());verify(sdk,never()).deleteTemplate(anyLong());verify(sdk,never()).cancelCapture();verify(sdk).terminate();
    }

    @Test void backupExportsOnlyAfterDoubleReadingTemplatesAndNeverWritesDevice() throws Exception {
        var sdk=mock(ControlIdSdk.class);
        when(sdk.setSerialPort("COM5")).thenReturn(CIDBio.RetCode.SUCCESS);when(sdk.initialize()).thenReturn(CIDBio.RetCode.SUCCESS);
        when(sdk.information()).thenReturn(new CIDBio.DeviceInfo(CIDBio.RetCode.SUCCESS,"test","serial","mock"));
        when(sdk.getParameter(CIDBio.ConfigParam.TEMPLATE_FORMAT)).thenReturn(new CIDBio.ParameterResult(CIDBio.RetCode.SUCCESS,"ICS"));
        when(sdk.templateIds()).thenReturn(new CIDBio.TemplateIDs(CIDBio.RetCode.SUCCESS,new long[]{900001}));
        when(sdk.template(900001)).thenReturn(new CIDBio.Template(CIDBio.RetCode.SUCCESS,"SECRET_TEMPLATE"));
        when(sdk.terminate()).thenReturn(CIDBio.RetCode.SUCCESS);
        var output=new ByteArrayOutputStream();ControlIdDiagnostic.exportBackup(sdk,"COM5",output);
        var data=new DataInputStream(new ByteArrayInputStream(output.toByteArray()));
        org.assertj.core.api.Assertions.assertThat(data.readUTF()).isEqualTo("WADAHOUSE-CIDBIO-ICS-1");
        org.assertj.core.api.Assertions.assertThat(data.readUTF()).isEqualTo("serial");
        org.assertj.core.api.Assertions.assertThat(data.readInt()).isEqualTo(1);
        org.assertj.core.api.Assertions.assertThat(data.readLong()).isEqualTo(900001);
        org.assertj.core.api.Assertions.assertThat(data.readUTF()).isEqualTo("SECRET_TEMPLATE");
        verify(sdk,times(2)).template(900001);verify(sdk,never()).setBuzzer(anyString());verify(sdk,never()).enroll(anyLong());verify(sdk,never()).deleteTemplate(anyLong());
    }
}
