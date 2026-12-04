// Test executable for launcher resolution and encoding. Never links or opens a biometric SDK.
#define WIN32_LEAN_AND_MEAN
#include <windows.h>
#include <iostream>
#include <filesystem>
#include <memory>
#include <cstring>
namespace fs=std::filesystem;
#include "utf8-log.hpp"
int wmain(int argc,wchar_t** argv){
    SetConsoleOutputCP(CP_UTF8);Utf8Log log;
    try {
        for(int i=1;i+1<argc;i+=2)if(std::wstring(argv[i])==L"--log")log.open(argv[i+1]);
        wchar_t exe[32768];GetModuleFileNameW(nullptr,exe,32768);
        int size=WideCharToMultiByte(CP_UTF8,0,exe,-1,nullptr,0,nullptr,nullptr);std::string path(size,'\0');WideCharToMultiByte(CP_UTF8,0,exe,-1,path.data(),size,nullptr,nullptr);path.pop_back();
        std::cout<<"FIXTURE EXE="<<path<<"\n";
        std::cout<<"FIXTURE SEM SDK: Médio esquerdo, extração, comparação e prévia temporária.\n";
        return diagnosticLogFailed?1:0;
    }catch(const std::exception& e){std::cerr<<e.what()<<"\n";return 1;}
}
