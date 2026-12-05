package br.com.wadahouse.service.biometric.controlid;

import CIDBio.ConfigParam;
import CIDBio.DeviceInfo;
import CIDBio.IdentifyResult;
import CIDBio.ParameterResult;
import CIDBio.RetCode;
import CIDBio.TemplateIDs;

/** Small injectable boundary around the vendor's static and instance API. */
interface ControlIdSdk {
    RetCode setSerialPort(String port);
    RetCode initialize();
    RetCode terminate();
    DeviceInfo information();
    TemplateIDs templateIds();
    RetCode enroll(long id);
    RetCode deleteTemplate(long id);
    IdentifyResult identify();
    default CIDBio.Template template(long id){return new CIDBio.Template(RetCode.ERROR_UNAVAILABLE_FEATURE,"");}
    default CIDBio.MatchResult matchTemplates(String first,String second){return new CIDBio.MatchResult(RetCode.ERROR_UNAVAILABLE_FEATURE,0);}
    default CIDBio.Template captureTemplate(){return new CIDBio.Template(RetCode.ERROR_UNAVAILABLE_FEATURE,"");}
    default RetCode saveTemplate(long id,String template){return RetCode.ERROR_UNAVAILABLE_FEATURE;}
    default RetCode checkFingerprint(){return RetCode.ERROR_UNAVAILABLE_FEATURE;}
    default CIDBio.Template mergeTemplates(String a,String b,String c){return new CIDBio.Template(RetCode.ERROR_UNAVAILABLE_FEATURE,"");}
    default CIDBio.MatchResult matchTemplateById(long id,String template){return new CIDBio.MatchResult(RetCode.ERROR_UNAVAILABLE_FEATURE,0);}
    RetCode cancelCapture();
    default ParameterResult getBuzzer(){return new ParameterResult(RetCode.ERROR_UNAVAILABLE_FEATURE,"");}
    default ParameterResult getParameter(ConfigParam parameter){return new ParameterResult(RetCode.ERROR_UNAVAILABLE_FEATURE,"");}
    default RetCode setBuzzer(String value){return RetCode.ERROR_UNAVAILABLE_FEATURE;}
}
