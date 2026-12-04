// Private members of DiagnosticBattery. All calls use the unchanged official C signatures.
    int sensorMode=0,imageSource=1;bool visualize=false,rejectExpected=false,stopRequested=false,hasSensorTime=false;
    std::chrono::steady_clock::time_point lastSensor;ImageFrame extractionImage;
    std::string originalImageHash,pairedTemplate;std::vector<std::string> extracted;
    std::string stopReason;
    std::vector<int64_t> matrixIds;
    void configureAdvanced(){
        if(command=="VERIFICAR")rejectExpected=number("Resultado esperado: 1 correspondência; 2 rejeição:",2,[](int64_t){return true;})==2;
        if(command=="TESTAR_SENSOR") {
            sensorMode=static_cast<int>(number("Cenário: 1 sem dedo; 2 com dedo; 3 apresentação e retirada; 4 dedos consecutivos:",4,[](int64_t){return true;}));
            if(sensorMode!=1)finger=selectFinger("Dedo do teste de sensor");
            if(sensorMode==4)second=selectFinger("Outro dedo consecutivo",finger);
        }
        if(command=="ANALISAR_IMAGEM")visualize=number("Prévia temporária local: 1 exibir; 2 somente métricas, sem janela:",2,[](int64_t){return true;})==1;
        if(command=="TESTAR_EXTRACAO")imageSource=static_cast<int>(number("Imagem única para toda a bateria: 1 CaptureImage; 2 CaptureImageAndTemplate:",2,[](int64_t){return true;}));
        if(command=="COMPARAR_CADASTRADOS") {
            bool all=number("Comparações: 1 dois IDs; 2 matriz de todos os IDs autorizados:",2,[](int64_t){return true;})==2;
            if(all){if(allowed.empty())throw std::runtime_error("Autorize pelo menos um ID antes de iniciar a sessão.");matrixIds.assign(allowed.begin(),allowed.end());}
            else {
                auto a=number("Primeiro ID autorizado:",INT64_MAX,[this](int64_t id){return allowed.count(id)!=0;});
                auto b=number("Segundo ID autorizado distinto:",INT64_MAX,[this,a](int64_t id){return id!=a && allowed.count(id)!=0;});matrixIds={a,b};
            }
            std::cout<<"IDs selecionados=";for(auto id:matrixIds)std::cout<<id<<' ';std::cout<<"\n";
        }
    }
    bool sensor(Trial& t,bool occupied,const std::string& label,bool guided=true){
        if(guided){
            state=ConsoleState::AguardandoCaptura;
            std::cout<<(occupied?"APRESENTE AGORA ":"RETIRE qualquer dedo: ")<<label<<". Mantenha o estado e pressione Enter para a consulta imediata; SAIR cancela.\n";
            for(;;){std::string value;if(!std::getline(std::cin,value) || value=="SAIR")throw BatchCanceled();if(value.empty())break;std::cout<<invalidBatchInput<<"\n";}
        }
        state=ConsoleState::Executando;checkFree();t.performed=true;NativeImage image(api);uint32_t w=0,h=0;auto begin=std::chrono::steady_clock::now();
        auto c=api.CheckFingerprint(&image.value,&w,&h);
        event(t,"CheckFingerprint cenário="+label+" esperado="+(occupied?"ocupado":"livre")+" duraçãoNativaMs="+std::to_string(elapsed(begin))+" intervaloDesdeSondagemMs="+(hasSensorTime?std::to_string(elapsed(lastSensor)):"N/A"));lastSensor=std::chrono::steady_clock::now();hasSensorTime=true;
        code(t,"CheckFingerprint",c);
        if(c==0){imageSize(w,h);if(!image.value)throw std::runtime_error("Sensor retornou SUCCESS sem imagem.");}
        return occupied?c==0:c==-21;
    }
    void advancedReady(Trial& t,const std::string& declared){
        for(;;){
            state=ConsoleState::AguardandoCaptura;
            std::cout<<"Retire o dedo do sensor. Prepare '"<<declared<<"'. Enter confirma retirada e solicita CheckFingerprint antes da captura; SAIR cancela.\n";
            for(;;){std::string value;if(!std::getline(std::cin,value) || value=="SAIR")throw BatchCanceled();if(value.empty())break;std::cout<<invalidBatchInput<<"\n";}
            bool free=sensor(t,false,"pré-captura",false);checkFree();
            if(free)break;
            std::cout<<"Sensor livre não confirmado. Nenhuma captura bloqueante iniciada. Retire o dedo e confirme novamente, ou SAIR.\n";
        }
        state=ConsoleState::Capturando;std::cout<<"APRESENTE AGORA '"<<declared<<"'. Aguarde retorno ou timeout natural.\n"<<std::flush;
    }
    ImageFrame imageCapture(Trial& t,const std::string& declared,bool paired){
        advancedReady(t,declared);checkFree();NativeImage buffer(api);NativeString text(api);ImageFrame image;int32_t quality=-1;
        auto begin=std::chrono::steady_clock::now();
        auto c=paired?api.CaptureImageAndTemplate(&text.value,&buffer.value,&image.width,&image.height,&quality):api.CaptureImage(&buffer.value,&image.width,&image.height);
        state=ConsoleState::Executando;event(t,"Captura de imagem duraçãoNativaMs="+std::to_string(elapsed(begin)));if(c!=0)t.invalid++;
        code(t,paired?"CaptureImageAndTemplate":"CaptureImage",c);if(c!=0)return image;
        event(t,"Dimensões retornadas="+std::to_string(image.width)+"x"+std::to_string(image.height));
        size_t size=0;try{size=imageSize(image.width,image.height);}catch(...){t.invalid++;event(t,"Dimensões inválidas: nenhum pixel foi lido.");throw;}
        if(!buffer.value){t.invalid++;event(t,"Imagem ausente em SUCCESS.");throw std::runtime_error("Imagem ausente em SUCCESS.");}
        image.pixels.assign(buffer.value,buffer.value+size);
        if(paired){pairedTemplate=text.copy();if(pairedTemplate.empty()){t.invalid++;throw std::runtime_error("Template pareado ausente.");}templateDetails(t,"ICAT original",pairedTemplate);if(quality>=0 && quality<=100)t.qualities.push_back(quality);}
        return image;
    }
    void templateDetails(Trial& t,const char* label,const std::string& value){event(t,std::string(label)+" comprimento="+std::to_string(value.size())+" SHA-256="+templateHash(value));}
    std::string newTemplate(Trial& t,const std::string& declared,const char* label){
        advancedReady(t,declared);checkFree();NativeString text(api);NativeImage image(api);uint32_t w=0,h=0;int32_t quality=0;auto begin=std::chrono::steady_clock::now();
        auto c=api.CaptureImageAndTemplate(&text.value,&image.value,&w,&h,&quality);state=ConsoleState::Executando;
        event(t,std::string(label)+" dedo DECLARADO="+declared+" duraçãoNativaMs="+std::to_string(elapsed(begin)));if(c!=0 || !text.value || !*text.value)t.invalid++;
        code(t,"CaptureImageAndTemplate",c);if(c!=0 || !text.value || !*text.value)return {};
        auto value=text.copy();templateDetails(t,label,value);if(quality>=0 && quality<=100)t.qualities.push_back(quality);event(t,"qualidade="+std::to_string(quality));return value;
    }
    bool storedMatch(Trial& t,int64_t id,const std::string& value,const char* label,bool negative=false,bool self=false){
        checkFree();int32_t score=0;auto c=api.MatchTemplateByID(id,value.c_str(),&score);code(t,"MatchTemplateByID",c);
        measuredScore(t,c,score,self?"autocomparação por ID":label,self);event(t,std::string(label)+" ID="+std::to_string(id)+" score="+std::to_string(score)+" mediçãoEfetiva="+(c==0?"true":"false"));
        return negative?c==-11:c==0;
    }
    bool extraction(Trial& t){
        if(extractionImage.pixels.empty()) {
            extractionImage=imageCapture(t,finger,imageSource==2);checkFree();if(extractionImage.pixels.empty())return false;
            originalImageHash=hashBytes(extractionImage.pixels.data(),extractionImage.pixels.size());
        }
        event(t,"Imagem original SHA-256="+originalImageHash+" dimensões="+std::to_string(extractionImage.width)+"x"+std::to_string(extractionImage.height));
        if(hashBytes(extractionImage.pixels.data(),extractionImage.pixels.size())!=originalImageHash)throw std::runtime_error("Imagem em memória foi alterada.");
        std::string value;
        {
            NativeString output(api);int32_t quality=0;t.performed=true;auto begin=std::chrono::steady_clock::now();
            auto c=api.ExtractTemplateFromImage(extractionImage.width,extractionImage.height,extractionImage.pixels.data(),&output.value,&quality);
            event(t,"ExtractTemplateFromImage duraçãoNativaMs="+std::to_string(elapsed(begin))+" qualidadeBuffer="+std::to_string(quality)+" mediçãoEfetiva="+(c==0?"true":"false"));code(t,"ExtractTemplateFromImage",c);
            if(c!=0 || !output.value || !*output.value)return false;value=output.copy();templateDetails(t,"Extração",value);event(t,"qualidade="+std::to_string(quality));if(quality>=0 && quality<=100)t.qualities.push_back(quality);
        }
        checkFree();auto currentHash=hashBytes(extractionImage.pixels.data(),extractionImage.pixels.size());
        if(currentHash!=originalImageHash){event(t,"SDK alterou os bytes da imagem original: hashAntes="+originalImageHash+" hashDepois="+currentHash);throw std::runtime_error("SDK alterou os bytes da imagem original.");}
        bool ok=match(t,value,value,"extração versus ela mesma",false,true,"autocomparação");
        for(size_t i=0;i<extracted.size();i++) {
            event(t,"Extração anterior="+std::to_string(i+1)+" hashIgual="+(templateHash(extracted[i])==templateHash(value)?"true":"false")+"; hash diferente não implica incompatibilidade.");
            bool forward=match(t,extracted[i],value,"extração anterior -> atual",false,true,"mesma imagem A->B");
            bool reverse=match(t,value,extracted[i],"extração atual -> anterior",false,true,"mesma imagem B->A");
            event(t,std::string("Assimetria de sucesso nos dois sentidos=")+(forward!=reverse?"true":"false"));ok=forward && reverse && ok;
        }
        if(!pairedTemplate.empty()) {
            bool a=match(t,pairedTemplate,value,"ICAT -> reextração",false,true,"mesma imagem ICAT->extração");
            bool b=match(t,value,pairedTemplate,"reextração -> ICAT",false,true,"mesma imagem extração->ICAT");ok=a && b && ok;
        }
        auto ref=reference(t,expected);checkFree();
        if(ref.empty())ok=false;else {
            bool a=match(t,value,ref,"extração -> cadastro",false,false,"extração versus cadastro");
            bool b=match(t,ref,value,"cadastro -> extração",false,false,"cadastro versus extração");
            bool id=storedMatch(t,expected,value,"extração por ID");ok=a && b && id && ok;
        }
        extracted.push_back(value);return ok;
    }
    bool merge(Trial& t){
        auto a=newTemplate(t,finger,"A");checkFree();if(a.empty())return false;
        auto b=newTemplate(t,finger,"B");checkFree();if(b.empty())return false;
        auto c=newTemplate(t,finger,"C");checkFree();if(c.empty())return false;
        bool ab=match(t,a,b,"A versus B",false,false,"pré-merge A-B"),ac=match(t,a,c,"A versus C",false,false,"pré-merge A-C"),bc=match(t,b,c,"B versus C",false,false,"pré-merge B-C");
        if(!ab || !ac || !bc){event(t,"Pré-condição do merge não atendida. Nenhuma MergeTemplates ou captura posterior será executada nesta bateria.");stopRequested=true;stopReason="correspondência A/B/C não confirmada";return false;}
        std::string merged;
        {NativeString output(api);auto ret=api.MergeTemplates(a.c_str(),b.c_str(),c.c_str(),&output.value);code(t,"MergeTemplates",ret);if(ret!=0 || !output.value || !*output.value){stopRequested=true;stopReason="MergeTemplates sem composto confirmado";return false;}merged=output.copy();templateDetails(t,"M composto (somente memória)",merged);}
        checkFree();bool ok=true;
        for(const auto& training:{a,b,c}){bool result=match(t,merged,training,"M versus amostra de treino",false,true,"M versus treino A/B/C");ok=result && ok;}
        auto ref=reference(t,expected);checkFree();if(ref.empty())ok=false;else {bool m=match(t,merged,ref,"M versus cadastro",false,false,"M versus cadastro");bool id=storedMatch(t,expected,merged,"M por ID");ok=m && id && ok;}
        auto positive=newTemplate(t,finger,"Nova captura independente do treino");checkFree();
        if(positive.empty())return false;bool p=match(t,merged,positive,"M versus captura independente",false,false,"M versus nova captura");
        auto negative=newTemplate(t,second,"Controle negativo independente");checkFree();
        if(negative.empty())return false;bool n=match(t,merged,negative,"M versus outro dedo declarado",true,false,"M versus controle negativo");
        event(t,"Merge sem cadastro, importação ou persistência. Sucesso nativo da comparação negativa é diferente de sucesso experimental.");return ok && p && n;
    }
    bool registeredMatrix(Trial& t){
        std::map<int64_t,std::string> templates;bool ok=true;
        for(auto id:matrixIds){auto value=reference(t,id);checkFree();if(value.empty())ok=false;else templates[id]=value;}
        for(auto a=templates.begin();a!=templates.end();++a) {
            bool self=match(t,a->second,a->second,"cadastro versus ele mesmo",false,true,"autocomparação de cadastro");bool id=storedMatch(t,a->first,a->second,"autocomparação por ID",false,true);ok=self && id && ok;
            for(auto b=std::next(a);b!=templates.end();++b) {
                event(t,"Par distinto A="+std::to_string(a->first)+" B="+std::to_string(b->first));
                bool ab=match(t,a->second,b->second,"MatchTemplates A->B",true,false,"cadastros A->B");
                bool ba=match(t,b->second,a->second,"MatchTemplates B->A",true,false,"cadastros B->A");
                bool aid=storedMatch(t,b->first,a->second,"A versus ID de B",true);
                bool bid=storedMatch(t,a->first,b->second,"B versus ID de A",true);
                if(!ab || !ba || !aid || !bid)event(t,"Correspondência inesperada ou comparação inconclusiva entre IDs; não comprova falsa aceitação. Associação original ID/dedo não foi verificada.");
                ok=ab && ba && aid && bid && ok;
            }
        }
        return ok;
    }
    bool advanced(Trial& t){
        if(command=="COMPARAR_CADASTRADOS")return registeredMatrix(t);
        if(command=="TESTAR_EXTRACAO")return extraction(t);
        if(command=="TESTAR_MERGE")return merge(t);
        if(command=="TESTAR_SENSOR") {
            if(sensorMode==1)return sensor(t,false,"sensor sem dedo");
            bool ok=sensor(t,true,finger);checkFree();
            if(sensorMode>=3){bool free=sensor(t,false,"após retirada de "+finger);checkFree();ok=free && ok;}
            if(sensorMode==4){bool present=sensor(t,true,second);checkFree();bool free=sensor(t,false,"após retirada de "+second);ok=present && free && ok;}
            return ok;
        }
        if(command=="VERIFICAR") {
            advancedReady(t,finger);checkFree();int32_t score=0,quality=0;auto begin=std::chrono::steady_clock::now();auto c=api.CaptureAndMatch(expected,&score,&quality);state=ConsoleState::Executando;
            event(t,"VERIFICAR ID="+std::to_string(expected)+" score="+std::to_string(score)+" qualidade="+std::to_string(quality)+" duraçãoNativaMs="+std::to_string(elapsed(begin))+" mediçãoEfetiva="+(c==0?"true":"false")+" rejeiçãoEsperada="+(rejectExpected?"true":"false"));
            if(c!=0 && c!=-11 && c!=-18)t.invalid++;code(t,"CaptureAndMatch",c);measuredScore(t,c,score,"verificação direta 1:1");if(c==0 && quality>=0 && quality<=100)t.qualities.push_back(quality);
            return rejectExpected?(c==-11 || c==-18):c==0;
        }
        auto image=imageCapture(t,finger,false);checkFree();if(image.pixels.empty())return false;
        auto m=analyzeImage(image);event(t,"Imagem original SHA-256="+hashBytes(image.pixels.data(),image.pixels.size())+" dimensões="+std::to_string(image.width)+"x"+std::to_string(image.height));
        event(t,"Métricas próprias NÃO oficiais: intensidade média="+std::to_string(m.mean)+" mínimo="+std::to_string(m.min)+" máximo="+std::to_string(m.max)+" contrasteDesvioPadrão="+std::to_string(m.contrast)+" saturaçãoEscura<=5="+std::to_string(m.dark)+" saturaçãoClara>=250="+std::to_string(m.light));
        event(t,"Contato aparente HEURÍSTICO |pixel-medianaBorda|>20: fração="+std::to_string(m.contact)+" caixa="+std::to_string(m.left)+","+std::to_string(m.top)+","+std::to_string(m.right)+","+std::to_string(m.bottom)+" centro="+std::to_string(m.cx)+","+std::to_string(m.cy)+"; não comprova posicionamento anatômico.");
        std::ostringstream histogram;histogram<<"Histograma intensidade:contagem=";for(int i=0;i<256;i++)histogram<<i<<':'<<m.histogram[i]<<' ';event(t,histogram.str());
        if(visualize){event(t,"Feche a janela de prévia (ou Esc) para retornar; imagem não persistida.");showImage(image);}return true;
    }
