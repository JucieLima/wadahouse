package br.com.wadahouse.service.biometric.controlid;

import CIDBio.CIDBio;
import CIDBio.ParameterResult;
import CIDBio.ConfigParam;
import CIDBio.DeviceInfo;
import CIDBio.IdentifyResult;
import CIDBio.RetCode;
import CIDBio.TemplateIDs;
import CIDBio.Template;
import CIDBio.MatchResult;

/** Instantiation does not load native code. The vendor loads cidbio via JNA on the first SDK call. */
final class NativeControlIdSdk implements ControlIdSdk {
    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(NativeControlIdSdk.class);
    private final CIDBio device;
    NativeControlIdSdk() { this(new CIDBio()); }
    NativeControlIdSdk(CIDBio device) { this.device = java.util.Objects.requireNonNull(device); }
    @Override public RetCode setSerialPort(String port) { return CIDBio.SetSerialCommPort(port); }
    @Override public RetCode initialize() { return CIDBio.Init(); }
    @Override public RetCode terminate() { return CIDBio.Terminate(); }
    @Override public DeviceInfo information() { return device.GetDeviceInfo(); }
    @Override public TemplateIDs templateIds() { return device.GetTemplateIDs(); }
    @Override public RetCode enroll(long id) { return device.CaptureAndEnroll(id); }
    @Override public RetCode deleteTemplate(long id) { return device.DeleteTemplate(id); }
    @Override public IdentifyResult identify() { return device.CaptureAndIdentify(); }
    @Override public Template template(long id){return device.GetTemplate(id);}
    @Override public MatchResult matchTemplates(String first,String second){return device.MatchTemplates(first,second);}
    @Override public Template captureTemplate(){
        var capture = device.CaptureImageAndTemplate();
        if(capture == null) throw new IllegalStateException("Captura sem retorno do SDK. Confira a comunicação antes de repetir.");
        var outer = capture.getRetCode();
        var inner = capture.getTemplate();
        var innerCode = inner == null ? null : inner.getRetCode();
        if(outer != innerCode)
            log.warn("CaptureImageAndTemplate: divergência de retorno externo={} interno={}; prevalece o externo. Nenhum conteúdo biométrico foi registrado.",outer,innerCode);
        boolean usable = outer == RetCode.SUCCESS && inner != null
            && inner.getTemplate() != null && !inner.getTemplate().isBlank();
        // Never expose native output buffers as a usable sample after failure, even if the
        // vendor's nested Template incorrectly says SUCCESS. No quality threshold is applied.
        try{return new Template(outer, usable ? inner.getTemplate() : "", usable ? inner.getQuality() : -1);}
        finally{if(capture.getImageBuffer()!=null)java.util.Arrays.fill(capture.getImageBuffer(),(byte)0);}
    }
    @Override public RetCode saveTemplate(long id,String template){return device.SaveTemplate(id,template);}
    @Override public RetCode checkFingerprint(){
        var image=device.CheckFingerprint();
        try{return image==null?null:image.getRetCode();}
        finally{if(image!=null && image.getImageBuffer()!=null)java.util.Arrays.fill(image.getImageBuffer(),(byte)0);}
    }
    @Override public Template mergeTemplates(String a,String b,String c){return device.MergeTemplates(a,b,c);}
    @Override public MatchResult matchTemplateById(long id,String template){return device.MatchTemplateByID(id,template);}
    @Override public ParameterResult getBuzzer(){return device.GetParameter(ConfigParam.BUZZER_ON);}
    @Override public ParameterResult getParameter(ConfigParam parameter){return device.GetParameter(parameter);}
    @Override public RetCode setBuzzer(String value){return device.SetParameter(ConfigParam.BUZZER_ON,value);}
    @Override public RetCode cancelCapture() { return device.CancelCapture(); }
}
