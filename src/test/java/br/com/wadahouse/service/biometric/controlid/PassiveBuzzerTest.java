package br.com.wadahouse.service.biometric.controlid;

import CIDBio.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class PassiveBuzzerTest {
    private final ControlIdSdk sdk=mock(ControlIdSdk.class);
    // The compatibility constructor must also be PASSIVE by default.
    private final ControlIdBiometricReader reader=new ControlIdBiometricReader(sdk,"COM5",false);

    @BeforeEach void setup(){
        when(sdk.setSerialPort("COM5")).thenReturn(RetCode.SUCCESS);
        when(sdk.initialize()).thenReturn(RetCode.SUCCESS);
        when(sdk.terminate()).thenReturn(RetCode.SUCCESS);
        when(sdk.getBuzzer()).thenReturn(new ParameterResult(RetCode.SUCCESS,"1"));
        when(sdk.getParameter(any())).thenReturn(new ParameterResult(RetCode.SUCCESS,"0"));
        when(sdk.information()).thenReturn(new DeviceInfo(RetCode.SUCCESS,"test","serial","mock"));
        when(sdk.templateIds()).thenReturn(new TemplateIDs(RetCode.SUCCESS,new long[0]));
    }
    @AfterEach void closeAndCheck(){reader.close();verify(sdk,never()).setBuzzer(anyString());}

    @Test void initializesReconnectsAndClosesWithoutChangingPhysicalState(){
        reader.initialize().join();reader.initialize().join();
        reader.disconnect().join();reader.initialize().join();reader.close();
        verify(sdk,times(2)).initialize();verify(sdk,times(2)).terminate();
        verify(sdk,never()).getBuzzer();
    }

    @ParameterizedTest @EnumSource(value=RetCode.class,names={"SUCCESS","ERROR_CAPTURE","ERROR_CAPTURE_CANCELED","ERROR_COMM_USB"})
    void enrollmentOutcomesNeverWriteBuzzer(RetCode code){
        reader.initialize().join();when(sdk.enroll(1234)).thenReturn(code);
        if(code==RetCode.SUCCESS){
            reader.enroll(1234).join();
            when(sdk.template(1234)).thenReturn(new Template(RetCode.SUCCESS,"MOCK_ONLY"));
            assertThat(reader.exportTemplate(1234).join()).isEqualTo("MOCK_ONLY");
        }else assertThatThrownBy(()->reader.enroll(1234).join()).isInstanceOf(CompletionException.class);
        verify(sdk).enroll(1234);verify(sdk,never()).getBuzzer();
        // No pending restoration may block the next operation after any native outcome.
        reader.information().join();
    }

    @Test void thrownEnrollmentExceptionNeverRestoresBuzzer(){
        reader.initialize().join();when(sdk.enroll(1234)).thenThrow(new IllegalStateException("mock"));
        assertThatThrownBy(()->reader.enroll(1234).join()).isInstanceOf(CompletionException.class);
        reader.information().join();
    }

    @Test void actualCancellationPathWaitsForCaptureAndNeverWrites()throws Exception{
        reader.initialize().join();var entered=new CountDownLatch(1);var canceled=new CountDownLatch(1);
        when(sdk.enroll(1234)).thenAnswer(i->{entered.countDown();assertThat(canceled.await(3,TimeUnit.SECONDS)).isTrue();return RetCode.ERROR_CAPTURE_CANCELED;});
        when(sdk.cancelCapture()).thenAnswer(i->{canceled.countDown();return RetCode.SUCCESS;});
        var operation=reader.enroll(1234);
        try{
            assertThat(entered.await(3,TimeUnit.SECONDS)).isTrue();reader.cancelCapture().get(3,TimeUnit.SECONDS);
            assertThatThrownBy(()->operation.get(3,TimeUnit.SECONDS)).isInstanceOf(ExecutionException.class);
            verify(sdk).cancelCapture();
        }finally{canceled.countDown();}
    }

    @Test void identificationAndItsExceptionsNeverRestoreBuzzer(){
        reader.initialize().join();
        when(sdk.identify()).thenReturn(new IdentifyResult(RetCode.SUCCESS,1234,20000,80),
            new IdentifyResult(RetCode.ERROR_NOT_IDENTIFIED,0,0,0),new IdentifyResult(RetCode.ERROR_COMM_USB,0,0,0));
        assertThat(reader.identify().join()).hasValue(1234);
        assertThat(reader.identify().join()).isEmpty();
        assertThatThrownBy(()->reader.identify().join()).isInstanceOf(CompletionException.class);
        when(sdk.identify()).thenThrow(new IllegalStateException("mock"));
        assertThatThrownBy(()->reader.identify().join()).isInstanceOf(CompletionException.class);
    }

    @Test void guardBlocksUnexpectedWritesAndAllowsParameterReads(){
        var guarded=new BuzzerPolicySdk(sdk,BuzzerMode.PASSIVE);
        assertThatThrownBy(()->guarded.setBuzzer("1")).isInstanceOf(IllegalStateException.class).hasMessageContaining("PASSIVE");
        assertThatThrownBy(()->guarded.setBuzzer("0")).isInstanceOf(IllegalStateException.class);
        guarded.getBuzzer();guarded.getParameter(ConfigParam.BUZZER_ON);guarded.getParameter(ConfigParam.TEMPLATE_FORMAT);
        verify(sdk).getBuzzer();verify(sdk).getParameter(ConfigParam.BUZZER_ON);verify(sdk).getParameter(ConfigParam.TEMPLATE_FORMAT);
    }
}
