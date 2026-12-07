package br.com.wadahouse.service.biometric.controlid;

import CIDBio.*;
import java.io.*;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class DistributionDiagnosticTest {
    final ControlIdSdk sdk=mock(ControlIdSdk.class);
    final ByteArrayOutputStream bytes=new ByteArrayOutputStream();
    final PrintStream out=new PrintStream(bytes);
    void ready(){when(sdk.setSerialPort("COM3")).thenReturn(RetCode.SUCCESS);when(sdk.initialize()).thenReturn(RetCode.SUCCESS);when(sdk.terminate()).thenReturn(RetCode.SUCCESS);}
    @Test void basicDiagnosticUsesOnlyConnectionInformationAndTermination()throws Exception {
        ready();when(sdk.information()).thenReturn(new DeviceInfo(RetCode.SUCCESS,"firmware","serial omitted","model"));
        DistributionDiagnostic.BasicSession.run(sdk,"COM3",out);
        var order=inOrder(sdk);order.verify(sdk).setSerialPort("COM3");order.verify(sdk).initialize();order.verify(sdk).information();order.verify(sdk).terminate();verifyNoMoreInteractions(sdk);
        assertThat(bytes.toString()).contains("SUCCESS (0)").doesNotContain("serial omitted");
    }
    @Test void communicationFailureDoesNotAdoptOrTerminateAnotherSession(){
        ready();when(sdk.initialize()).thenReturn(RetCode.ERROR_NO_DEVICE);
        assertThatThrownBy(()->DistributionDiagnostic.BasicSession.run(sdk,"COM3",out)).isInstanceOf(IOException.class);
        verify(sdk).setSerialPort("COM3");verify(sdk).initialize();verifyNoMoreInteractions(sdk);
    }
    @Test void queryFailureStillTerminatesOwnedSession(){
        ready();when(sdk.information()).thenThrow(new UnsatisfiedLinkError("fake"));
        assertThatThrownBy(()->DistributionDiagnostic.BasicSession.run(sdk,"COM3",out)).isInstanceOf(UnsatisfiedLinkError.class);verify(sdk).terminate();
    }
}
