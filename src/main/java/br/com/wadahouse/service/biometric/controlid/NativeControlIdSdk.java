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
    private final CIDBio device = new CIDBio();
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
    @Override public Template captureTemplate(){return device.CaptureImageAndTemplate().getTemplate();}
    @Override public RetCode saveTemplate(long id,String template){return device.SaveTemplate(id,template);}
    @Override public MatchResult matchTemplateById(long id,String template){return device.MatchTemplateByID(id,template);}
    @Override public ParameterResult getBuzzer(){return device.GetParameter(ConfigParam.BUZZER_ON);}
    @Override public ParameterResult getParameter(ConfigParam parameter){return device.GetParameter(parameter);}
    @Override public RetCode setBuzzer(String value){return device.SetParameter(ConfigParam.BUZZER_ON,value);}
    @Override public RetCode cancelCapture() { return device.CancelCapture(); }
}
