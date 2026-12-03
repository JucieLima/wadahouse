package br.com.wadahouse.service.biometric.controlid;

import CIDBio.*;
import java.io.*;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class BuzzerConsoleTest {
    private final ControlIdSdk sdk=mock(ControlIdSdk.class);
    private String run(String commands)throws IOException{
        when(sdk.setSerialPort("COM5")).thenReturn(RetCode.SUCCESS);
        when(sdk.initialize()).thenReturn(RetCode.SUCCESS);
        when(sdk.terminate()).thenReturn(RetCode.SUCCESS);
        var bytes=new ByteArrayOutputStream();
        ControlIdDiagnostic.runBuzzerConsole(sdk,"COM5",new BufferedReader(new StringReader(commands)),new PrintStream(bytes));
        verify(sdk,never()).enroll(anyLong());verify(sdk,never()).deleteTemplate(anyLong());
        verify(sdk,never()).saveTemplate(anyLong(),anyString());verify(sdk).terminate();
        return bytes.toString(java.nio.charset.StandardCharsets.UTF_8);
    }
    @Test void emptyConsoleDoesNotAutomaticallyReadWriteOrRestore()throws Exception{
        run("SAIR\n");verify(sdk,never()).setBuzzer(anyString());verify(sdk,never()).getBuzzer();
    }
    @Test void statusIsReadOnly()throws Exception{
        when(sdk.getBuzzer()).thenReturn(new ParameterResult(RetCode.SUCCESS,"0"));
        assertThat(run("BUZZER_STATUS\nSAIR\n")).contains("valor=0");
        verify(sdk).getBuzzer();verify(sdk,never()).setBuzzer(anyString());
    }
    @Test void explicitWritesAreConfirmedInOrderAndNotRestoredOnExit()throws Exception{
        when(sdk.setBuzzer(anyString())).thenReturn(RetCode.SUCCESS);
        when(sdk.getBuzzer()).thenReturn(new ParameterResult(RetCode.SUCCESS,"1"),new ParameterResult(RetCode.SUCCESS,"0"));
        assertThat(run("BUZZER_ON\nBUZZER_OFF\nSAIR\n")).contains("Alteração confirmada por leitura.");
        var order=inOrder(sdk);order.verify(sdk).setBuzzer("1");order.verify(sdk).getBuzzer();
        order.verify(sdk).setBuzzer("0");order.verify(sdk).getBuzzer();order.verify(sdk).terminate();
        verify(sdk,times(2)).setBuzzer(anyString());
    }
    @Test void failedWriteStillReadsAndNeverAnnouncesSuccess()throws Exception{
        when(sdk.setBuzzer("1")).thenReturn(RetCode.ERROR_COMM_USB);
        when(sdk.getBuzzer()).thenReturn(new ParameterResult(RetCode.SUCCESS,"1"));
        assertThat(run("BUZZER_ON\nSAIR\n")).contains("Alteração não confirmada").doesNotContain("Alteração confirmada por leitura.");
        verify(sdk).getBuzzer();verify(sdk,times(1)).setBuzzer(anyString());
    }
    @Test void mismatchedReadbackIsNotSuccess()throws Exception{
        when(sdk.setBuzzer("1")).thenReturn(RetCode.SUCCESS);
        when(sdk.getBuzzer()).thenReturn(new ParameterResult(RetCode.SUCCESS,"0"));
        assertThat(run("BUZZER_ON\nSAIR\n")).contains("Alteração não confirmada").doesNotContain("Alteração confirmada por leitura.");
    }
}
