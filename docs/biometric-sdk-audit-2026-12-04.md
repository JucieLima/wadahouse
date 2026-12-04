# WadaHouse — Auditoria técnica do SDK Control iD

Data: 04/12/2026 (America/Fortaleza). Auditoria estática, sem acesso ao leitor.
Referência do código: commit `c253ec1a71f566f01580aa7672c04a944e695512`.

## 1. Resumo executivo

**A distribuição recém-baixada não oferece uma atualização dos arquivos atualmente presentes em `IDBIO_SDK`.** Os 63 arquivos do ZIP são idênticos, byte a byte, aos correspondentes das duas pastas. A pasta antiga tem apenas um arquivo adicional: `example/java/src/Example/TesteIDBio.java`, diagnóstico local, ausente do ZIP. O JAR do fornecedor em `vendor/maven`, o cache Maven e os três executáveis WadaHouse encontrados em `target` contêm os mesmos JARs CIDBio e JNA do download.

Há, entretanto, inconsistências **dentro da própria distribuição**, compartilhadas pelo pacote antigo e pelo novo:

- `lib/C_C++/win32/libcidbio.dll` é x64, apesar do nome da pasta. Os exemplos Delphi/VB6 x86 acompanham essa DLL x64. O exemplo C# também combina executável com flags CLR de 32 bits e wrapper x64.
- O `CIDBio.jar` contém uma DLL x64 de 1.705.984 bytes, diferente das externas de 1.622.016 bytes. Portanto, a mesma versão nominal do wrapper não identifica univocamente a biblioteca nativa.
- Há uma inconsistência comprovada no caminho de captura do diagnóstico WadaHouse: `NativeControlIdSdk.captureTemplate()` descarta o retorno externo de `CaptureImageAndTemplate()`. O wrapper cria o `Template` interno com `SUCCESS`, inclusive quando o retorno externo é erro. Isso pode mascarar falhas dessa captura. **Não é evidência de causa das falhas diretas de `CaptureAndIdentify`, que usa outro retorno.**

Não se encontrou divergência de argumentos, larguras dos tipos ou ordem dos parâmetros nas operações centrais de cadastro, identificação e comparação. Não há evidência que justifique substituir agora o wrapper, JNA, firmware ou DLL. É prioritário confirmar a DLL efetivamente carregada em cada processo e preservar o retorno externo da captura em um futuro experimento autorizado.

| Pergunta | Conclusão |
|---|---|
| Usamos a mesma distribuição recém-baixada? | Sim, para todos os 63 arquivos oficiais e os JARs efetivamente empacotados inspecionados; existe apenas o fonte local adicional na pasta antiga. |
| Há arquivos divergentes ou incompatíveis? | Nenhum arquivo correspondente diverge entre as pastas. Há variantes nativas diferentes no próprio pacote e incompatibilidades de arquitetura nos exemplos distribuídos. |
| Pode carregar biblioteca diferente da esperada? | Sim. A resolução por nome permite busca externa e recurso embutido; o caminho configurado não comprova o módulo carregado. |
| Há inconsistência comprovada na nossa integração? | Sim, perda do retorno externo de `CaptureImageAndTemplate` no diagnóstico. Não foi comprovado defeito de ABI nas chamadas centrais. |
| Podemos testar com ferramentas oficiais? | Há exemplos oficiais e API nativa, mas os executáveis não devem ser considerados prontos para Windows x64 sem resolver suas arquiteturas; o Java fornecido só inicializa. BioUSB é separado e não foi caracterizado funcionalmente. |
| Devemos substituir algum componente? | Não com estas evidências. Copiar o download sobre os arquivos atuais reproduziria os mesmos bytes. |

## 2. Inventário e identificação das versões

Raízes comparadas: `IDBIO_SDK/` (atual) e `IDBIO_SDK_04-12-2026/` (nova). O apêndice A inventaria **todos os 63 arquivos**, com tamanho, SHA-256 e resultado nas duas raízes, incluindo fontes, configurações e auxiliares.

| Componente / localização relativa às raízes | Finalidade | Versão disponível / arquitetura |
|---|---|---|
| `VERSION_1.7.0` | Marcador do pacote | Arquivo vazio; identifica a distribuição nominal 1.7.0, não a versão individual de cada DLL |
| `lib/java/CIDBio.jar`, `example/java/CIDBio.jar` | Wrapper Java e nativas embutidas | Manifest sem versão (`Manifest-Version: 1.0`, `Sealed: true`); classes major 52, Java 8; nativas Windows/Linux x86/x64 |
| `lib/java/jna-4.5.1.jar`, cópia em `example/java` | JNA e ponte JNI `jnidispatch` | Manifest `Implementation-Version: 4.5.1 (b0)`; `Created-By: 1.8.0_151-b12`; classes major 50, Java 6 |
| `lib/C_C++/win64/libcidbio.dll` | API nativa externa Windows | PE AMD64; sem FileVersion/ProductVersion; não atribuir versão 1.7.0 por dedução |
| `lib/C_C++/win32/libcidbio.dll` | Variante externa, pasta mal identificada | PE AMD64, não x86; sem versão de recurso |
| `lib/C_C++/win32_stdcall/libcidbio.dll` | Variante Windows x86 | PE I386; sem versão de recurso; convenção a validar com o consumidor x86 |
| `lib/C_C++/linux_{i386,x64}` | Bibliotecas Linux | ELF32/ELF64; nome `libcidbio.so.1.4.3`, não versão do firmware nem do wrapper Java |
| `lib/C_C++/include/{cidbiolib.h,cidbioconf.h,iDBio.hpp}` | Contrato C, constantes e wrapper C++ | Fontes independentes de arquitetura; não há programa de teste C/C++ completo nesta árvore |
| `lib/C#/CIDBio.dll`, cópias em `example/C#` | Wrapper .NET | PE AMD64, CLR ILONLY; FileVersion/ProductVersion 1.1.0.0 |
| `lib/C#/libcidbio.dll`, cópias nos exemplos C#/Delphi/VB6 | API nativa externa | Mesmo hash da DLL AMD64 da pasta `win32` |
| `example/C#/bin/CaptureExample.exe`, cópia `bin/debug` | Exemplo Windows Forms | FileVersion 1.1.0.0; PE I386 gerenciado, CorFlags `0x20003`; projeto .NET Framework 4.6.1 AnyCPU |
| `example/Delphi/Bin/SCVBio.exe` | Exemplo VCL | PE I386, FileVersion 1.0.0.0; importa `libcidbio.dll` |
| `example/VB6/iDBio_Exemplo.exe` | Exemplo VB6 | PE I386, FileVersion 1.00; depende de MSVBVM60.DLL |
| `example/java/src/Example/Main.java` | Exemplo Java | Apenas Init e mensagem; não consulta templates, não identifica e não chama Terminate |
| `lib/android/idbio-release.aar` | Integração Android | Arquivo AAR, fora do ambiente desktop; sem inferência de versão a partir do pacote |
| `windows_driver/*.inf`, `*.cat` | Instalação da porta virtual | INF iDBio: `DriverVer=10/11/2018,2.0.0.1`, suporte `NTamd64`, usa `usbser.sys` do Windows; sem SYS próprio no ZIP |
| `doc/README.txt` | Documentação local | Apenas `Documentation placeholder` (26 bytes); headers e fontes são a referência técnica local efetiva |
| `BioUSB/BioUSB/BioUSB-1.0.2.0.exe` | Instalador separado do serviço BioUSB | Fora do ZIP; 31.157.637 bytes, ProductVersion 1.0.2.0, FileVersion literal `$PRODUCT_VERSION`; bootstrap PE I386/NSIS, requer administrador; arquitetura do payload não determinada |

Não existe imagem de firmware identificada entre os 63 arquivos. A existência de `UpdateFirmware` é apenas capacidade de API. O firmware 1.6.4 pertence ao equipamento informado pelo operador; não foi consultado nesta auditoria. Não foi encontrado changelog local. As datas de compilação PE são metadados, não prova de data de distribuição ou autenticidade.

## 3. Comparativo de tamanhos, arquiteturas e hashes

Os valores seguintes são SHA-256 completos. Nas linhas de arquivos externos do SDK, **atual = novo**. A igualdade dos JARs torna desnecessário um diff de classes entre distribuições: suas entradas, bytecodes, assinaturas e constantes também são idênticas.

| Componente | Bytes | Arquitetura | SHA-256 |
|---|---:|---|---|
| ZIP novo | 16100857 | ZIP | `79be2fb2cb37f3212e7b0501bff60a1b9d736f02973dafc25599e843dd878deb` |
| CIDBio.jar (SDK, vendor, cache Maven e nos 3 pacotes) | 1255262 | Java + nativas | `1792f3c8aa359c244ac45049f7838642eaba661c731d8e60b1d72b7b19eae474` |
| JNA 4.5.1 (SDK, cache Maven e nos 3 pacotes) | 1440662 | Java + JNI | `fbc9de96a0cc193a125b4008dbc348e9ed54e5e13fc67b8ed40e645d303cc51b` |
| Externa `win64/libcidbio.dll` | 1622016 | x64 | `e9ddfff1f7476fe4039f08ec501bc22f8d0b0d8fbb4357a5a23dbef67a336702` |
| Externa `win32/libcidbio.dll` e cópias dos exemplos | 1622016 | x64 | `c3aa94c0552eaac441f4f815849f3f87e8de29ae7469562019abf64834b53f60` |
| Externa `win32_stdcall/libcidbio.dll` | 1488896 | x86 | `8f21741adb4f1fe9800f3caa21f593f4102ff2a911e2a33936c3fe21998e0a9d` |
| Embutida CIDBio.jar `win32-x86-64/cidbio.dll` | 1705984 | x64 | `76b4e5d43b69e5da3b7cfffc9ff3c575fc288f761fd00fe3abc89f1cd0333a5f` |
| Embutida CIDBio.jar `win32-x86/cidbio.dll` | 1350656 | x86 | `2c16b47b3dfb591bca438bf7cfcf56f7846bbae419bd861de174f623bc2f1cc2` |
| Embutida CIDBio.jar `linux-x86-64/libcidbio.so` | 517024 | Linux x64 | `86ba7b0b0261c5372ed7451fcfeecccc0265e51aa3c8db0860afb7ff88dc002a` |
| Embutida CIDBio.jar `linux-x86/libcidbio.so` | 515000 | Linux x86 | `5736a7d172237ee55b6b5cd2f049d797ce2679844db92ac5e7eb2279781a1ab7` |
| Embutida JNA `com/sun/jna/win32-x86-64/jnidispatch.dll` | 246272 | x64 | `0525f9e2db0146f7abcc8cd86cf4fb01721fad0d5c9a1806b5805bb789eb8c98` |
| Embutida JNA `com/sun/jna/win32-x86/jnidispatch.dll` | 207872 | x86 | `67059e9d04131cf85b41b881d214fc745d8e165859dadb7634114e7e96eb6e42` |
| BioUSB separado | 31157637 | Instalador x86 | `84fc18d4a0d5e484c61cd2133fcfa4f6a3b4264a97c1378b0e5d5467d5e52fae` |

### Diferenças estruturais entre variantes nativas

As DLLs externas das pastas `win32` e `win64` têm 1.130 exports nomeados cada, com os mesmos 38 nomes `CIDBIO_*` e os mesmos imports diretos: ADVAPI32.dll, KERNEL32.dll, msvcrt.dll e SETUPAPI.dll. Diferem em 8.268 bytes. A seção `.text` é idêntica (SHA-256 `248206b4b168d46d6073d90a23704a99e1c64da94b29ccc8b0f3372020af14fc`); há diferenças no cabeçalho e nas seções `.data`, `.rdata` e `.edata`. Isso não comprova equivalência funcional nem mudança no algoritmo biométrico. Os timestamps PE indicam builds em 17/12/2025; não há versão de produto nessas DLLs.

A DLL embutida x64 tem 1.206 exports nomeados, contra 1.130 nas externas; a embutida x86 tem 1.205 e a externa `win32_stdcall`, 1.181. Contagens incluem símbolos C++ e auxiliares, não apenas API pública. As nativas Windows embutidas têm os mesmos quatro imports de sistema acima. Não apareceu dependência direta de DLL redistribuível `VCRUNTIME`/`MSVCP` nesses módulos; imports indiretos, carregamento dinâmico e ambiente real continuam fora desta prova.

Foi conferida a presença dos **27 nomes de funções declarados em `CIDBio$CLibrary`** em cada uma das cinco candidatas Windows (três externas e duas embutidas): nenhum export requerido está ausente. Isso verifica disponibilidade de símbolos, não comprova equivalência de implementação nem a convenção de chamada em x86.

Há exports como `CIDBIO_CalibrateSensor`, `CIDBIO_CaptureRawImage`, `CIDBIO_EraseBoot` e `CIDBIO_FinalizeManufacturing` não expostos pelo wrapper Java auditado. **Não são autorização nem documentação suficiente para invocá-los.** A presença de calibração não comprova necessidade de calibrar nem uma solução para o defeito.

## 4. Integridade, assinaturas e procedência

- ZIP lido com `zipfile.ZipFile`; diretório central e descompressão/CRC de todas as entradas passaram (`testzip() == None`). Há 88 entradas, sendo 63 arquivos, sem nomes duplicados exatos.
- Comparação do conjunto completo de caminhos, normalizados sem distinção de maiúsculas como no Windows: 63/63, nenhum ausente ou adicional na extração nova. Conteúdo descomprimido e arquivo em disco coincidem byte a byte em todos eles. A grafia `Bin`/`bin` em três entradas não representa arquivo adicional no Windows.
- Todos os 63 correspondentes na pasta antiga coincidem. Único extra antigo: `example/java/src/Example/TesteIDBio.java`, SHA-256 `b25d74d24c6e84e0618728e6808390f988321f7ba797e6c5bacde98581efa62f`, fonte de diagnóstico local, não componente oficial do download.
- Todas as DLLs e EXEs externos do SDK novo retornaram `NotSigned` em `Get-AuthenticodeSignature`. Pela igualdade dos bytes, o resultado se aplica às cópias antigas correspondentes. O instalador BioUSB separado também retornou `NotSigned`.
- Os dois catálogos de driver, de bytes idênticos, retornaram `Valid`, assinados por **Controlid Comércio de Hardware e Serviços de Tecnologia Ltda**. Isso é evidência dos catálogos; não autentica todos os arquivos do ZIP nem substitui a verificação de associação INF/catálogo pelo Windows na instalação.
- Nenhum dos dois JARs possui entradas de assinatura `.SF`, `.RSA`, `.DSA` ou `.EC`. As DLLs Windows embutidas inspecionadas não têm tabela de certificado PE.
- O ADS `Zone.Identifier` do ZIP registra zona 3 e HostUrl `https://www.controlid.com.br/idbio/IDBIO_SDK.zip?utm_source=chatgpt.com`. É metadado local de origem, não assinatura. O endereço base é também divulgado no [guia rápido oficial](https://www.controlid.com.br/userguide/idbio.pdf).

Não foi localizado hash oficial publicado nas páginas oficiais consultadas. Não foi feito novo download para comparar com o ZIP local. A auditoria comprova igualdade e integridade estrutural, **não certifica independentemente a autenticidade de todo o pacote**. Ausência de assinatura não é evidência automática de adulteração.

## 5. Auditoria da integração Java/JNA

Referências locais: `NativeControlIdSdk.java`, `ControlIdSdk.java`, `ControlIdBiometricReader.java`, `ControlIdDiagnostic.java`, `TemplateDiagnostic.java`, `InterferenceDiagnostic.java` em `src/main/java/br/com/wadahouse/service/biometric/controlid/`; bytecode do CIDBio.jar por `javap -c -p`; headers C e wrapper `iDBio.hpp`.

### Contrato das operações solicitadas

`PBR` abaixo significa `PointerByReference`; `IBR`, `IntByReference`; `LBR`, `LongByReference`. Todos os retornos C das funções são `int32_t`, mapeados para `int` e depois `RetCode`.

| Operação | Contrato C / representação no wrapper Java | Avaliação estática |
|---|---|---|
| SetSerialCommPort | `const char*`; Java String → Memory → Pointer | Ordem correta; antes de Init; COM5 é ASCII |
| Init / Terminate | Sem argumentos | Chamadas corretas; estado global do wrapper |
| GetDeviceInfo | `char** version, serialNumber, model`; 3 PBR | Ordem correta; `version` é firmware, não versão nativa |
| GetParameter | `int32_t config, char** value`; int, PBR | Mapeamento correto |
| SetParameter | `int32_t config, const char* value`; int, Memory/Pointer | Mapeamento correto; adaptador operacional expõe escrita do buzzer, não configuração arbitrária |
| GetTemplateIDs | `int64_t** ids, uint32_t* len`; PBR, IBR, `getLongArray` | IDs de 8 bytes; cópia para `long[]`, depois FreeIDArray |
| GetTemplate | `int64_t id, char** t`; long, PBR | String copiada antes de FreeString |
| CaptureAndEnroll | `int64_t id`; Java long | Sem amostras ou callback intermediário na assinatura; aplicação delega ao equipamento |
| CaptureAndIdentify | `int64_t* id, int32_t* score, int32_t* quality`; LBR, IBR, IBR | Ordem e larguras corretas; retorno preservado em IdentifyResult |
| CaptureImageAndTemplate | `char** t, byte** image, uint32_t* width, uint32_t* height, int32_t* quality`; PBR, PBR, IBR, IBR, IBR | Ordem nativa correta; problema na propagação do retorno ao extrair apenas Template, detalhado abaixo |
| MatchTemplates | `const char* t1, const char* t2, int32_t* score`; 2 Memory/Pointer, IBR | Ordem correta; strings originais, sem reinterpretação dos bytes pelo WadaHouse |
| MatchTemplateByID | `int64_t id, const char* t, int32_t* score`; long, Memory/Pointer, IBR | Ordem correta, ID primeiro |

Os resultados Java são objetos montados após a chamada; não são structs JavaFX ou `JNA Structure` passados por valor. Logo, não se identificou problema de packing/alinhamento de struct nessas operações. `int64_t` corresponde ao `long` Java de 64 bits, **não** ao `long` C do Windows; o wrapper usa LBR, não `NativeLongByReference`. `uint32_t` é transportado por int de 32 bits: o sinal Java exigiria cuidado para valores acima de 2³¹−1, sem evidência dessa situação nos tamanhos de imagem/inventário examinados. Ponteiros são representados pelo JNA conforme a arquitetura da JVM.

`CIDBio$CLibrary` estende `com.sun.jna.Library` e usa `Native.loadLibrary("cidbio", CLibrary.class)` sem opções explícitas. É mapeamento C padrão; o header só define `STDCALL` quando `CALL_CONV_STDCALL` estiver definido. Não há prova de incompatibilidade de convenção em Windows x64. Uma DLL x86 stdcall não deve ser tratada como substituta automática para esse consumidor; no x86 é necessária validação específica de convenção, exports e JVM.

O enum Java possui MIN_VAR=1, SIMILIARITY_THRESHOLD=2, BUZZER_ON=4, TEMPLATE_FORMAT=5, ROTATION=6 e DETECT_TIMEOUT=7. Coincidem com os valores biométricos do header, apesar da grafia legada `SIMILIARITY`. O header também define parâmetros RFID/MIFARE 8–16 que esse enum não expõe; é diferença de cobertura da API, sem prova de prejuízo às chamadas biométricas. Códigos desconhecidos são convertidos pelo wrapper em ERROR_UNKNOWN, perdendo o inteiro original; relatos via essa API não devem ser chamados de captura integral do código numérico nativo.

### Strings, buffers e propriedade de memória

O wrapper aloca Memory com `String.length()+1`, usa `Pointer.setString(0, valor)` e lê `Pointer.getString(0)` sem encoding explícito. Copia strings, bytes e IDs antes de chamar respectivamente `CIDBIO_FreeString`, `CIDBIO_FreeByteArray` e `CIDBIO_FreeIDArray`. Os retornos dessas liberações são ignorados. Não se observou reutilização, pelo WadaHouse, de um Pointer já liberado: as saídas são String/arrays Java independentes. O comportamento interno da DLL e do firmware não pode ser provado por esse padrão de cópia.

**Limitação comprovada do wrapper:** comprimento UTF-16 não equivale ao tamanho codificado em bytes. Entradas não ASCII, especialmente caminhos de firmware, podem exceder o buffer sob encoding multibyte. COM5, Base64 e valores numéricos/ICS são ASCII e não demonstram esse defeito. `file.encoding=UTF-8` do console não é prova de `jna.encoding` explícito nem de preservação universal de textos. Nenhum template real foi acessado para esta auditoria.

As cópias/liberações ocorrem também após retornos de erro; ponteiros nulos geram valores vazios. Não há `finally` protegendo a liberação se a própria conversão Java lançar exceção. São fragilidades do wrapper do fornecedor, não evidência de corrupção dos templates ou de causa da falha relatada.

### Retorno perdido em CaptureImageAndTemplate — comprovado

O bytecode mostra esta sequência:

1. `CIDBio.CaptureImageAndTemplate()` recebe o código C e constrói `new ImageAndTemplate(retCode, ..., templateString, quality)`.
2. Esse construtor guarda o código no objeto externo, mas cria o interno por `new Template(templateString, quality)`.
3. O construtor `Template(String, int)` atribui `RetCode.SUCCESS`, independentemente do código C.
4. `NativeControlIdSdk.captureTemplate()` retorna `device.CaptureImageAndTemplate().getTemplate()`, descartando o objeto externo.

Assim, timeout/cancelamento/erro podem aparecer como SUCCESS no diagnóstico dessa captura. Verificação de conteúdo vazio ainda impede algumas comparações, mas não recupera o código original. Afeta os caminhos que usam `captureTemplate()`, incluindo `COMPARAR`, controles de captura e experimento de interferência. Os retornos de GetTemplate, MatchTemplates, MatchTemplateByID e CaptureAndIdentify não passam por essa extração e não têm esse defeito demonstrado. Não foi aplicada correção.

### Sessões, erros e concorrência

O leitor operacional reserva um proprietário por JVM (`OWNER`), usa worker único e rejeita novas operações quando ocupado. Configura porta antes de inicializar. Não adota WARNING_ALREADY_INIT; trata esse aviso como sessão ocupada e não encerra sessão alheia. O console direto também só entra no `try/finally` após Init SUCCESS. Isso é uma escolha conservadora, não erro por divergir do exemplo C#, que aceita avisos positivos.

CancelCapture é a exceção intencional de chamada concorrente à captura bloqueante; o código aguarda seu retorno antes de finalizar a operação. Terminate só ocorre após a operação ativa. Em encerramento incerto, o adaptador conserva a propriedade. Não há garantia pública de thread safety da biblioteca nas referências consultadas; existência de CancelCapture não demonstra correção de todas as intercalações de threads. A exclusão por JVM não impede BioUSB ou outro processo de disputar a porta.

`diagnostics()` faz consultas síncronas fora do worker do adaptador. Nos chamadores atuais, `StudentBiometricService.deviceDiagnostics()` usa a reserva exclusiva compartilhada, e `BiometricDeviceManager` faz handoff do monitor. Não foi demonstrada concorrência indevida nesse fluxo; o método isolado depende desse contrato externo.

PASSIVE é o padrão atual e bloqueia escritas de buzzer; MANAGED é opt-in e pode escrever/restaurar BUZZER_ON. O console `-ReadOnly` usa PASSIVE. A fase 4.4.2 substituiu sondagens por cancelamento pelo timeout natural. Portanto, não se atribui a falha ao buzzer ou ao monitor quando ela é reproduzida em sessão independente sem essas operações.

### JNA e Java 21

Os JARs empacotados correspondem ao material fornecido pelo fabricante; há JNI Windows AMD64. Classes major 50/52 são legíveis pelo Java 21. O JDK local inspecionado, sem carregar CIDBio, é Oracle Java 21.0.3+7-LTS-152, VM 64 bits. Isso demonstra compatibilidade de formato/arquitetura, **não certificação de toda a combinação Java 21 + JNA 4.5.1 + firmware 1.6.4**. Não foi localizada matriz oficial que certifique essa combinação; os manifests tampouco a oferecem. A antiguidade do JNA, por si só, não comprova causa nem autoriza atualização. É necessária comparação física controlada, mantendo inicialmente os componentes atuais.

## 6. Cadeia de carregamento das bibliotecas nativas

### Maven e executáveis existentes

`pom.xml` declara CIDBio 1.7.0 no repositório local `vendor/maven` com checksumPolicy fail, e JNA 4.5.1 explicitamente. Os SHA-1 auxiliares do repositório Maven servem ao transporte; a igualdade aqui foi medida com SHA-256. Não há cópia Maven das DLLs externas para dentro do executável; as nativas internas vêm no próprio CIDBio.jar. O executável Spring Boot preserva os JARs em `BOOT-INF/lib`.

Foram abertos como ZIP, sem executá-los:

| Executável existente | Bytes | SHA-256 |
|---|---:|---|
| `target/wadahouse-0.1.0-SNAPSHOT.jar` | 41295094 | `80487654e24c40fd8026b940761491ef2e6e220841339062e952d990be976857` |
| `target/diagnostic-controls-build-20261130/target/wadahouse-0.1.0-SNAPSHOT.jar` | 41246866 | `1420012d041aa693301723a17fc234c311698e9c349befe395d6dfc701362a9b` |
| `target/biometric-key-management-build-20261130/target/wadahouse-0.1.0-SNAPSHOT.jar` | 41264601 | `1bfc1220ddf4e506f5ddced93eef3cf827c22ef50bf122cd3c4e53179ee2b4db` |

Os três contêm CIDBio/JNA com os hashes da seção 3. Não se deduz que tenham o mesmo código WadaHouse nem que algum seja o artefato de um processo já aberto. A auditoria de código considera os fontes atuais; não foi certificado que todos os builds antigos contenham os mesmos controllers/diagnósticos.

### Aplicação e console

O README inicia a aplicação com `java -jar ...`, sem `jna.library.path`. Não há configuração dessa propriedade no código operacional ou arquivos `.run` consultados. O wrapper inicializa a interface nativa no primeiro acesso à `CLibrary.INSTANCE`, não ao simplesmente construir CIDBio.

`biometric-test/DiagnosticoIDBio.ps1` muda o diretório de trabalho para a raiz e passa explicitamente `-Djna.library.path=<raiz>/IDBIO_SDK/lib/C_C++/win64`, inclusive em `-ReadOnly`, `-Templates` e `-Buzzer`. Usa `PropertiesLauncher`, o JAR padrão e `loader.main` conforme o modo. Sem `-SkipBuild`, empacota antes de iniciar. Usa `JAVA_HOME/bin/java.exe` se configurado, ou `java` do PATH. Não altera PATH ou java.library.path. Não foi executado.

Há **duas resoluções independentes**:

1. JNA carrega `jnidispatch`: procura `jna.boot.library.path`, depois caminho de bibliotecas do sistema por System.loadLibrary (salvo `jna.nosys`), depois recurso de seu JAR, com possível extração temporária. `java.library.path` participa desse caminho JNI; não equivale a `jna.library.path`.
2. A interface CIDBio pede `cidbio` por nome. O bytecode JNA 4.5.1 verifica caminhos configurados, tenta abertura nativa, inclui caminhos da plataforma em fallback e, no Windows, também tenta o prefixo `lib` **antes** de extrair o recurso do classpath. Assim, `cidbio.dll` e `libcidbio.dll` são candidatos em etapas distintas. Uma cópia `cidbio.dll` encontrada antes pode prevalecer sobre a `libcidbio.dll` pretendida. Sem candidata externa carregável, pode extrair `win32-x86-64/cidbio.dll` do CIDBio.jar para diretório temporário (`jna.tmpdir`/temporário JNA), sujeita às opções de desempacotamento e ao classloader Spring Boot.

O Windows ainda resolve aberturas por nome e dependências conforme o ambiente do processo. Diretório de trabalho, diretório do executável Java, diretórios de sistema e PATH são relevantes; não se deve converter essa cadeia condicional em afirmação de caminho efetivamente usado. O bytecode contém o fallback `libcidbio`, portanto a diferença de nome **não prova** que o script ignora sua DLL externa.

Fontes primárias: [busca NativeLibrary no JNA 4.5.1](https://java-native-access.github.io/jna/4.5.1/javadoc/com/sun/jna/NativeLibrary.html) e [carregamento de jnidispatch](https://java-native-access.github.io/jna/4.5.1/javadoc/com/sun/jna/Native.html), confrontadas com o bytecode local.

No ambiente desta auditoria, JAVA_HOME, JAVA_TOOL_OPTIONS, JDK_JAVA_OPTIONS, _JAVA_OPTIONS e JNA_LIBRARY_PATH não estavam definidos. PATH inclui Java Oracle via `javapath`, diretórios Windows e ferramentas; não inclui a pasta do SDK. A busca não recursiva por `*cidbio*.dll`/`*jnidispatch*.dll` na raiz, diretórios do PATH e System32/SysWOW64 não encontrou cópias. Isso não cobre o disco inteiro, instalações de serviços, temporários, ambiente de outro usuário ou propriedades de JVMs existentes. O cache Maven local também contém JARs idênticos aos fornecidos. Não foi inspecionada a memória de nenhum processo, nem foram enumerados templates ou dados operacionais.

### Confirmar o módulo realmente carregado em execução futura

Após autorização para a sessão física, habilitar `-Djna.debug_load=true` e `-Djna.debug_load.jna=true` **na linha de comando daquela execução**, sem mudar os scripts atuais. Registrar também argumentos, Java absoluto, arquitetura, diretório de trabalho e propriedades `java.library.path`, `jna.library.path`, `jna.boot.library.path`, `jna.platform.library.path`, `jna.tmpdir` e `java.io.tmpdir` quando disponíveis. Logs de busca são evidência complementar.

Depois da primeira chamada SDK, enquanto o processo estiver vivo, obter o PID exato e consultar seus módulos por PowerShell 64 bits ou Process Explorer/ListDLLs. Exemplo apenas documental, **não executado nesta auditoria**:

```powershell
$sdkProcessId = 12345 # substituir pelo PID confirmado daquela sessão
(Get-Process -Id $sdkProcessId).Modules |
    Where-Object { $_.ModuleName -match 'cidbio|jnidispatch' } |
    ForEach-Object {
        $loadedModulePath = $_.FileName
        [pscustomobject]@{
            Module = $_.ModuleName
            AbsolutePath = $loadedModulePath
            SHA256 = if (Test-Path -LiteralPath $loadedModulePath) {
                (Get-FileHash -LiteralPath $loadedModulePath -Algorithm SHA256).Hash
            } else { 'Arquivo indisponível; capturar o carregamento com Process Monitor' }
        }
    }
```

Se faltar acesso aos módulos, usar ferramenta da mesma arquitetura e, quando necessário, elevação autorizada. Para temporários, capturar o caminho/hashing durante a vida do processo e correlacionar com eventos **Load Image** do Process Monitor. Não provocar nova inicialização pela ferramenta de observação. O hash é do arquivo correspondente ao módulo mapeado, não hash das páginas relocadas em memória; não substituir esse arquivo durante a medição. Registrar os dois módulos, inclusive `jnidispatch`. Comparar o hash com a seção 3. Um caminho em uma configuração, sozinho, não basta.

## 7. Descobertas relacionadas ao defeito biométrico

### Formação e comparação dos templates

O exemplo C# orienta três apresentações do mesmo dedo em CaptureAndEnroll; o header expõe separadamente MergeTemplates para três templates. Isso distingue cadastro de uma captura única. O algoritmo interno de fusão, critérios de aceitação e armazenamento do equipamento não são revelados pelos fontes distribuídos. Não há callback de aceitação por amostra no wrapper Java. O WadaHouse chama CaptureAndEnroll diretamente, sem substituir cadastro por captura única ou fusão própria.

A [referência C# oficial](https://www.controlid.com.br/docs/idbio-pt/4_csharp_reference/) descreve cadastro com três imagens, captura individual para extração, score de 0–20000 e qualidade de 0–100. ICS é formato proprietário padrão; ANSI/ISO simples são voltados à exportação. Os valores de configuração incluem MIN_VAR, limiar de similaridade (zero automático), rotação e timeout. Esses parâmetros têm efeitos distintos; qualidade não equivale ao score de identidade e score não é porcentagem de confiança. Não foi introduzido limiar próprio no WadaHouse.

Os headers locais confirmam as faixas de score/qualidade e as funções de comparação. A documentação descreve MatchTemplates entre duas representações e MatchTemplateByID contra um cadastro; igualdade binária de strings não é pré-condição para serem do mesmo dedo. Autocomparação pode testar decodificação/aceitação daquele conteúdo, mas não prova reconhecimento futuro ou titularidade. A [referência C oficial](https://www.controlid.com.br/docs/idbio-pt/2_c_reference/) também especifica propriedade/liberação dos buffers, configuração e consulta de firmware. Não há, nas referências inspecionadas, contrato suficiente sobre persistência de cada parâmetro após queda de alimentação, recalibração automática ou todos os estados internos.

### Relação com evidências anteriores

`docs/biometric-template-persistence.md` registra evidência **informada pelo operador**: três templates acessíveis com hashes estáveis, nove identificações ERROR_NOT_IDENTIFIED, nove capturas reportadas SUCCESS com qualidade 38–83 e nove comparações de cada método com ERROR_MATCHING e score zero. Esta auditoria não reabriu arquivos privados de amostras, chave ou banco para reproduzir os resultados. O novo relato do operador acrescenta falhas em sessão exclusiva, sem monitor e sem manipulação do buzzer.

Hashes estáveis demonstram estabilidade da representação exportada; não demonstram qualidade, compatibilidade do algoritmo ou integridade de todo o estado interno do sensor. A identidade das distribuições enfraquece a hipótese de download local divergente como explicação. A perda de retorno identificada exige cautela especial com os SUCCESS de captura individual já registrados, mas não invalida automaticamente os erros de identificação e matching nem prova que todas as capturas falharam.

`docs/phase4-4-automation-and-terminal.md` e o relatório 4.4.2 documentam travamento da operação seguinte após cancelar captura ociosa no firmware 1.6.4; o código atual usa timeout natural. É evidência local de outro comportamento, não um problema oficialmente reconhecido pelo fabricante nem prova da causa da perda de reconhecimento. Cancelamento, desconexão/reconexão USB e reinicialização de sessão devem ser variáveis separadas no experimento, sem misturá-las ao baseline.

Não foi encontrado boletim/changelog oficial sobre essa falha específica nas páginas consultadas. Não foram inferidas necessidade de calibração, corrupção do índice, perda de parâmetros ou defeito do firmware. Essas hipóteses dependem de observação física e confirmação do fabricante.

## 8. Ferramentas e exemplos oficiais disponíveis

Capacidades abaixo refletem **o que o exemplo entregue faz**, distinguindo APIs que permitiriam desenvolver um harness futuro.

| Ferramenta | Consultar cadastros | Identificar | Capturar sem cadastrar | Comparar templates | Consultar parâmetros sem escrever |
|---|---|---|---|---|---|
| C/C++: headers + iDBio.hpp | API para IDs e GetTemplate | API disponível | API disponível | Ambas as APIs disponíveis | API disponível; não há aplicativo de diagnóstico pronto |
| C# Windows Forms | UI lista IDs; não exporta conteúdo GetTemplate | Sim | CaptureImage, sem template na UI | Não há ação na UI inspecionada | GetParameter existe na UI, mas carregar configuração pode escrever por eventos |
| Java Main oficial | Não | Não | Não | Não | Não; apenas Init e GetErrorMessage |
| Delphi SCVBio | UI inspecionada não lista cadastros | Não na UI inspecionada | Sim, CaptureImageAndTemplate | MatchTemplates entre amostras | Não na UI inspecionada |
| VB6 | Lista IDs | Sim | CaptureImage | Não na UI inspecionada | Não na UI inspecionada |
| BioUSB separado | Não determinado | Não determinado | Não determinado | Não determinado | Não determinado; somente instalador auditado |

O SDK novo **não contém BioUSB**. O executável já presente no repositório é um instalador separado; não foi extraído nem executado e não foi presumido que seja console de diagnóstico. A [página do produto do fabricante](https://www.controlid.com.br/controle-de-acesso/idbio/) divulga BioUSB como executável de serviço, separadamente de SDK e firmware.

### Inicialização e efeitos colaterais

- Java Main: Init na entrada, nenhuma escrita explícita de parâmetro/cadastro no fonte; não chama Terminate. É apenas exemplo mínimo, insuficiente para uma bateria completa.
- C#: `Example_Load` chama Init e não grava parâmetros explicitamente. Porém `LoadAllConfig`, ao abrir a aba, atribui `minVarTrack.Value`, `chkAutomatic.Checked` e `chkBuzzer.Checked`; os eventos ValueChanged/CheckedChanged chamam SetParameter. Logo, **consultar a aba pode alterar parâmetros**, inclusive limiar e buzzer. Na montagem dos controles os valores iniciais são atribuídos antes de ligar esses eventos; não se demonstrou escrita já no construtor. Há ações explícitas de excluir todos, cadastrar, restaurar padrões e atualizar firmware.
- Delphi: funções inicializam/terminam a cada uso; a UI exibe template no memo após captura. Não foram encontradas escritas de configuração nos handlers de abertura da tela inspecionada; não é garantia sobre efeitos internos de Init na DLL.
- VB6: Form_Load chama InitDevice; existem ações de cadastro e DeleteAllTemplates. Não há justificativa para executar essas ações nesta investigação.
- BioUSB: efeitos da instalação/inicialização e conteúdo do serviço não determinados; não instalar para preencher essa lacuna durante a auditoria.

### Requisitos e impedimentos em outro Windows x64

Usar porta USB/driver virtual COM corretamente reconhecida, identificar a COM local (não presumir COM5), um único consumidor do dispositivo e permissões adequadas. O INF fornecido usa usbser do Windows; não foi determinada a versão do driver instalado nas máquinas. Instalação de driver/serviço fica fora desta entrega.

Para Java: JVM x64, CIDBio.jar, JNA 4.5.1 e resolução nativa auditável, com hashes iguais nas duas máquinas. Java 21 mantém o ambiente da aplicação; não há necessidade comprovada de mudar JVM. O Main oficial precisa compilação/execução futura e só testa inicialização; para cobrir operações será necessário um harness dedicado, ainda não criado.

Para C/C++: compilador/SDK Windows x64, headers e biblioteca AMD64, com loader/importação compatível e liberação de buffers conforme o contrato; não há `.lib` de importação nem `main` de teste no inventário. Um harness pode resolver exports dinamicamente ou preparar a ligação no ambiente de testes. Isso eliminaria Java/JNA como variável, mas continua usando o SDK/firmware do fabricante.

Para C#: .NET Framework compatível com alvo 4.6.1, Windows Forms, compilação **x64 explícita** para combinar com CIDBio.dll AMD64 e libcidbio.dll AMD64. O executável pronto tem PE I386 e CorFlags `0x20003` (ILONLY, 32BITREQUIRED e 32BITPREFERRED); junto com wrapper AMD64, não é um baseline x64 utilizável sem ajuste futuro do exemplo. Não basta Windows ser x64. A associação exata do binário compilado aos fontes não foi certificada.

Delphi e VB6 prontos são processos x86 acompanhados de libcidbio.dll x64, incompatíveis para carga no mesmo processo. Um experimento futuro requer reconstrução/seleção de componentes da mesma arquitetura e convenção. Não renomear/copiar cegamente `win32_stdcall` para contornar o problema: falta validar o ABI do consumidor. Delphi também depende das APIs Windows listadas em seus imports; VB6 requer runtime VB6. Não se recomenda esses executáveis como primeiro controle.

## 9. Problemas classificados por relevância

| Relevância | Situação | Evidência / consequência |
|---|---|---|
| Alta para validade do diagnóstico — comprovado | Retorno de CaptureImageAndTemplate perdido | Bytecode ImageAndTemplate/Template + NativeControlIdSdk; pode apresentar SUCCESS interno após erro externo; não explica sozinho a identificação direta |
| Alta para comparabilidade — risco comprovadamente possível | Nativas embutidas e externas diferentes; caminho carregado não medido | Hashes diferentes no mesmo pacote; JVMs/processos podem usar variantes distintas |
| Alta para uso dos exemplos — comprovado | `win32` x64; executáveis x86 com DLLs x64; C# flags 32 bits | Metadados PE/CLR; impede tratar o exemplo pronto como controle independente confiável |
| Média — limitação comprovada do fornecedor | Alocação de strings por caracteres em vez de bytes | Bytecode Memory(length+1)/setString; relevante a entradas multibyte, sem nexo provado com Base64 ASCII |
| Média — efeito de UI comprovado por fonte | Aba C# de configurações pode escrever ao carregar valores | LoadAllConfig → eventos → SetParameter; contamina baseline de consulta |
| Média — lacuna de observabilidade | Versão nativa sem metadado, versão Java exibida fixa, códigos desconhecidos viram ERROR_UNKNOWN | Não confundir rótulo SDK 1.7.0 com identificação/hash da DLL |
| Média — não verificado em runtime | Thread safety da DLL, JNA 4.5.1/Java 21, disputa entre processos, firmware/sensor | A inspeção de ABI não certifica estabilidade física |
| Baixa — documentação incompleta | README placeholder; exemplos heterogêneos; sem changelog/firmware local | Exige confirmação pontual do fabricante, não substituição especulativa |

Nenhuma dessas classificações estabelece causa definitiva do defeito biométrico. Não foi encontrada divergência entre os arquivos correspondentes que sustente substituir o SDK pelo novo download.

## 10. Limitações da auditoria

Somente leitura de arquivos e inspeção estática, além da criação deste relatório. Nenhum JAR de fornecedor foi executado; `javap` desassemblou classes sem inicializá-las. Nenhuma DLL/EXE do download foi carregada ou executada. `java -version` foi usado apenas para identificar o JDK local. Não houve conexão serial, chamada SDK, teste físico, consulta a templates reais, banco ou chave, atualização, instalação, empacotamento ou execução de testes de aplicação.

Não se confirmou a DLL de processos existentes, o driver instalado, o firmware atual por consulta, a situação USB de outra máquina, algoritmos proprietários, semântica completa do firmware, payload do BioUSB ou autenticidade independente do ZIP. Imports PE são os diretos; exports não revelam tipos completos nem garantem comportamento. Os fontes auditados podem diferir de builds antigos em execução. Ausência de incompatibilidade comprovada não certifica a combinação em runtime.

Não houve mudança de interface; validação visual nas três resoluções não se aplica. Testes de serviços/JavaFX e Maven verify/package não foram executados, pois não houve implementação e o pedido restringe a entrega à auditoria, preservando os artefatos atuais.

## 11. Recomendações e procedimento para duas máquinas

Procedimento futuro, **não executado nem autorizado implicitamente por este relatório**. Fazer sessões assistidas com o mesmo leitor e dedo de teste, preservar 900001 e todos os cadastros. Usar instalação/banco isolados caso um fluxo dependa do WadaHouse; preferir primeiro leitura direta sem banco. Não mudar firmware, parâmetros, cadastro, driver ou componentes para tentar corrigir durante o baseline.

1. **Preparar comparação A/B.** Registrar Windows/build, JVM e arquitetura, distribuição/hash dos JARs, DLLs, driver da porta, firmware/modelo retornados, porta COM e condição inicial USB. Copiar somente os componentes necessários ao ambiente de teste autorizado, sem substituir a instalação funcional. Manter a mesma distribuição e as mesmas variantes nas duas máquinas. Registrar qualquer serviço BioUSB em uso; não instalar/desinstalar ou pará-lo automaticamente. Garantir exclusividade antes da sessão.
2. **Identificar os módulos.** Capturar os caminhos absolutos e SHA-256 de cidbio/libcidbio e jnidispatch pelo procedimento da seção 6. Se as máquinas carregarem nativas diferentes, a comparação ainda não controla software. A aplicação sem propriedade e o script com pasta externa são duas configurações distintas: medir ambas em sessões separadas, não presumir equivalência.
3. **Baseline de consulta.** No harness autorizado, executar SetSerialCommPort → Init → GetDeviceInfo → GetParameter dos seis parâmetros biométricos. Registrar retornos e valores, sem SetParameter. Só consultar IDs/templates de teste com autorização específica do operador, sem divulgar seu conteúdo; registrar tamanho/hash quando autorizado. Não abrir a aba C# de configuração para esse baseline.
4. **Comparação sem nova gravação.** Com o mesmo conteúdo autorizado em memória, executar autocomparação, comparação de duas capturas do mesmo dedo, controle com dedos distintos, comparação contra cadastro por ambos os métodos e CaptureAndIdentify. Registrar retorno numérico/simbólico, score, qualidade, duração, dedo orientado e ID esperado. Para CaptureImageAndTemplate, observar **o retorno externo original**, não somente Template.getRetCode. Não usar o diagnóstico atual como prova desse retorno até uma alteração separada e autorizada ou harness que o preserve. Não gravar imagens/templates em logs; hashes/amostras dependem do escopo autorizado.
5. **Controle independente.** Priorizar harness C/C++ x64 para isolar JNA, usando os mesmos exports/ABI e liberação de buffers. Como alternativa, preparar exemplo C# x64, evitando a aba que escreve. São preparações futuras; o pacote não fornece um executável completo, somente leitura, já validado. O Java Main oficial pode checar Init, mas não substitui a bateria acima. Usar o mesmo hash de DLL nas duas máquinas e entre controles sempre que tecnicamente viável; registrar diferenças inevitáveis.
6. **Separar condições.** Executar primeiro sem cancelamentos, usando timeout natural. Depois, se autorizado, avaliar término/reabertura de sessão, transferência USB entre máquinas e interrupção de alimentação como condições separadas, anotando fronteiras e consultando os mesmos parâmetros antes/depois. Não cadastrar de novo entre A e B, não recalibrar e não ajustar limiar/rotação/timeout. Ordem A→B→A ajuda a distinguir máquina de efeito acumulado/tempo, mas o próprio transporte USB reinicia alimentação e é uma variável que deve constar do registro.
7. **Encerrar e interpretar.** Terminate após retorno da operação ativa; não sobrepor processos ou cancelar repetidamente captura travada. Interromper a bateria se a liberação nativa não for confirmada. Se o defeito acompanhar o leitor em A/B com mesma DLL e também C/C++, isso fortalece hipótese fora do WadaHouse/JNA, sem provar firmware versus hardware. Se depender de variante nativa ou apenas do consumidor Java, focar essa diferença. Enviar ao fabricante metadados, hashes e sequência mínima, sem dados biométricos pessoais.

Solicitar à Control iD: identificação/versionamento das nativas embutidas versus externas, pacote coerente x64 e x86, hash oficial, compatibilidade Java 21/JNA, contrato de concorrência/CancelCapture, propagação de erro em ImageAndTemplate, persistência de parâmetros e procedimento suportado de diagnóstico do sensor. Não enviar mensagem ao fabricante nesta entrega.

## 12. Verificações realizadas e preservação do repositório

Ferramentas usadas: PowerShell (`Get-Content`, `Get-Item`, `Get-FileHash`, `Get-AuthenticodeSignature`), `rg`, Git, Python padrão (`zipfile`, `hashlib`, `struct`, `pathlib`, `subprocess`) e `C:/Program Files/Java/jdk-21/bin/javap.exe -classpath <JAR> -c -p <classe>`. Não estavam no PATH javap/jar/dumpbin/objdump/llvm-readobj; foi localizado o javap do JDK e feita leitura PE/CLR/ELF diretamente, sem instalar ferramentas. Inspeções do ZIP/JAR e dos executáveis foram leitura de bytes, não execução.

Foram inspecionadas CIDBio, CLibrary, ImageAndTemplate, Template, ConfigParam, RetCode e partes de NativeLibrary do JNA. Inventário e hashes cobrem todos os arquivos das duas raízes; comparação descompactada validou todas as entradas de arquivo do ZIP. Os comandos incluíram `git status --short`, `git diff --stat`, `git rev-parse HEAD`, `Get-AuthenticodeSignature` para todos os DLL/EXE/CAT externos novos e BioUSB, `ZipFile.testzip()` e leitura dos JARs dentro dos três executáveis.

Estado inicial: nenhum arquivo rastreado modificado; apenas `?? IDBIO_SDK.zip` e `?? IDBIO_SDK_04-12-2026/`. Estado final esperado e conferido ao concluir: os mesmos itens mais este relatório não rastreado; nenhum arquivo existente alterado. Não houve git add/commit, inclusão de binários novos, remoção, correção operacional, alteração de pom/script ou geração de executável. Os binários antigos já rastreados foram apenas lidos; sua presença anterior não autorizou adicionar o material novo.

As fontes oficiais online foram consultadas em 04/12/2026: links junto às afirmações correspondentes. O pacote local não contém a documentação completa. Uma tentativa de localizar referência Java em `5_java_reference/` não retornou página utilizável; as conclusões Java se apoiam no JAR local e nos headers, não em documentação presumida.

## Apêndice A — Inventário integral comparado

Nas linhas seguintes, o caminho é relativo a cada uma das duas raízes do SDK. `Igual` significa mesmo tamanho e SHA-256 nas duas distribuições e correspondência com o conteúdo do ZIP. Versão, arquitetura e finalidade por família estão na seção 2; arquivos de texto/fontes/configuração não têm arquitetura executável. DLLs sem versão de recurso não receberam versão presumida. Os arquivos `.so` de 14/18 bytes são representações de links simbólicos Linux no ZIP, não bibliotecas ELF utilizáveis por si mesmas após extração Windows.

| Caminho em ambas as raízes | Bytes | SHA-256 atual = novo | Comparação |
|---|---:|---|---|
| `doc/README.txt` | 26 | `8c009c998a1779dca2ac5e468a961761f968c18eb084d8f439886f0483437295` | Igual |
| `example/C#/App.config` | 180 | `52f9f5fc31a218c922b0283abf04c9dc1d2c1f8df357eebeed5cf524a7024631` | Igual |
| `example/C#/bin/CaptureExample.exe` | 28672 | `3b8de338619c98f43cfadb314d8c5d94cd109d7b4bde77c3fbd57f9c67c24054` | Igual |
| `example/C#/bin/CIDBio.dll` | 10240 | `18243ec4f43820cb50119d3c803ae2a66698f4f121105ed1561bf8af9e055d8c` | Igual |
| `example/C#/bin/debug/CaptureExample.exe` | 28672 | `3b8de338619c98f43cfadb314d8c5d94cd109d7b4bde77c3fbd57f9c67c24054` | Igual |
| `example/C#/bin/libcidbio.dll` | 1622016 | `c3aa94c0552eaac441f4f815849f3f87e8de29ae7469562019abf64834b53f60` | Igual |
| `example/C#/CIDBio.dll` | 10240 | `18243ec4f43820cb50119d3c803ae2a66698f4f121105ed1561bf8af9e055d8c` | Igual |
| `example/C#/Example.cs` | 14369 | `87d0656451b9297188cd53358a69c8979f1815fad83c06d0db31d425fc760281` | Igual |
| `example/C#/Example.csproj` | 3891 | `2b67f30403b6116f57f6c8f58925182dd91c2c3f63540a86ca44d78b56d05022` | Igual |
| `example/C#/Example.Designer.cs` | 27486 | `eab1463c5929b9a0a01853635e107ed55d8ac454b49197edcc442503d0395a71` | Igual |
| `example/C#/Example.resx` | 6102 | `2c6adec90d9aba5c7a30afb016ae226b3a244672abd34fc9b561e1b6bff2bda8` | Igual |
| `example/C#/libcidbio.dll` | 1622016 | `c3aa94c0552eaac441f4f815849f3f87e8de29ae7469562019abf64834b53f60` | Igual |
| `example/C#/Program.cs` | 517 | `3e2f9d97f4f2ccb84cde7e721a2d0661a70ef88bc9842101a0108593ff1b604c` | Igual |
| `example/C#/Properties/AssemblyInfo.cs` | 1399 | `6f17b0e9d3644ad1a3184a2b389d49c7edd5b9c0706562fe44bbd6a70bc06d3e` | Igual |
| `example/C#/Properties/Resources.Designer.cs` | 2794 | `98d747a58c909b8233e447b56eb9d51551cb984dff2e4f015add38c39bc91e62` | Igual |
| `example/C#/Properties/Resources.resx` | 5496 | `4e124f5a7694ffe813c60601b1b73c53e47536b1f1c0e798d4d55bfc2ca3774f` | Igual |
| `example/C#/Properties/Settings.Designer.cs` | 1071 | `874af8a8900a39d29e6da64f3765a468cc1fc7abbbfabed86c5a874274fd38d1` | Igual |
| `example/C#/Properties/Settings.settings` | 242 | `baba99193fc1787141063b135424b476ff4151beb833883fcb594631f17c0147` | Igual |
| `example/Delphi/Bin/libcidbio.dll` | 1622016 | `c3aa94c0552eaac441f4f815849f3f87e8de29ae7469562019abf64834b53f60` | Igual |
| `example/Delphi/Bin/SCVBio.exe` | 18879669 | `87689d2468c026210a07db03eea37a6c5ebdd1868adab2bf080b49051ccebc11` | Igual |
| `example/Delphi/ControliD.pas` | 12546 | `0987b419263c93226060eba64b25135c6d80a3556ffb6a34cfe54aa5f8907768` | Igual |
| `example/Delphi/LEIA ME.txt` | 335 | `ce24db3bd78de9e33155390dd74440d07e6dc2ec1d1cd910dcaeaa96387b7f0c` | Igual |
| `example/Delphi/libcidbio.dll` | 1622016 | `c3aa94c0552eaac441f4f815849f3f87e8de29ae7469562019abf64834b53f60` | Igual |
| `example/Delphi/SCVBio.dpr` | 316 | `3f372e4390fc21a3277f4bef7280112ad33a1dc81de04a1115227501cd008efe` | Igual |
| `example/Delphi/SCVBio.dproj` | 41756 | `9bd3f48075cc73323de8e7dae7bfbf5e7d32d7ecb62e7c4714955689ebcc2a97` | Igual |
| `example/Delphi/SCVBio.res` | 59508 | `fd89395458fed77bd416991c4694ee07edac32ddf560ab7d4524c4fc537721d6` | Igual |
| `example/Delphi/SCVBio_project.tvsconfig` | 72 | `171597ae23c0ca0dc6f86712ed68ec4c2bcd06e5df9fd574e986a1306a6c0956` | Igual |
| `example/Delphi/SCVBioControlID.pas` | 2760 | `99c2699177c32b78b33aca6784f44d063e8e336a4e3a1a8f5c5a09857c50d766` | Igual |
| `example/Delphi/uCaptura.dfm` | 3142 | `36f32958f5021b8f140b6c3e3c7d865f4105eaa4611d384ce2d57f88bea77e39` | Igual |
| `example/Delphi/uCaptura.pas` | 2879 | `979a54d409fb0ae4d4be7f2767fa4440444c4e790a692e9bad8acc9ae5e6e0a6` | Igual |
| `example/java/CIDBio.jar` | 1255262 | `1792f3c8aa359c244ac45049f7838642eaba661c731d8e60b1d72b7b19eae474` | Igual |
| `example/java/jna-4.5.1.jar` | 1440662 | `fbc9de96a0cc193a125b4008dbc348e9ed54e5e13fc67b8ed40e645d303cc51b` | Igual |
| `example/java/src/Example/Main.java` | 345 | `2321b86906b05a6b53b290eece3ccb9a7423de2e1869b75ec437de8ccffc1eb5` | Igual |
| `example/VB6/idbio.bas` | 1929 | `afd60b3691f7657828261b1b741f713498a0740d3db15f81bfd3965933dfe293` | Igual |
| `example/VB6/iDbio.frm` | 21121 | `048984b5478ef29b9ef9415295ae484e97ca587e710c62b341e0dab51a5fa46b` | Igual |
| `example/VB6/iDBio_Exemplo.exe` | 45056 | `4e17d4611ce46313c309eafa7baf9feec0ebf7051c0bc806412a6df9d0bf29f1` | Igual |
| `example/VB6/libcidbio.dll` | 1622016 | `c3aa94c0552eaac441f4f815849f3f87e8de29ae7469562019abf64834b53f60` | Igual |
| `example/VB6/Project1.vbp` | 807 | `7c556ada10f200d458cc6792396b224290175b80bf3363399a43ec17e8f59b4b` | Igual |
| `example/VB6/Project1.vbw` | 90 | `f30cd5465bf1ac3696a5c633f8a5b39efa81cc25d5c7fcf28dee3624d6ec81c1` | Igual |
| `example/VB6/RestosVB6.vb` | 5566 | `a46dd7a4dcdca38ffae36e7318b710ce0c1f0dc42678c0d81e02aa069544ad21` | Igual |
| `example/VB6/update_lib.sh` | 49 | `0adce2c5b5b6f6b2c001c9ed43fd07d2d157729033ddb2da10dfb27468240a03` | Igual |
| `lib/android/idbio-release.aar` | 57777 | `0c6e2e0661353e2ab29e757f29f194e8a1c38611793dc61984c1d165f6b304d3` | Igual |
| `lib/C#/CIDBio.dll` | 10240 | `18243ec4f43820cb50119d3c803ae2a66698f4f121105ed1561bf8af9e055d8c` | Igual |
| `lib/C#/libcidbio.dll` | 1622016 | `c3aa94c0552eaac441f4f815849f3f87e8de29ae7469562019abf64834b53f60` | Igual |
| `lib/C_C++/include/cidbioconf.h` | 4435 | `12d5d2020e24fcea59501239fbea0287a8021cbd9e5508f45a84d30bd3198151` | Igual |
| `lib/C_C++/include/cidbiolib.h` | 10076 | `be056b3c6024521eddbc7bd7bbee3fc7f72a896f385159b19d86427210463121` | Igual |
| `lib/C_C++/include/iDBio.hpp` | 6491 | `c55b1befff96636ed421f8f080bb1930b9b726ccdc08782a0675b8dfce39c09f` | Igual |
| `lib/C_C++/linux_i386/libcidbio.so` | 14 | `04703c494bd42837f9421badf0af948533b3a5c7d4a0a060416b84a821c8764c` | Igual |
| `lib/C_C++/linux_i386/libcidbio.so.0` | 18 | `bef261959d979dfcb1f8f915fa1e03bbd33526ae9715199703d4efea4f5bd7f9` | Igual |
| `lib/C_C++/linux_i386/libcidbio.so.1.4.3` | 613264 | `80c36cbb978bcb29c062ce25382fd5d0a95d9e053eb9ab409bb656b6ca5262a6` | Igual |
| `lib/C_C++/linux_x64/libcidbio.so` | 14 | `04703c494bd42837f9421badf0af948533b3a5c7d4a0a060416b84a821c8764c` | Igual |
| `lib/C_C++/linux_x64/libcidbio.so.0` | 18 | `bef261959d979dfcb1f8f915fa1e03bbd33526ae9715199703d4efea4f5bd7f9` | Igual |
| `lib/C_C++/linux_x64/libcidbio.so.1.4.3` | 574336 | `144dbcf642482b73938e402f4c164a98f31b30bd9962988475c9fb421c3bfa42` | Igual |
| `lib/C_C++/win32/libcidbio.dll` | 1622016 | `c3aa94c0552eaac441f4f815849f3f87e8de29ae7469562019abf64834b53f60` | Igual |
| `lib/C_C++/win32_stdcall/libcidbio.dll` | 1488896 | `8f21741adb4f1fe9800f3caa21f593f4102ff2a911e2a33936c3fe21998e0a9d` | Igual |
| `lib/C_C++/win64/libcidbio.dll` | 1622016 | `e9ddfff1f7476fe4039f08ec501bc22f8d0b0d8fbb4357a5a23dbef67a336702` | Igual |
| `lib/java/CIDBio.jar` | 1255262 | `1792f3c8aa359c244ac45049f7838642eaba661c731d8e60b1d72b7b19eae474` | Igual |
| `lib/java/jna-4.5.1.jar` | 1440662 | `fbc9de96a0cc193a125b4008dbc348e9ed54e5e13fc67b8ed40e645d303cc51b` | Igual |
| `VERSION_1.7.0` | 0 | `e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855` | Igual |
| `windows_driver/controlidbio.cat` | 9915 | `18308a77b4f6d5323f808aa06c2c038da944743f403026722dac9cbc30ca95c1` | Igual |
| `windows_driver/controlidbio.inf` | 2474 | `2b49cdae03d06b33a98070e0c1b6c4ab103972da990027db4e783036c4350861` | Igual |
| `windows_driver/controlididproxusb.cat` | 9915 | `18308a77b4f6d5323f808aa06c2c038da944743f403026722dac9cbc30ca95c1` | Igual |
| `windows_driver/controlidProxUSB.inf` | 2504 | `4f5abdec240f588ded5b8b2df2539129726566b34eeddfadac96f4570a075b93` | Igual |
