// Same UTF-8 bytes as the console, BOM for Windows PowerShell 5.1. Never overwrite logs.
static bool diagnosticLogFailed=false;
class Utf8Log {
    class Tee:public std::streambuf {
        std::streambuf* original;HANDLE file;
    public:
        Tee(std::streambuf* o,HANDLE f):original(o),file(f){}
        std::streamsize xsputn(const char* data,std::streamsize count)override {
            DWORD written=0;if(count>0 && (!WriteFile(file,data,static_cast<DWORD>(count),&written,nullptr) || written!=count)) {
                if(!diagnosticLogFailed){const char* notice="Falha de gravação do log; experimento será interrompido no ponto seguro.\n";original->sputn(notice,static_cast<std::streamsize>(std::strlen(notice)));}
                diagnosticLogFailed=true;
            }
            return original->sputn(data,count);
        }
        int overflow(int ch)override {if(ch==traits_type::eof())return traits_type::not_eof(ch);char c=static_cast<char>(ch);return xsputn(&c,1)==1?ch:traits_type::eof();}
        int sync()override {return original->pubsync();}
    };
    HANDLE file=INVALID_HANDLE_VALUE;std::streambuf *out=nullptr,*err=nullptr;std::unique_ptr<Tee> outTee,errTee;
public:
    void open(const fs::path& path) {
        file=CreateFileW(path.c_str(),GENERIC_WRITE,FILE_SHARE_READ,nullptr,CREATE_NEW,FILE_ATTRIBUTE_NORMAL,nullptr);
        if(file==INVALID_HANDLE_VALUE)throw std::runtime_error("Não foi possível criar o log. Escolha caminho novo e gravável; nenhum arquivo foi substituído.");
        const unsigned char bom[]={0xef,0xbb,0xbf};DWORD count=0;
        if(!WriteFile(file,bom,3,&count,nullptr) || count!=3)throw std::runtime_error("Não foi possível iniciar o log UTF-8.");
        out=std::cout.rdbuf();err=std::cerr.rdbuf();outTee=std::make_unique<Tee>(out,file);errTee=std::make_unique<Tee>(err,file);
        std::cout.rdbuf(outTee.get());std::cerr.rdbuf(errTee.get());
    }
    ~Utf8Log(){
        if(out){std::cout.flush();std::cout.rdbuf(out);}if(err){std::cerr.flush();std::cerr.rdbuf(err);}
        if(file!=INVALID_HANDLE_VALUE)CloseHandle(file);
    }
};
