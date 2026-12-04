// Test double only. No device I/O, serial access or vendor binary is used.
#define CIDBIOLIB_EXPORTS
#include "cidbiolib.h"
#include <cstdlib>
#include <cstring>
#include <cstdio>
#include <set>
#include <string>
#include <atomic>
#include <thread>
#include <chrono>
static std::atomic<bool> capturing{false};
static std::atomic<int> overlap{0};
static void checkConcurrency(){if(capturing.load())overlap++;}
static std::set<void*> live;
static int allocated=0,freed=0,captures=0,matches=0,byId=0,identifies=0,templates=0;
static int images=0,checks=0,extracts=0,merges=0,verifies=0;
static std::string scenario(){const char* v=std::getenv("IDBIO_MOCK_CASE");return v?v:"success";}
static void* buffer(size_t size){void* p=std::malloc(size);if(p){live.insert(p);allocated++;}return p;}
static char* text(const char* value){auto p=static_cast<char*>(buffer(std::strlen(value)+1));if(p)std::strcpy(p,value);return p;}
static int release(void* p) {
    if(!p)return 0;if(!live.erase(p))return -4;std::free(p);freed++;return scenario()=="free_error" || (scenario()=="capture_free_error" && captures>0)?-8:0;
}
extern "C" {
int32_t CIDBIO_SetSerialCommPort(const char*const port){checkConcurrency();return port && std::strcmp(port,"COM_TEST")==0?0:-4;}
int32_t CIDBIO_Init(){checkConcurrency();return scenario()=="init_error"?-2:0;}
int32_t CIDBIO_Terminate(){
    std::printf("MOCK allocated=%d freed=%d outstanding=%zu captures=%d matches=%d byId=%d identifies=%d templates=%d overlap=%d images=%d checks=%d extracts=%d merges=%d verifies=%d\n",allocated,freed,live.size(),captures,matches,byId,identifies,templates,overlap.load(),images,checks,extracts,merges,verifies);
    return !live.empty() || scenario()=="terminate_error"?-8:0;
}
int32_t CIDBIO_GetDeviceInfo(char**const version,char**const serial,char**const model){
    checkConcurrency();*version=text("MOCK_FW");*serial=text("MOCK_SERIAL");*model=text("MOCK_READER");return scenario()=="info_error"?-7:0;
}
int32_t CIDBIO_GetParameter(int32_t parameter,char**const value){checkConcurrency();*value=text(parameter==5?"ICS":"0");return scenario()=="parameter_error"?-7:0;}
int32_t CIDBIO_GetTemplateIDs(int64_t**const ids,uint32_t*const len){
    checkConcurrency();*len=2;*ids=static_cast<int64_t*>(buffer(2*sizeof(int64_t)));(*ids)[0]=900001;(*ids)[1]=900002;return scenario()=="ids_error"?-8:0;
}
int32_t CIDBIO_GetTemplate(const int64_t id,char**const value){
    checkConcurrency();templates++;*value=text(id==900001?"MOCK_SECRET_REFERENCE":"MOCK_SECRET_SECOND");return scenario()=="template_error"?-14:0;
}
int32_t CIDBIO_CaptureImageAndTemplate(char**const t,byte**const image,uint32_t*const width,uint32_t*const height,int32_t*const quality){
    checkConcurrency();capturing=true;std::this_thread::sleep_for(std::chrono::milliseconds(10));capturing=false;captures++;*t=text(scenario()=="empty"?"":(scenario()=="advanced_match" && captures%5==0?"MOCK_SECRET_NEGATIVE":"MOCK_SECRET_CAPTURE"));*image=static_cast<byte*>(buffer(16));*width=4;*height=4;for(int i=0;i<16;i++)(*image)[i]=static_cast<byte>(i*17);*quality=42;
    if(scenario()=="communication")return -7;if(scenario()=="second_timeout" && captures==2)return -6;if(scenario()=="timeout")return -6;if(scenario()=="cancel")return -20;if(scenario()=="capture_error")return -5;if(scenario()=="unknown")return -1234;return 0;
}
int32_t CIDBIO_MatchTemplates(const char*const first,const char*const second,int32_t*const score){checkConcurrency();matches++;if(scenario()=="negative_reject" || scenario()=="merge_precondition"){*score=0;return -11;}
    if(scenario()=="advanced_match" || scenario()=="extract_variation" || scenario()=="matrix_unexpected") {bool negative=(std::strstr(first,"NEGATIVE")!=nullptr)!=(std::strstr(second,"NEGATIVE")!=nullptr);*score=negative?0:16000;return negative?-11:0;}*score=std::strcmp(first,second)==0?20000:0;return *score?0:-11;}
int32_t CIDBIO_MatchTemplateByID(const int64_t id,const char*const value,int32_t*const score){checkConcurrency();byId++;
    if(scenario()=="matrix_reject") {bool same=std::strcmp(value,id==900001?"MOCK_SECRET_REFERENCE":"MOCK_SECRET_SECOND")==0;*score=same?20000:0;return same?0:-11;}
    *score=12345;return 0;}
int32_t CIDBIO_CaptureAndIdentify(int64_t*const id,int32_t*const score,int32_t*const quality){checkConcurrency();capturing=true;std::this_thread::sleep_for(std::chrono::milliseconds(10));capturing=false;identifies++;*id=900001;*score=14000;*quality=60;
    if(scenario()=="mixed_identify" && identifies==2){*id=900002;*score=16000;*quality=80;}
    if(scenario()=="mixed_identify" && identifies==3){*id=0;*score=0;*quality=0;return -18;}
    return scenario()=="not_identified"?-18:0;}

int32_t CIDBIO_CaptureAndMatch(const int64_t id,int32_t*const score,int32_t*const quality){
    checkConcurrency();verifies++;*score=15000;*quality=70;if(id!=900001)return -14;
    if(scenario()=="verify_reject" || scenario()=="verify_not_identified"){*score=0;*quality=0;return scenario()=="verify_reject"?-11:-18;}
    if(scenario()=="verify_timeout")return -6;if(scenario()=="verify_communication")return -7;return 0;
}
int32_t CIDBIO_CheckFingerprint(byte**const image,uint32_t*const width,uint32_t*const height){
    checkConcurrency();checks++;*width=4;*height=4;*image=nullptr;
    bool occupied=scenario()=="sensor_present" || (scenario()=="sensor_sequence" && checks%2==1) || (scenario()=="preflight_busy_once" && checks==1);
    if(scenario()=="sensor_communication" || occupied){*image=static_cast<byte*>(buffer(16));std::memset(*image,127,16);}
    if(scenario()=="sensor_communication")return -7;if(scenario()=="sensor_missing_image")return 0;return occupied?0:-21;
}
int32_t CIDBIO_CaptureImage(byte**const image,uint32_t*const width,uint32_t*const height){
    checkConcurrency();images++;*width=4;*height=4;*image=static_cast<byte*>(buffer(16));for(int i=0;i<16;i++)(*image)[i]=static_cast<byte>(i*17);
    if(scenario()=="image_oversize"){*width=5000;*height=5000;}if(scenario()=="image_timeout")return -6;return 0;
}
int32_t CIDBIO_ExtractTemplateFromImage(uint32_t width,uint32_t height,const byte*const image,char**const output,int32_t*const quality){
    checkConcurrency();extracts++;if(!width || !height || !image)return -4;
    std::string value="MOCK_SECRET_EXTRACT_"+std::to_string(extracts);*output=text(value.c_str());*quality=60+extracts;
    if(scenario()=="extract_mutation")const_cast<byte*>(image)[0]^=255;
    return scenario()=="extract_error"?-5:0;
}
int32_t CIDBIO_MergeTemplates(const char*const a,const char*const b,const char*const c,char**const output){
    checkConcurrency();merges++;if(!a || !b || !c)return -3;*output=text(scenario()=="merge_empty"?"":"MOCK_SECRET_MERGED");return scenario()=="merge_error"?-10:0;
}
int32_t CIDBIO_FreeString(char*const p){return release(p);}
int32_t CIDBIO_FreeByteArray(byte*const p){return release(p);}
int32_t CIDBIO_FreeIDArray(int64_t*const p){return release(p);}
}
