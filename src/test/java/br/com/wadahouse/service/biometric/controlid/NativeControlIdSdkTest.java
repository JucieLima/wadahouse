package br.com.wadahouse.service.biometric.controlid;

import CIDBio.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class NativeControlIdSdkTest {
    @ParameterizedTest
    @EnumSource(value=RetCode.class,names={"ERROR_CAPTURE_TIMEOUT","ERROR_CAPTURE_CANCELED","ERROR_CAPTURE","ERROR_COMM_USB"})
    void outerErrorWinsOverManufacturersIncorrectInnerSuccess(RetCode code) {
        var vendor = mock(CIDBio.class);
        var capture = new ImageAndTemplate(code,new byte[0],0,0,"SECRET_INVALID_OUTPUT",91);
        assertThat(capture.getTemplate().getRetCode()).isEqualTo(RetCode.SUCCESS);
        when(vendor.CaptureImageAndTemplate()).thenReturn(capture);
        var result = new NativeControlIdSdk(vendor).captureTemplate();
        assertThat(result.getRetCode()).isEqualTo(code);
        assertThat(result.getTemplate()).isEmpty();
        assertThat(result.getQuality()).isEqualTo(-1);
    }
    @Test void successPreservesOriginalStringAndQualityWithoutThreshold() {
        var vendor=mock(CIDBio.class);
        when(vendor.CaptureImageAndTemplate()).thenReturn(new ImageAndTemplate(RetCode.SUCCESS,new byte[0],0,0,"QQ==",0));
        var result=new NativeControlIdSdk(vendor).captureTemplate();
        assertThat(result.getRetCode()).isEqualTo(RetCode.SUCCESS);
        assertThat(result.getTemplate()).isEqualTo("QQ==");assertThat(result.getQuality()).isZero();
    }
    @Test void emptySuccessHasNoUsableSampleOrQuality() {
        var vendor=mock(CIDBio.class);
        when(vendor.CaptureImageAndTemplate()).thenReturn(new ImageAndTemplate(RetCode.SUCCESS,new byte[0],0,0,"",88));
        var result=new NativeControlIdSdk(vendor).captureTemplate();
        assertThat(result.getRetCode()).isEqualTo(RetCode.SUCCESS);
        assertThat(result.getTemplate()).isEmpty();assertThat(result.getQuality()).isEqualTo(-1);
    }
    @Test void externalSuccessIsNotOverriddenByDivergentInnerCode() {
        var vendor=mock(CIDBio.class);var capture=mock(ImageAndTemplate.class);
        when(capture.getRetCode()).thenReturn(RetCode.SUCCESS);
        when(capture.getTemplate()).thenReturn(new Template(RetCode.ERROR_CAPTURE,"QQ==",42));
        when(vendor.CaptureImageAndTemplate()).thenReturn(capture);
        var result=new NativeControlIdSdk(vendor).captureTemplate();
        assertThat(result.getRetCode()).isEqualTo(RetCode.SUCCESS);
        assertThat(result.getTemplate()).isEqualTo("QQ==");
    }
}
