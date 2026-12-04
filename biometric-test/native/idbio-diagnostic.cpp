// Windows x64, read-only diagnostic. Vendor headers are consumed unchanged.
#define WIN32_LEAN_AND_MEAN
#define NOMINMAX
#include <windows.h>
#include <bcrypt.h>
#include "cidbiolib.h"
#include <algorithm>
#include <cstdint>
#include <filesystem>
#include <fstream>
#include <iomanip>
#include <iostream>
#include <map>
#include <set>
#include <sstream>
#include <stdexcept>
#include <string>
#include <vector>
#pragma comment(lib,"bcrypt.lib")
namespace fs=std::filesystem;

static std::string utf8(const std::wstring& value) {
    if(value.empty())return {};
    int n=WideCharToMultiByte(CP_UTF8,0,value.data(),static_cast<int>(value.size()),nullptr,0,nullptr,nullptr);
    std::string s(n,'\0');WideCharToMultiByte(CP_UTF8,0,value.data(),static_cast<int>(value.size()),s.data(),n,nullptr,nullptr);return s;
}
static std::string hashBytes(const unsigned char* data,size_t size) {
    BCRYPT_ALG_HANDLE alg=nullptr;BCRYPT_HASH_HANDLE hash=nullptr;
    if(BCryptOpenAlgorithmProvider(&alg,BCRYPT_SHA256_ALGORITHM,nullptr,0)<0)throw std::runtime_error("SHA-256 indisponível.");
    std::vector<unsigned char> result(32);
    NTSTATUS status=BCryptCreateHash(alg,&hash,nullptr,0,nullptr,0,0);
    if(status>=0)status=BCryptHashData(hash,const_cast<PUCHAR>(data),static_cast<ULONG>(size),0);
    if(status>=0)status=BCryptFinishHash(hash,result.data(),32,0);
    if(hash)BCryptDestroyHash(hash);BCryptCloseAlgorithmProvider(alg,0);
    if(status<0)throw std::runtime_error("Falha ao calcular SHA-256.");
    std::ostringstream out;out<<std::hex<<std::setfill('0');for(auto b:result)out<<std::setw(2)<<static_cast<int>(b);return out.str();
}
static std::vector<unsigned char> fileBytes(const fs::path& path) {
    std::ifstream file(path,std::ios::binary);if(!file)throw std::runtime_error("Arquivo selecionado não pode ser lido.");
    return {std::istreambuf_iterator<char>(file),std::istreambuf_iterator<char>()};
}
static std::string fileHash(const fs::path& path) {auto bytes=fileBytes(path);return hashBytes(bytes.data(),bytes.size());}
static std::string templateHash(const std::string& value) {return hashBytes(reinterpret_cast<const unsigned char*>(value.data()),value.size());}
static const char* symbol(int32_t code) {
    static const char* errors[]={"ERROR_UNKNOWN","ERROR_NO_DEVICE","ERROR_NULL_ARGUMENT","ERROR_INVALID_ARGUMENT","ERROR_CAPTURE","ERROR_CAPTURE_TIMEOUT","ERROR_COMM_USB","ERROR_IO_ON_HOST","ERROR_TEMPLATE_ALREADY_ENROLLED","ERROR_MERGING","ERROR_MATCHING","ERROR_INVALID_FW_FILE","ERROR_NO_SPACE_LEFT_ON_DEVICE","ERROR_NO_TEMPLATE_WITH_ID","ERROR_INVALID_ERRNO","ERROR_UNAVAILABLE_FEATURE","ERROR_PREVIOUS_FW_VERSION","ERROR_NOT_IDENTIFIED","ERROR_BUSY","ERROR_CAPTURE_CANCELED","ERROR_NO_FINGER_DETECTED","ERROR_INVALID_TEMPLATE"};
    if(code==0)return "SUCCESS";if(code==1)return "WARNING_ALREADY_INIT";if(code==2)return "WARNING_NO_IDS_ON_DEVICE";if(code==3)return "WARNING_OVERWRITING_TEMPLATE";
    if(code<=-1 && code>=-22)return errors[-code-1];return "CODIGO_NAO_MAPEADO";
}
static void result(const char* operation,int32_t code) {std::cout<<operation<<": código="<<code<<" símbolo="<<symbol(code)<<"\n";}
static void timestamp() {
    SYSTEMTIME now;GetSystemTime(&now);
    std::cout<<"UTC="<<now.wYear<<'-'<<now.wMonth<<'-'<<now.wDay<<'T'<<now.wHour<<':'<<now.wMinute<<':'<<now.wSecond<<'.'<<now.wMilliseconds<<"Z ";
}
struct Api {
    HMODULE module=nullptr;bool freeFailed=false;
#define FN(name) decltype(&CIDBIO_##name) name=nullptr;
    FN(SetSerialCommPort) FN(Init) FN(Terminate) FN(GetDeviceInfo) FN(GetParameter)
    FN(GetTemplateIDs) FN(GetTemplate) FN(CaptureImageAndTemplate) FN(MatchTemplates)
    FN(MatchTemplateByID) FN(CaptureAndIdentify) FN(FreeString) FN(FreeByteArray) FN(FreeIDArray)
#undef FN
    ~Api(){if(module)FreeLibrary(module);}
    template<class T> void resolve(T& pointer,const char* name) {
        pointer=reinterpret_cast<T>(GetProcAddress(module,name));
        if(!pointer)throw std::runtime_error(std::string("Export obrigatório ausente: ")+name);
    }
    void load(const fs::path& path,const std::string& expectedHash) {
        if(!path.is_absolute())throw std::runtime_error("Informe caminho absoluto da DLL.");
        auto bytes=fileBytes(path);
        if(bytes.size()<sizeof(IMAGE_DOS_HEADER))throw std::runtime_error("PE inválido.");
        IMAGE_DOS_HEADER dos{};memcpy(&dos,bytes.data(),sizeof dos);
        if(dos.e_magic!=IMAGE_DOS_SIGNATURE || dos.e_lfanew<0 || static_cast<size_t>(dos.e_lfanew)+6>bytes.size())throw std::runtime_error("PE inválido.");
        DWORD signature=0;WORD machine=0;memcpy(&signature,bytes.data()+dos.e_lfanew,4);memcpy(&machine,bytes.data()+dos.e_lfanew+4,2);
        if(signature!=IMAGE_NT_SIGNATURE || machine!=IMAGE_FILE_MACHINE_AMD64)throw std::runtime_error("DLL precisa ser AMD64.");
        if(hashBytes(bytes.data(),bytes.size())!=expectedHash)throw std::runtime_error("SHA-256 diverge da seleção. Nenhum módulo carregado.");
        module=LoadLibraryExW(path.c_str(),nullptr,LOAD_LIBRARY_SEARCH_DLL_LOAD_DIR|LOAD_LIBRARY_SEARCH_SYSTEM32);
        if(!module)throw std::runtime_error("Não foi possível carregar a DLL absoluta. Não haverá fallback.");
        std::wstring observed(32768,L'\0');DWORD n=GetModuleFileNameW(module,observed.data(),static_cast<DWORD>(observed.size()));
        if(!n || n>=observed.size())throw std::runtime_error("Caminho do módulo não confirmado.");observed.resize(n);
        auto actual=fs::canonical(observed);
        if(_wcsicmp(actual.c_str(),fs::canonical(path).c_str())!=0 || fileHash(actual)!=expectedHash)throw std::runtime_error("Módulo observado diverge da seleção.");
        std::cout<<"DLL OBSERVADA="<<utf8(actual.wstring())<<" SHA-256="<<fileHash(actual)<<"\n";
#define GET(name) resolve(name,"CIDBIO_" #name);
        GET(SetSerialCommPort) GET(Init) GET(Terminate) GET(GetDeviceInfo) GET(GetParameter)
        GET(GetTemplateIDs) GET(GetTemplate) GET(CaptureImageAndTemplate) GET(MatchTemplates)
        GET(MatchTemplateByID) GET(CaptureAndIdentify) GET(FreeString) GET(FreeByteArray) GET(FreeIDArray)
#undef GET
    }
};
// Every buffer returned by the C API is released even on native error or C++ exception.
struct NativeString {
    Api& api;char* value=nullptr;
    explicit NativeString(Api& a):api(a){}
    ~NativeString(){if(value){auto c=api.FreeString(value);if(c!=0){result("FreeString",c);api.freeFailed=true;}}}
    std::string copy()const{return value?std::string(value):std::string();}
    NativeString(const NativeString&)=delete;
};
struct NativeImage {
    Api& api;byte* value=nullptr;
    explicit NativeImage(Api& a):api(a){}
    ~NativeImage(){if(value){auto c=api.FreeByteArray(value);if(c!=0){result("FreeByteArray",c);api.freeFailed=true;}}}
    NativeImage(const NativeImage&)=delete;
};
struct NativeIds {
    Api& api;int64_t* value=nullptr;
    explicit NativeIds(Api& a):api(a){}
    ~NativeIds(){if(value){auto c=api.FreeIDArray(value);if(c!=0){result("FreeIDArray",c);api.freeFailed=true;}}}
    NativeIds(const NativeIds&)=delete;
};
static std::string readTemplate(Api& api,int64_t id) {
    NativeString buffer(api);int32_t code=api.GetTemplate(id,&buffer.value);result("GetTemplate",code);
    if(code!=0 || !buffer.value || !*buffer.value){std::cout<<"Template indisponível; comparações dependentes não executadas.\n";return {};}
    return buffer.copy();
}
static std::string capture(Api& api,const std::string& finger,int64_t expected) {
    NativeString text(api);NativeImage image(api);uint32_t width=0,height=0;int32_t quality=0;
    auto code=api.CaptureImageAndTemplate(&text.value,&image.value,&width,&height,&quality);result("CaptureImageAndTemplate",code);
    std::cout<<"dedo DECLARADO="<<finger<<" ID esperado="<<expected<<"\n";
    if(code!=0 || !text.value || !*text.value){std::cout<<"Captura sem amostra utilizável; comparações dependentes não executadas. Qualidade não utilizada.\n";return {};}
    auto value=text.copy();std::cout<<"qualidade="<<quality<<" caracteres="<<value.size()<<" SHA-256="<<templateHash(value)<<"\n";return value;
}
static void match(Api& api,const std::string& first,const std::string& second,const char* label) {
    int32_t score=0;auto code=api.MatchTemplates(first.c_str(),second.c_str(),&score);
    result("MatchTemplates",code);std::cout<<"comparação="<<label<<" score="<<score<<"\n";
}
static void matchId(Api& api,int64_t id,const std::string& value) {
    int32_t score=0;auto code=api.MatchTemplateByID(id,value.c_str(),&score);
    result("MatchTemplateByID",code);std::cout<<"ID referência="<<id<<" score="<<score<<"\n";
}
static bool ready(const std::string& finger,int64_t expected) {
    std::cout<<"Retire o dedo do sensor. Prepare o dedo DECLARADO '"<<finger<<"'. ID esperado="<<expected<<" (referência da sessão).\n"
        <<"Com o sensor livre, pressione Enter para armar; SAIR cancela esta operação. Só apresente o dedo após a próxima orientação.\n";
    std::string line;if(!std::getline(std::cin,line) || !line.empty()){std::cout<<"Captura cancelada antes de acionar o leitor.\n";return false;}
    std::cout<<"APRESENTE AGORA '"<<finger<<"'. Aguarde retorno ou timeout natural. Não pressione Enter durante a captura.\n"<<std::flush;return true;
}
static int64_t positiveId(const std::string& value) {
    try {
        size_t end=0;auto id=std::stoll(value,&end);if(end!=value.size() || id<=0)throw std::invalid_argument("id");return id;
    }catch(const std::exception&){throw std::runtime_error("Informe ID numérico positivo válido e autorizado.");}
}
static void inventory(Api& api,const std::set<int64_t>& allowed) {
    NativeIds ids(api);uint32_t count=0;auto code=api.GetTemplateIDs(&ids.value,&count);result("GetTemplateIDs",code);
    if(code!=0)return;
    if(count>1000000 || (count && !ids.value))throw std::runtime_error("Inventário inválido. Não será dereferenciado.");
    for(uint32_t i=0;i<count;i++) {
        int64_t id=ids.value[i];std::cout<<"ID existente="<<id<<" consulta autorizada="<<(allowed.count(id)?"sim":"não")<<"\n";
        if(allowed.count(id)) {auto t=readTemplate(api,id);if(!t.empty())std::cout<<"ID="<<id<<" caracteres="<<t.size()<<" SHA-256="<<templateHash(t)<<"\n";}
    }
}
static void experiment(Api& api,const std::set<int64_t>& allowed) {
    std::cout<<"Comandos: CONTEXTO <ID esperado> <dedo declarado>, INVENTARIO, AUTOCOMPARAR, COMPARAR, IDENTIFICAR, TESTAR_CAPTURA, TESTAR_DISTINTOS, SAIR.\n";
    int64_t expected=0;std::string finger,line;
    while(std::getline(std::cin,line)) {
        if(line=="SAIR")break;
        try {
            if(line.rfind("CONTEXTO ",0)==0) {
                std::istringstream parts(line.substr(9));std::string id,label;parts>>id;std::getline(parts,label);label.erase(0,label.find_first_not_of(' '));
                auto next=positiveId(id);if(!allowed.count(next) || label.empty())throw std::runtime_error("Informe ID autorizado e dedo declarado.");
                expected=next;finger=label;std::cout<<"Contexto: dedo DECLARADO="<<finger<<" ID esperado="<<expected<<". O programa não verifica o dedo efetivamente apresentado.\n";continue;
            }
            if(line=="INVENTARIO"){inventory(api,allowed);continue;}
            if(line!="AUTOCOMPARAR" && line!="COMPARAR" && line!="IDENTIFICAR" && line!="TESTAR_CAPTURA" && line!="TESTAR_DISTINTOS")throw std::runtime_error("Comando inválido. Use os nomes exibidos ou SAIR.");
            if(!expected)throw std::runtime_error("Defina CONTEXTO com ID autorizado e dedo antes do teste.");
            timestamp();std::cout<<"operação="<<line<<" dedo DECLARADO="<<finger<<" ID esperado="<<expected<<"\n";
            if(line=="AUTOCOMPARAR") {
                auto t=readTemplate(api,expected);if(!t.empty()){match(api,t,t,"extraído versus ele mesmo");matchId(api,expected,t);}
            }else if(line=="COMPARAR") {
                auto t=readTemplate(api,expected);
                if(!t.empty() && ready(finger,expected)){auto sample=capture(api,finger,expected);if(!sample.empty()){match(api,sample,t,"captura versus extraído");matchId(api,expected,sample);}}
            }else if(line=="IDENTIFICAR") {
                if(ready(finger,expected)) {
                    int64_t id=0;int32_t score=0,quality=0;auto code=api.CaptureAndIdentify(&id,&score,&quality);result("CaptureAndIdentify",code);
                    std::cout<<"ID="<<id<<" score="<<score<<" qualidade="<<quality<<" correspondeIDEsperado="<<(code==0 && id==expected?"sim":"não")<<" dedo DECLARADO="<<finger<<" ID esperado="<<expected<<"\n";
                }
            }else if(ready(finger,expected)) {
                auto first=capture(api,finger,expected);
                if(!first.empty()) {
                    bool negative=line=="TESTAR_DISTINTOS";std::string secondFinger=finger;
                    if(negative){std::cout<<"Retire o primeiro dedo. Informe o nome de OUTRO dedo (SAIR cancela):\n";if(!std::getline(std::cin,secondFinger))secondFinger.clear();}
                    if(!secondFinger.empty() && secondFinger!="SAIR" && ready(secondFinger,expected)) {
                        auto second=capture(api,secondFinger,expected);if(!second.empty())match(api,first,second,negative?"dedos DECLARADOS distintos; esperado não corresponder":"mesmo dedo DECLARADO; esperado corresponder");
                    }else std::cout<<"Segunda captura cancelada.\n";
                }
            }
            std::cout<<"Operação "<<line<<" encerrada. Retire o dedo. Amostras não persistidas; o resultado não comprova qual dedo foi apresentado.\n";
        }catch(const std::exception& e){std::cout<<"Operação não concluída: "<<e.what()<<"\n";}
        if(api.freeFailed)throw std::runtime_error("Liberação nativa falhou. Experimento interrompido sem recuperação automática.");
    }
}
int wmain(int argc,wchar_t** argv) {
    SetConsoleOutputCP(CP_UTF8);SetConsoleCP(CP_UTF8);static_assert(sizeof(void*)==8,"Use compilador x64");
    Api api;bool initialized=false;int exitCode=0;
    try {
        std::map<std::wstring,std::wstring> options;
        if(argc==2 && std::wstring(argv[1])==L"--help") {
            std::cout<<"Use --dll <caminho absoluto> --variant <EXTERNAL_WIN64|EXTERNAL_WIN32_X64|EMBEDDED_X64> --sha256 <hash> --port <COM>. Somente leitura; não há recuperação automática.\n";return 0;
        }
        if(argc!=9)throw std::runtime_error("Argumentos incompletos. Execute --help; nenhuma DLL será carregada.");
        for(int i=1;i<argc;i+=2)if(!options.emplace(argv[i],argv[i+1]).second)throw std::runtime_error("Argumento duplicado.");
        for(auto key:{L"--dll",L"--variant",L"--sha256",L"--port"})if(!options.count(key))throw std::runtime_error("Argumento obrigatório ausente.");
        std::map<std::string,std::string> expectedHashes={
            {"EXTERNAL_WIN64","e9ddfff1f7476fe4039f08ec501bc22f8d0b0d8fbb4357a5a23dbef67a336702"},
            {"EXTERNAL_WIN32_X64","c3aa94c0552eaac441f4f815849f3f87e8de29ae7469562019abf64834b53f60"},
            {"EMBEDDED_X64","76b4e5d43b69e5da3b7cfffc9ff3c575fc288f761fd00fe3abc89f1cd0333a5f"}};
        auto variant=utf8(options.at(L"--variant"));auto hash=utf8(options.at(L"--sha256"));
#ifdef IDBIO_TESTING
        if(variant=="TEST_DOUBLE")expectedHashes[variant]=hash;
#endif
        if(!expectedHashes.count(variant) || expectedHashes.at(variant)!=hash)throw std::runtime_error("Variante/hash não correspondem à auditoria. Experimento bloqueado.");
        auto port=utf8(options.at(L"--port"));if(port.empty() || port.find_first_not_of("ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789_")!=std::string::npos)throw std::runtime_error("Porta inválida.");
        fs::path selected=options.at(L"--dll");
        std::cout<<"PID="<<GetCurrentProcessId()<<" arquitetura=AMD64 diretório="<<utf8(fs::current_path().wstring())<<"\nVariante ESPERADA="<<variant<<" DLL="<<utf8(selected.wstring())<<" SHA-256="<<hash<<"\n";
        api.load(selected,hash);std::cout<<"Variante OBSERVADA confirmada="<<variant<<". Sem Java, JNA ou SQLite.\n";
        std::cout<<"Informe IDs cuja consulta de templates está autorizada, separados por vírgula (Enter: nenhum):\n";
        std::string authorization;if(!std::getline(std::cin,authorization))return 0;
        std::set<int64_t> allowed;std::istringstream ids(authorization);std::string id;
        while(std::getline(ids,id,',')) {id.erase(0,id.find_first_not_of(' '));id.erase(id.find_last_not_of(' ')+1);allowed.insert(positiveId(id));}
        auto code=api.SetSerialCommPort(port.c_str());result("SetSerialCommPort",code);if(code!=0)throw std::runtime_error("Porta não configurada.");
        code=api.Init();result("Init",code);if(code!=0)throw std::runtime_error("Inicialização não confirmada. Sessão não adotada nem encerrada.");initialized=true;
        {
            NativeString version(api),serial(api),model(api);code=api.GetDeviceInfo(&version.value,&serial.value,&model.value);result("GetDeviceInfo",code);
            if(code!=0)throw std::runtime_error("Identidade do dispositivo não confirmada.");
            std::cout<<"modelo="<<model.copy()<<" firmware="<<version.copy()<<" série="<<serial.copy()<<"\n";
        }
        for(auto param:{CIDBIO_PARAM_MIN_VAR,CIDBIO_PARAM_SIMILARITY_THRESHOLD,CIDBIO_PARAM_BUZZER_ON,CIDBIO_PARAM_TEMPLATE_FORMAT,CIDBIO_PARAM_ROTATION,CIDBIO_PARAM_DETECT_TIMEOUT}) {
            NativeString value(api);code=api.GetParameter(param,&value.value);result("GetParameter",code);
            std::cout<<"parâmetro="<<param;if(code==0)std::cout<<" valor="<<value.copy();std::cout<<"\n";
        }
        if(api.freeFailed)throw std::runtime_error("Liberação nativa falhou na consulta inicial.");
        experiment(api,allowed);
    }catch(const std::exception& e){std::cerr<<"Diagnóstico interrompido: "<<e.what()<<" Nenhuma recuperação automática foi executada.\n";exitCode=1;}
    if(initialized){auto code=api.Terminate();result("Terminate",code);if(code!=0){std::cerr<<"Encerramento nativo não confirmado. Não inicie outra sessão sem conferir.\n";exitCode=1;}}
    if(api.freeFailed)exitCode=1;return exitCode;
}
