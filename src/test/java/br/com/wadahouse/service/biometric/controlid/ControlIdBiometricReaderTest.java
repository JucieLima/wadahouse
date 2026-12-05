package br.com.wadahouse.service.biometric.controlid;

import CIDBio.*;
import br.com.wadahouse.service.biometric.BiometricException;
import java.util.concurrent.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import static br.com.wadahouse.service.biometric.BiometricException.Reason.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class ControlIdBiometricReaderTest {
    private final ControlIdSdk sdk = mock(ControlIdSdk.class);
    private final ControlIdBiometricReader reader = new ControlIdBiometricReader(sdk, "COM5", false, BuzzerMode.MANAGED);

    @AfterEach void close() { reader.close(); }
    @Test void managedPrimitivesStaySequentialAndNeverWriteBuzzerEvenInManagedPolicy(){
        initialize();clearInvocations(sdk);
        when(sdk.checkFingerprint()).thenReturn(RetCode.ERROR_NO_FINGER_DETECTED,RetCode.SUCCESS);
        when(sdk.captureTemplate()).thenReturn(new Template(RetCode.SUCCESS,"QQ==",0));
        when(sdk.matchTemplates(anyString(),anyString())).thenReturn(new MatchResult(RetCode.SUCCESS,20000));
        when(sdk.mergeTemplates(anyString(),anyString(),anyString())).thenReturn(new Template(RetCode.SUCCESS,"TQ=="));
        when(sdk.templateIds()).thenReturn(new TemplateIDs(RetCode.WARNING_NO_IDS_ON_DEVICE,new long[0]));
        when(sdk.saveTemplate(1234,"TQ==")).thenReturn(RetCode.SUCCESS);
        when(sdk.matchTemplateById(1234,"QQ==")).thenReturn(new MatchResult(RetCode.ERROR_MATCHING,0));
        assertThat(reader.sensorFree().join()).isTrue();assertThat(reader.sensorFree().join()).isFalse();
        assertThat(reader.captureSample().join().quality()).isZero();assertThat(reader.matches("QQ==","QQ==").join()).isTrue();
        assertThat(reader.merge("QQ==","QQ==","QQ==").join()).isEqualTo("TQ==");reader.saveNewTemplate(1234,"TQ==").join();
        assertThat(reader.matchesById(1234,"QQ==").join()).isFalse();
        verify(sdk,never()).setBuzzer(anyString());verify(sdk,never()).getBuzzer();verify(sdk,never()).getParameter(any());verify(sdk,never()).enroll(anyLong());
        when(sdk.templateIds()).thenReturn(new TemplateIDs(RetCode.SUCCESS,new long[]{1234}));fails(reader.saveNewTemplate(1234,"TQ=="),ID_OCCUPIED);verify(sdk,times(1)).saveTemplate(anyLong(),anyString());
    }
    @ParameterizedTest @CsvSource({"ERROR_COMM_USB,COMMUNICATION","ERROR_UNAVAILABLE_FEATURE,UNAVAILABLE","ERROR_CAPTURE_TIMEOUT,TIMEOUT","ERROR_CAPTURE_CANCELED,CANCELED"})
    void managedErrorsAreNotConvertedToMismatch(RetCode code,BiometricException.Reason reason){
        initialize();when(sdk.matchTemplates(anyString(),anyString())).thenReturn(new MatchResult(code,0));fails(reader.matches("QQ==","Qg=="),reason);
        when(sdk.captureTemplate()).thenReturn(new Template(code,"QQ==",70));fails(reader.captureSample(),reason);
    }

    private void initialize() {
        when(sdk.setSerialPort("COM5")).thenReturn(RetCode.SUCCESS);
        when(sdk.initialize()).thenReturn(RetCode.SUCCESS);
        when(sdk.terminate()).thenReturn(RetCode.SUCCESS);
        reader.initialize().join();
        when(sdk.getBuzzer()).thenReturn(new ParameterResult(RetCode.SUCCESS,"0"),new ParameterResult(RetCode.SUCCESS,"1"),new ParameterResult(RetCode.SUCCESS,"0"));
        when(sdk.setBuzzer(anyString())).thenReturn(RetCode.SUCCESS);
    }

    private static void fails(CompletableFuture<?> operation, BiometricException.Reason reason) {
        assertThatThrownBy(operation::join).isInstanceOf(CompletionException.class)
                .hasCauseInstanceOf(BiometricException.class)
                .satisfies(e -> assertThat(((BiometricException) e.getCause()).reason()).isEqualTo(reason));
    }

    @Test void lifecycleAndInformationDoNotLoadNativeCode() {
        verifyNoInteractions(sdk);
        fails(reader.information(), NOT_INITIALIZED);
        initialize();
        reader.initialize().join();
        when(sdk.information()).thenReturn(new DeviceInfo(RetCode.SUCCESS, "1.6.4", "test-serial", "iDBio Pro"));
        var info = reader.information().join();
        assertThat(info.model()).isEqualTo("iDBio Pro");
        assertThat(info.firmware()).isEqualTo("1.6.4");
        assertThat(info.serialNumber()).isEqualTo("test-serial");
        reader.close();
        reader.close();
        var order = inOrder(sdk);
        order.verify(sdk).setSerialPort("COM5");
        order.verify(sdk).initialize();
        order.verify(sdk).information();
        order.verify(sdk).terminate();
        fails(reader.identify(), CLOSED);
    }

    @Test void disablesBuzzerOnceAndConfirmsBeforeCapture(){
        when(sdk.getBuzzer()).thenReturn(new ParameterResult(RetCode.SUCCESS,"1"),new ParameterResult(RetCode.SUCCESS,"0"));
        when(sdk.setBuzzer("0")).thenReturn(RetCode.SUCCESS);
        when(sdk.information()).thenReturn(new DeviceInfo(RetCode.SUCCESS,"test","test","mock"));
        initialize();reader.initialize().join();
        when(sdk.identify()).thenReturn(new IdentifyResult(RetCode.ERROR_NOT_IDENTIFIED,0,0,0));
        reader.identify().join();reader.identify().join();
        verify(sdk,times(1)).setBuzzer("0");verify(sdk,times(2)).getBuzzer();
        var order=inOrder(sdk);order.verify(sdk).initialize();order.verify(sdk).getBuzzer();order.verify(sdk).setBuzzer("0");order.verify(sdk).getBuzzer();order.verify(sdk).information();order.verify(sdk,times(2)).identify();
    }
    @Test void restoresOriginalOnConfirmationFailureAndPreservesIdentification(){
        when(sdk.getBuzzer()).thenReturn(new ParameterResult(RetCode.SUCCESS,"1"));
        when(sdk.setBuzzer(anyString())).thenReturn(RetCode.SUCCESS);
        initialize();
        verify(sdk).setBuzzer("0");verify(sdk).setBuzzer("1");
        when(sdk.identify()).thenReturn(new IdentifyResult(RetCode.ERROR_NOT_IDENTIFIED,0,0,0));
        assertThat(reader.identify().join()).isEmpty();
    }
    @Test void unsupportedBuzzerNeverPreventsInitialization(){
        when(sdk.getBuzzer()).thenReturn(new ParameterResult(RetCode.ERROR_UNAVAILABLE_FEATURE,""));
        initialize();verify(sdk,never()).setBuzzer(anyString());
        when(sdk.identify()).thenReturn(new IdentifyResult(RetCode.ERROR_NOT_IDENTIFIED,0,0,0));
        assertThat(reader.identify().join()).isEmpty();
    }
    @Test void idsAndEmptyDeviceWarning() {
        initialize();
        when(sdk.templateIds()).thenReturn(new TemplateIDs(RetCode.SUCCESS, new long[]{91, 1234}));
        assertThat(reader.templateIds().join()).containsExactlyInAnyOrder(91L, 1234L);
        when(sdk.templateIds()).thenReturn(new TemplateIDs(RetCode.WARNING_NO_IDS_ON_DEVICE, null));
        assertThat(reader.templateIds().join()).isEmpty();
    }

    @Test void exportsStableTemplatesAndReadsCompatibility() {
        initialize();
        when(sdk.template(123)).thenReturn(new Template(RetCode.SUCCESS,"TEST-ONLY"));
        assertThat(reader.exportTemplate(123).join()).isEqualTo("TEST-ONLY");verify(sdk,times(2)).template(123);
        when(sdk.template(123)).thenReturn(new Template(RetCode.SUCCESS,"ONE"),new Template(RetCode.SUCCESS,"TWO"));
        fails(reader.exportTemplate(123),SDK_ERROR);
        when(sdk.getParameter(ConfigParam.TEMPLATE_FORMAT)).thenReturn(new ParameterResult(RetCode.SUCCESS,"ICS"));
        when(sdk.information()).thenReturn(new DeviceInfo(RetCode.SUCCESS,"1.6.4","serial","iDBio Pro"));
        assertThat(reader.templateCompatibility().join()).contains("1.7.0","1.6.4","iDBio Pro","ICS");
        when(sdk.getParameter(ConfigParam.TEMPLATE_FORMAT)).thenReturn(new ParameterResult(RetCode.ERROR_UNAVAILABLE_FEATURE,""));
        fails(reader.templateCompatibility(),UNAVAILABLE);
        verify(sdk,never()).enroll(anyLong());verify(sdk,never()).saveTemplate(anyLong(),anyString());
    }

    @Test void disconnectReleasesNativeSessionAndAllowsExplicitReinitialization() {
        initialize();reader.disconnect().join();
        fails(reader.identify(),NOT_INITIALIZED);
        reader.initialize().join();
        verify(sdk,times(2)).initialize();verify(sdk).terminate();
    }

    @Test void enrollChecksOccupiedIdAndNeverCapturesOnFailedListing() {
        initialize();
        when(sdk.templateIds()).thenReturn(new TemplateIDs(RetCode.SUCCESS, new long[]{91}));
        fails(reader.enroll(91), ID_OCCUPIED);
        fails(reader.enroll(0), INVALID_ID);
        fails(reader.enroll(-1), INVALID_ID);
        when(sdk.templateIds()).thenReturn(new TemplateIDs(RetCode.ERROR_UNAVAILABLE_FEATURE, null));
        fails(reader.enroll(1234), UNAVAILABLE);
        verify(sdk, never()).enroll(anyLong());
    }

    @Test void enrollAndIdentifyReturnOnlyDeviceId() {
        initialize();
        when(sdk.templateIds()).thenReturn(new TemplateIDs(RetCode.WARNING_NO_IDS_ON_DEVICE, null));
        when(sdk.enroll(1234)).thenReturn(RetCode.SUCCESS);
        reader.enroll(1234).join();
        when(sdk.identify()).thenReturn(new IdentifyResult(RetCode.SUCCESS, 1234, 12000, 85));
        assertThat(reader.identify().join()).hasValue(1234);
        when(sdk.identify()).thenReturn(new IdentifyResult(RetCode.ERROR_NOT_IDENTIFIED, 0, 0, 0));
        assertThat(reader.identify().join()).isEmpty();
    }

    @Test void timedIdentificationIsStampedInNativeTaskBeforeFutureCompletion() {
        initialize();
        when(sdk.identify()).thenReturn(new IdentifyResult(RetCode.SUCCESS,1234,12000,85));
        var instant=java.time.Instant.parse("2030-06-10T22:30:00Z");
        var thread=new java.util.concurrent.atomic.AtomicReference<Thread>();
        var result=reader.identifyTimed(()->{thread.set(Thread.currentThread());return instant;}).join();
        assertThat(result.templateId()).hasValue(1234);assertThat(result.identifiedAt()).isEqualTo(instant);
        assertThat(thread.get()).isNotSameAs(Thread.currentThread());verify(sdk).identify();
        when(sdk.identify()).thenReturn(new IdentifyResult(RetCode.ERROR_NOT_IDENTIFIED,0,0,0));
        assertThat(reader.identifyTimed(()->instant).join().templateId()).isEmpty();
    }

    @Test void deletesOnlyExplicitlyRequestedIdAndMapsUnsupportedFeature() {
        fails(reader.deleteTemplate(1234), NOT_INITIALIZED);
        fails(reader.deleteTemplate(0), INVALID_ID);
        initialize();
        when(sdk.deleteTemplate(1234)).thenReturn(RetCode.SUCCESS);
        reader.deleteTemplate(1234).join();
        verify(sdk).deleteTemplate(1234);
        when(sdk.deleteTemplate(9876)).thenReturn(RetCode.ERROR_UNAVAILABLE_FEATURE);
        fails(reader.deleteTemplate(9876), UNAVAILABLE);
    }

    @ParameterizedTest
    @CsvSource({"ERROR_BUSY,BUSY", "ERROR_CAPTURE_TIMEOUT,TIMEOUT", "ERROR_COMM_USB,COMMUNICATION",
        "ERROR_NO_DEVICE,COMMUNICATION", "ERROR_IO_ON_HOST,COMMUNICATION", "ERROR_UNAVAILABLE_FEATURE,UNAVAILABLE",
        "ERROR_CAPTURE_CANCELED,CANCELED", "ERROR_NO_FINGER_DETECTED,CAPTURE", "ERROR_MERGING,CAPTURE", "ERROR_UNKNOWN,SDK_ERROR"})
    void mapsSdkFailures(String sdkCode, String reason) {
        initialize();
        when(sdk.identify()).thenReturn(new IdentifyResult(RetCode.valueOf(sdkCode), 0, 0, 0));
        fails(reader.identify(), BiometricException.Reason.valueOf(reason));
    }

    @Test void treatsUnexpectedWarningAsErrorRatherThanSuccess() {
        initialize();
        when(sdk.templateIds()).thenReturn(new TemplateIDs(RetCode.SUCCESS, new long[0]));
        when(sdk.enroll(1234)).thenReturn(RetCode.WARNING_OVERWRITING_TEMPLATE);
        fails(reader.enroll(1234), ID_OCCUPIED);
    }

    @Test void nativeLoadingFailureDoesNotEscapeFutureAndReleasesOwnership() {
        when(sdk.setSerialPort("COM5")).thenThrow(new UnsatisfiedLinkError("native unavailable"));
        fails(reader.initialize(), NATIVE_LIBRARY);
        verify(sdk, never()).terminate();
        reset(sdk);
        initialize();
    }

    @Test void refusesToAdoptExternalSession() {
        when(sdk.setSerialPort("COM5")).thenReturn(RetCode.SUCCESS);
        when(sdk.initialize()).thenReturn(RetCode.WARNING_ALREADY_INIT);
        fails(reader.initialize(), BUSY);
        reader.close();
        verify(sdk, never()).terminate();
    }

    @Test void preventsMultipleOwnersOfProcessGlobalSdk() {
        initialize();
        var otherSdk = mock(ControlIdSdk.class);
        try (var other = new ControlIdBiometricReader(otherSdk, "COM6")) {
            fails(other.initialize(), BUSY);
            verifyNoInteractions(otherSdk);
        }
    }

    @Test void captureRunsInBackgroundRejectsOverlapAndCanBeCanceled() throws Exception {
        initialize();
        var entered = new CountDownLatch(1);
        var canceled = new CountDownLatch(1);
        var caller = Thread.currentThread();
        when(sdk.identify()).thenAnswer(invocation -> {
            assertThat(Thread.currentThread()).isNotSameAs(caller);
            entered.countDown();
            assertThat(canceled.await(3, TimeUnit.SECONDS)).isTrue();
            return new IdentifyResult(RetCode.ERROR_CAPTURE_CANCELED, 0, 0, 0);
        });
        when(sdk.cancelCapture()).thenAnswer(invocation -> { canceled.countDown(); return RetCode.SUCCESS; });
        var identification = reader.identify();
        assertThat(entered.await(3, TimeUnit.SECONDS)).isTrue();
        fails(reader.information(), BUSY);
        fails(reader.enroll(1234), BUSY);
        reader.cancelCapture().get(3, TimeUnit.SECONDS);
        fails(identification, CANCELED);
        reader.cancelCapture().join(); // no-op without a capture
        verify(sdk, times(1)).cancelCapture();
    }

    @Test void closeCancelsCaptureAndTerminatesOnlyAfterItReturns() throws Exception {
        initialize();
        var entered = new CountDownLatch(1);
        var canceled = new CountDownLatch(1);
        var returned = new CountDownLatch(1);
        when(sdk.identify()).thenAnswer(invocation -> {
            entered.countDown();
            assertThat(canceled.await(3, TimeUnit.SECONDS)).isTrue();
            returned.countDown();
            return new IdentifyResult(RetCode.ERROR_CAPTURE_CANCELED, 0, 0, 0);
        });
        when(sdk.cancelCapture()).thenAnswer(invocation -> { canceled.countDown(); return RetCode.SUCCESS; });
        when(sdk.terminate()).thenAnswer(invocation -> {
            assertThat(returned.getCount()).isZero();
            return RetCode.SUCCESS;
        });
        var capture = reader.identify();
        assertThat(entered.await(3, TimeUnit.SECONDS)).isTrue();
        reader.closeAsync().get(3, TimeUnit.SECONDS);
        fails(capture, CANCELED);
        verify(sdk).terminate();
    }

    @Test void completionCallbackCanCloseWithoutDeadlock() throws Exception {
        initialize();
        when(sdk.templateIds()).thenReturn(new TemplateIDs(RetCode.WARNING_NO_IDS_ON_DEVICE, null));
        reader.templateIds().thenRun(reader::close).get(3, TimeUnit.SECONDS);
    }

    @Test void cancellationBeforeCaptureDoesNotInterruptMetadataOrStartEnrollment() throws Exception {
        initialize();
        var listing = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        when(sdk.templateIds()).thenAnswer(invocation -> {
            listing.countDown();
            assertThat(release.await(3, TimeUnit.SECONDS)).isTrue();
            return new TemplateIDs(RetCode.WARNING_NO_IDS_ON_DEVICE, null);
        });
        var enrollment = reader.enroll(1234);
        try {
            assertThat(listing.await(3, TimeUnit.SECONDS)).isTrue();
            reader.cancelCapture().get(3, TimeUnit.SECONDS);
            verify(sdk, never()).cancelCapture();
        } finally { release.countDown(); }
        fails(enrollment, CANCELED);
        verify(sdk, never()).enroll(anyLong());
    }

    @Test void slowNativeCancellationDoesNotBlockCloseRequestOrOverlapTermination() throws Exception {
        initialize();
        var capturing = new CountDownLatch(1);
        var cancelEntered = new CountDownLatch(1);
        var releaseCancel = new CountDownLatch(1);
        when(sdk.identify()).thenAnswer(invocation -> {
            capturing.countDown();
            assertThat(cancelEntered.await(3, TimeUnit.SECONDS)).isTrue();
            return new IdentifyResult(RetCode.ERROR_CAPTURE_CANCELED, 0, 0, 0);
        });
        when(sdk.cancelCapture()).thenAnswer(invocation -> {
            cancelEntered.countDown();
            assertThat(releaseCancel.await(3, TimeUnit.SECONDS)).isTrue();
            return RetCode.SUCCESS;
        });
        var identification = reader.identify();
        try {
            assertThat(capturing.await(3, TimeUnit.SECONDS)).isTrue();
            var cancel = reader.cancelCapture();
            assertThat(cancelEntered.await(3, TimeUnit.SECONDS)).isTrue();
            // A separate caller must obtain the future while native cancellation is still blocked.
            var close = CompletableFuture.supplyAsync(reader::closeAsync).get(1, TimeUnit.SECONDS);
            assertThat(close).isNotDone();
            verify(sdk, never()).terminate();
            releaseCancel.countDown();
            cancel.get(3, TimeUnit.SECONDS);
            close.get(3, TimeUnit.SECONDS);
        } finally { releaseCancel.countDown(); }
        fails(identification, CANCELED);
        verify(sdk).terminate();
    }

    @Test void enrollmentRestoresBuzzerBeforeOldAndNewIdentification() {
        initialize();
        clearInvocations(sdk);
        when(sdk.templateIds()).thenReturn(new TemplateIDs(RetCode.WARNING_NO_IDS_ON_DEVICE,null));
        when(sdk.enroll(1234)).thenReturn(RetCode.SUCCESS);
        when(sdk.identify()).thenReturn(new IdentifyResult(RetCode.SUCCESS,900001,12000,85),new IdentifyResult(RetCode.SUCCESS,1234,12000,85));

        reader.enroll(1234).join();
        assertThat(reader.identify().join()).hasValue(900001);
        assertThat(reader.identify().join()).hasValue(1234);

        verify(sdk).enroll(1234);
        var order=inOrder(sdk);
        order.verify(sdk).getBuzzer();order.verify(sdk).setBuzzer("1");order.verify(sdk).getBuzzer();
        order.verify(sdk).enroll(1234);order.verify(sdk).setBuzzer("0");order.verify(sdk).getBuzzer();
        order.verify(sdk,times(2)).identify();
        verify(sdk,never()).getParameter(any(ConfigParam.class));
    }

    @Test void failedRestoreBlocksIdentificationUntilConnectionRecovery(){
        initialize();clearInvocations(sdk);
        when(sdk.templateIds()).thenReturn(new TemplateIDs(RetCode.SUCCESS,new long[0]));
        when(sdk.enroll(1234)).thenReturn(RetCode.SUCCESS);
        when(sdk.setBuzzer("0")).thenReturn(RetCode.ERROR_COMM_USB);
        fails(reader.enroll(1234),COMMUNICATION);
        fails(reader.identify(),COMMUNICATION);verify(sdk,never()).identify();
        reader.disconnect().join();
        when(sdk.setBuzzer("0")).thenReturn(RetCode.SUCCESS);
        when(sdk.getBuzzer()).thenReturn(new ParameterResult(RetCode.SUCCESS,"0"));
        when(sdk.information()).thenReturn(new DeviceInfo(RetCode.SUCCESS,"test","test","mock"));
        reader.initialize().join();
        when(sdk.identify()).thenReturn(new IdentifyResult(RetCode.SUCCESS,900001,20000,90));
        assertThat(reader.identify().join()).hasValue(900001);
    }
    @Test void failedEnrollmentStillRestoresAndAlreadyEnabledBuzzerIsNeverWritten(){
        initialize();clearInvocations(sdk);
        when(sdk.templateIds()).thenReturn(new TemplateIDs(RetCode.SUCCESS,new long[0]));
        when(sdk.enroll(1234)).thenReturn(RetCode.ERROR_CAPTURE_CANCELED);
        fails(reader.enroll(1234),CANCELED);verify(sdk).setBuzzer("0");
        clearInvocations(sdk);
        when(sdk.getBuzzer()).thenReturn(new ParameterResult(RetCode.SUCCESS,"1"));
        when(sdk.enroll(1234)).thenReturn(RetCode.SUCCESS);
        reader.enroll(1234).join();verify(sdk,never()).setBuzzer(anyString());
    }

    @Test void enrollmentRestorationWaitsForNativeCancellationReturn() throws Exception {
        initialize();clearInvocations(sdk);
        when(sdk.templateIds()).thenReturn(new TemplateIDs(RetCode.SUCCESS,new long[0]));
        var captureEntered=new CountDownLatch(1);var cancelEntered=new CountDownLatch(1);var release=new CountDownLatch(1);
        when(sdk.enroll(1234)).thenAnswer(i->{captureEntered.countDown();assertThat(cancelEntered.await(3,TimeUnit.SECONDS)).isTrue();return RetCode.ERROR_CAPTURE_CANCELED;});
        when(sdk.cancelCapture()).thenAnswer(i->{cancelEntered.countDown();assertThat(release.await(3,TimeUnit.SECONDS)).isTrue();return RetCode.SUCCESS;});
        var enrollment=reader.enroll(1234);
        try {
            assertThat(captureEntered.await(3,TimeUnit.SECONDS)).isTrue();var cancel=reader.cancelCapture();
            assertThat(cancelEntered.await(3,TimeUnit.SECONDS)).isTrue();
            assertThat(enrollment).isNotDone();verify(sdk,never()).setBuzzer("0");
            release.countDown();cancel.get(3,TimeUnit.SECONDS);fails(enrollment,CANCELED);verify(sdk).setBuzzer("0");
        }finally{release.countDown();}
    }

    @Test void restoresOriginalEnabledValueOnlyIfDeviceChangedIt(){
        initialize();clearInvocations(sdk);
        when(sdk.templateIds()).thenReturn(new TemplateIDs(RetCode.SUCCESS,new long[0]));
        when(sdk.getBuzzer()).thenReturn(new ParameterResult(RetCode.SUCCESS,"1"),new ParameterResult(RetCode.SUCCESS,"0"),new ParameterResult(RetCode.SUCCESS,"1"));
        when(sdk.enroll(1234)).thenReturn(RetCode.SUCCESS);
        reader.enroll(1234).join();
        var order=inOrder(sdk);order.verify(sdk).enroll(1234);order.verify(sdk).setBuzzer("1");
        verify(sdk,never()).setBuzzer("0");
    }
}
