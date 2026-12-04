// Included after the read-only API and RAII buffer owners. No write exports are resolved.
#include <chrono>
#include <climits>
#include <functional>
enum class ConsoleState { Configurando, AguardandoCaptura, Capturando, Executando, Consolidando, Menu, ErroCritico };
struct BatchCanceled {};
struct BatchCritical {};
static const char* invalidBatchInput="Entrada inválida. Existe uma bateria de testes em andamento. Pressione Enter para continuar ou digite SAIR para cancelar.";
static const std::vector<std::string> fingers={"Polegar direito","Indicador direito","Médio direito","Anelar direito","Mínimo direito","Polegar esquerdo","Indicador esquerdo","Médio esquerdo","Anelar esquerdo","Mínimo esquerdo"};
struct Trial {
    int number=0,invalid=0;bool performed=false,success=false;long long duration=0;
    std::vector<int> scores,qualities;std::vector<int64_t> wrongIds;std::vector<std::string> events;
    std::vector<int> selfScores;std::map<std::string,std::vector<int>> scoreGroups;
};
struct Measurement {
    long long count=0,sum=0;int minimum=INT_MAX,maximum=INT_MIN;
    void add(int v){count++;sum+=v;minimum=std::min(minimum,v);maximum=std::max(maximum,v);}
    void print(const char* label)const {
        std::cout<<label<<": n="<<count;
        if(count)std::cout<<" mínimo="<<minimum<<" máximo="<<maximum<<" média="<<std::fixed<<std::setprecision(2)<<static_cast<double>(sum)/count;
        else std::cout<<" mínimo=N/A máximo=N/A média=N/A";std::cout<<"\n";
    }
};
class DiagnosticBattery {
    Api& api;const std::set<int64_t>& allowed;std::string command,finger="não se aplica",second="não se aplica",status="concluída";
    int total=0;int64_t expected=0;ConsoleState state=ConsoleState::Configurando;bool critical=false;
    std::vector<Trial> trials;std::chrono::steady_clock::time_point started=std::chrono::steady_clock::now();
    std::string expectedLabel()const{return expected?std::to_string(expected):"não se aplica";}
    static long long elapsed(std::chrono::steady_clock::time_point value){return std::chrono::duration_cast<std::chrono::milliseconds>(std::chrono::steady_clock::now()-value).count();}
    void event(Trial& t,const std::string& text){t.events.push_back(text);std::cout<<text<<"\n";}
    void checkFree(){if(api.freeFailed || diagnosticLogFailed)throw BatchCritical();}
    void code(Trial& t,const char* operation,int32_t c) {
        event(t,std::string(operation)+": código="+std::to_string(c)+" símbolo="+symbol(c));
        if(c!=0 && c!=2 && c!=-5 && c!=-6 && c!=-10 && c!=-11 && c!=-14 && c!=-18 && c!=-20 && c!=-21 && c!=-22)throw BatchCritical();
    }
    std::string line(const std::string& prompt) {
        std::cout<<prompt<<"\n";std::string value;
        if(!std::getline(std::cin,value) || value=="SAIR")throw BatchCanceled();return value;
    }
    int64_t number(const std::string& prompt,int64_t max,const std::function<bool(int64_t)>& valid) {
        if(state!=ConsoleState::Configurando)throw BatchCritical();
        for(;;) {
            auto value=line(prompt);
            try {
                if(!value.empty() && value.find_first_not_of("0123456789")==std::string::npos) {
                    size_t end=0;auto n=std::stoll(value,&end);if(end==value.size() && n>0 && n<=max && valid(n))return n;
                }
            }catch(const std::exception&){ }
            std::cout<<"Entrada inválida. Informe um inteiro positivo válido e autorizado; SAIR cancela a bateria.\n";
        }
    }
    std::string selectFinger(const char* prompt,const std::string& different="") {
        std::cout<<prompt<<":\n";for(size_t i=0;i<fingers.size();i++)std::cout<<i+1<<". "<<fingers[i]<<"\n";
        for(;;) {
            auto n=number("Selecione o número do dedo (1 a 10):",10,[](int64_t){return true;});auto value=fingers[static_cast<size_t>(n-1)];
            if(value!=different)return value;std::cout<<"Escolha outro dedo para o controle negativo; os dois números devem ser distintos.\n";
        }
    }
    void ready(const std::string& declared) {
        if(state!=ConsoleState::Executando)throw BatchCritical();
        state=ConsoleState::AguardandoCaptura;
        std::cout<<"Retire o dedo do sensor. Prepare '"<<declared<<"'. Pressione Enter com o sensor livre; SAIR cancela a bateria.\n";
        for(;;) {
            std::string value;if(!std::getline(std::cin,value) || value=="SAIR")throw BatchCanceled();
            if(value.empty())break;std::cout<<invalidBatchInput<<"\n";
        }
        state=ConsoleState::Capturando;std::cout<<"APRESENTE AGORA '"<<declared<<"'. Aguarde retorno ou timeout natural; não pressione Enter durante a captura.\n"<<std::flush;
    }
    std::string reference(Trial& t,int64_t id) {
        checkFree();t.performed=true;NativeString value(api);auto c=api.GetTemplate(id,&value.value);code(t,"GetTemplate",c);
        if(c!=0 || !value.value || !*value.value){event(t,"Template ausente; comparações dependentes não executadas.");return {};}
        auto copy=value.copy();event(t,"ID="+std::to_string(id)+" SHA-256="+templateHash(copy));return copy;
    }
    std::string capture(Trial& t,const std::string& declared) {
        ready(declared);checkFree();t.performed=true;NativeString value(api);NativeImage image(api);uint32_t width=0,height=0;int32_t quality=0;
        auto c=api.CaptureImageAndTemplate(&value.value,&image.value,&width,&height,&quality);
        state=ConsoleState::Executando;
        bool valid=c==0 && value.value && *value.value;if(!valid)t.invalid++;
        code(t,"CaptureImageAndTemplate",c);event(t,"dedo DECLARADO="+declared);
        if(!valid){event(t,"Captura inválida; comparações dependentes não executadas.");return {};}
        if(quality>=0 && quality<=100)t.qualities.push_back(quality);event(t,"qualidade="+std::to_string(quality));return value.copy();
    }
    void measuredScore(Trial& t,int32_t c,int32_t value,const std::string& group,bool self=false){
        auto& values=t.scoreGroups[group];if(c==0){values.push_back(value);if(self)t.selfScores.push_back(value);else t.scores.push_back(value);}
    }
    bool match(Trial& t,const std::string& a,const std::string& b,const char* label,bool negative=false,bool self=false,const char* group="entre amostras") {
        checkFree();int32_t score=0;auto c=api.MatchTemplates(a.c_str(),b.c_str(),&score);code(t,"MatchTemplates",c);
        measuredScore(t,c,score,group,self);
        event(t,std::string(label)+" grupo="+group+" score="+std::to_string(score)+" mediçãoEfetiva="+(c==0?"true":"false")+" sucessoNativo="+(c==0?"true":"false"));
        return negative?c==-11:c==0;
    }
    bool matchId(Trial& t,const std::string& sample,bool self=false) {
        checkFree();int32_t score=0;auto c=api.MatchTemplateByID(expected,sample.c_str(),&score);code(t,"MatchTemplateByID",c);
        measuredScore(t,c,score,self?"autocomparação por ID":"amostra versus cadastro",self);event(t,"score="+std::to_string(score)+" mediçãoEfetiva="+(c==0?"true":"false"));return c==0;
    }
#include "advanced-diagnostics.hpp"
    bool perform(Trial& t) {
        state=ConsoleState::Executando;
        if(command=="VERIFICAR" || command=="TESTAR_SENSOR" || command=="ANALISAR_IMAGEM" || command=="TESTAR_EXTRACAO" || command=="TESTAR_MERGE" || command=="COMPARAR_CADASTRADOS")return advanced(t);
        if(command=="IDENTIFICAR") {
            ready(finger);checkFree();t.performed=true;int64_t id=0;int32_t score=0,quality=0;
            auto c=api.CaptureAndIdentify(&id,&score,&quality);state=ConsoleState::Executando;if(c!=0 && c!=-18)t.invalid++;code(t,"CaptureAndIdentify",c);
            if(c==0){measuredScore(t,c,score,"identificação 1:N");if(quality>=0 && quality<=100)t.qualities.push_back(quality);if(id!=expected)t.wrongIds.push_back(id);}
            event(t,"ID="+std::to_string(id)+" ID esperado="+std::to_string(expected)+" score="+std::to_string(score)+" qualidade="+std::to_string(quality)+" mediçãoEfetiva="+(c==0?"true":"false"));return c==0 && id==expected;
        }
        if(command=="INVENTARIO") {
            checkFree();t.performed=true;NativeIds ids(api);uint32_t count=0;auto c=api.GetTemplateIDs(&ids.value,&count);code(t,"GetTemplateIDs",c);
            if(c==2)return true;if(c!=0 || count>1000000 || (count && !ids.value))throw BatchCritical();bool ok=true;
            for(uint32_t i=0;i<count;i++) {
                auto id=ids.value[i];event(t,"ID existente="+std::to_string(id)+" consulta autorizada="+(allowed.count(id)?"true":"false"));
                if(allowed.count(id) && reference(t,id).empty())ok=false;
            }
            return ok;
        }
        if(command=="AUTOCOMPARAR") {
            auto ref=reference(t,expected);if(ref.empty())return false;
            bool ok=match(t,ref,ref,"extraído versus ele mesmo",false,true,"autocomparação");bool byId=matchId(t,ref,true);return ok && byId;
        }
        if(command=="COMPARAR") {
            auto sample=capture(t,finger);checkFree();if(sample.empty())return false;
            auto ref=reference(t,expected);if(ref.empty())return false;
            bool ok=match(t,sample,ref,"captura versus extraído");bool byId=matchId(t,sample);return ok && byId;
        }
        auto first=capture(t,finger);checkFree();if(first.empty())return false;bool negative=command=="TESTAR_DISTINTOS",ok=true;
        if(!negative)ok=match(t,first,first,"primeira captura versus ela mesma",false,true,"autocomparação");
        auto next=capture(t,negative?second:finger);checkFree();if(next.empty())return false;
        bool cross=match(t,first,next,negative?"controle negativo":"primeira versus segunda captura",negative);ok=cross && ok;
        if(!negative){bool self=match(t,next,next,"segunda captura versus ela mesma",false,true,"autocomparação");ok=self && ok;}
        event(t,std::string("sucessoExperimental=")+(ok?"true":"false")+" rejeiçãoEsperada="+(negative?"true":"false"));return ok;
    }
    void summary() {
        int success=0,invalid=0;Measurement scores,quality;for(const auto& t:trials){success+=t.success;invalid+=t.invalid;for(auto v:t.scores)scores.add(v);for(auto v:t.qualities)quality.add(v);}
        std::cout<<"CONSOLIDADO comando="<<command<<" dedos DECLARADOS="<<finger<<" / "<<second<<" ID esperado="<<expectedLabel()
            <<" programadas="<<total<<" realizadas="<<trials.size()<<" sucessos="<<success<<" falhas="<<trials.size()-success<<" capturas inválidas="<<invalid<<" não realizadas="<<total-trials.size()
            <<" taxa="<<success<<'/'<<trials.size()<<" (";
        if(trials.empty())std::cout<<"N/A";else std::cout<<std::fixed<<std::setprecision(2)<<100.0*success/trials.size()<<'%';
        std::cout<<") duraçãoMs="<<elapsed(started)<<" situação="<<status<<"\n";
        scores.print("Scores de correspondências nativas SUCCESS");quality.print("Qualidade de capturas/extrações válidas");
        std::cout<<"Scores principais excluem autocomparações, mesma imagem e treino; grupos abaixo permanecem separados.\n";
        Measurement self;std::map<std::string,Measurement> groups;
        for(const auto& t:trials){for(auto v:t.selfScores)self.add(v);for(const auto& group:t.scoreGroups)for(auto v:group.second)groups[group.first].add(v);}
        self.print("Scores de autocomparação/mesma imagem/treino (separados)");
        for(const auto& group:groups)group.second.print(("Scores grupo="+group.first).c_str());
        if(stopRequested)std::cout<<"motivoEncerramento="<<stopReason<<"; bateria encerrada sem novas capturas subsequentes.\n";
        std::cout<<"IDs incorretamente identificados=[";for(const auto& t:trials)for(auto id:t.wrongIds)std::cout<<id<<' ';std::cout<<"]\n";
        for(const auto& t:trials) {
            std::cout<<"INDIVIDUAL comando="<<command<<" tentativa="<<t.number<<'/'<<total<<" dedos DECLARADOS="<<finger<<" / "<<second<<" ID esperado="<<expectedLabel()<<" sucessoExperimental="<<(t.success?"true":"false")<<" capturasInválidas="<<t.invalid<<" duraçãoMs="<<t.duration<<" eventos=[";
            for(const auto& e:t.events)std::cout<<e<<"; ";std::cout<<"]\n";
        }
    }
public:
    DiagnosticBattery(Api& a,const std::set<int64_t>& ids,std::string cmd):api(a),allowed(ids),command(std::move(cmd)){}
    bool run() {
        try {
            configureAdvanced();
            if(command=="IDENTIFICAR" || command=="COMPARAR" || command=="TESTAR_CAPTURA" || command=="TESTAR_DISTINTOS" || command=="VERIFICAR" || command=="ANALISAR_IMAGEM" || command=="TESTAR_EXTRACAO" || command=="TESTAR_MERGE")finger=selectFinger("Dedo da captura");
            if(command=="TESTAR_DISTINTOS" || command=="TESTAR_MERGE")second=selectFinger("Segundo dedo (distinto do primeiro)",finger);
            if(command=="IDENTIFICAR" || command=="COMPARAR" || command=="AUTOCOMPARAR" || command=="VERIFICAR" || command=="TESTAR_EXTRACAO" || command=="TESTAR_MERGE")expected=number("Informe o ID esperado/autorizado:",INT64_MAX,[this](int64_t id){return allowed.count(id)!=0;});
            total=static_cast<int>(number("Número de execuções (inteiro positivo):",INT_MAX,[](int64_t){return true;}));
            std::cout<<"Resumo da bateria: comando="<<command<<" dedos DECLARADOS="<<finger<<" / "<<second<<" ID esperado="<<expectedLabel()<<" programadas="<<total<<". A declaração não comprova o dedo apresentado.\n";
            for(int n=1;n<=total;n++) {
                Trial t;t.number=n;auto begin=std::chrono::steady_clock::now();
                timestamp();std::cout<<"Comando="<<command<<" tentativa="<<n<<'/'<<total<<" dedo DECLARADO="<<finger<<" segundo="<<second<<" ID esperado="<<expectedLabel()<<"\n";
                try {t.success=perform(t);checkFree();}
                catch(...){t.duration=elapsed(begin);if(t.performed)trials.push_back(t);throw;}
                t.duration=elapsed(begin);if(t.performed)trials.push_back(t);if(n==INT_MAX || stopRequested)break;
            }
        }catch(const BatchCanceled&){status="cancelada";}
        catch(...){status="interrompida por erro crítico";critical=true;std::cout<<"Estado nativo/comunicação não confirmado. Sem reinicialização, restauração ou recuperação automática.\n";}
        state=ConsoleState::Consolidando;summary();state=critical?ConsoleState::ErroCritico:ConsoleState::Menu;return critical;
    }
};
static int64_t positiveId(const std::string& value) {
    try {size_t end=0;auto id=std::stoll(value,&end);if(end==value.size() && id>0)return id;}
    catch(const std::exception&){ }throw std::runtime_error("Informe ID numérico positivo válido e autorizado.");
}
static void experiment(Api& api,const std::set<int64_t>& allowed) {
    const std::set<std::string> commands={"IDENTIFICAR","COMPARAR","AUTOCOMPARAR","TESTAR_CAPTURA","TESTAR_DISTINTOS","INVENTARIO","VERIFICAR","TESTAR_SENSOR","ANALISAR_IMAGEM","TESTAR_EXTRACAO","TESTAR_MERGE","COMPARAR_CADASTRADOS"};
    std::cout<<"Menu: IDENTIFICAR, COMPARAR, AUTOCOMPARAR, TESTAR_CAPTURA, TESTAR_DISTINTOS, INVENTARIO; M7: VERIFICAR, TESTAR_SENSOR, ANALISAR_IMAGEM; M8: TESTAR_EXTRACAO, TESTAR_MERGE, COMPARAR_CADASTRADOS; SAIR.\n";
    std::string line;while(std::getline(std::cin,line)) {
        if(line=="SAIR")break;
        if(!commands.count(line)){std::cout<<"Comando inválido. Escolha uma operação de leitura ou SAIR.\n";continue;}
        if(DiagnosticBattery(api,allowed,line).run())throw std::runtime_error("Bateria interrompida por erro crítico. Sessão será encerrada sem recuperação.");
        std::cout<<"Menu principal. SAIR encerra a sessão SDK; escolha outro comando para nova bateria.\n";
    }
}
