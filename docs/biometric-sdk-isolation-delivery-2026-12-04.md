# Correção e isolamento experimental do SDK biométrico — 04/12/2026

Referência: [auditoria do SDK](biometric-sdk-audit-2026-12-04.md). Branch: `codex/biometric-sdk-isolation-2026-12-04`.

## Resultado e preservação

Foi corrigida a perda do retorno externo de `CaptureImageAndTemplate`, sem modificar o wrapper do fabricante. Foram entregues consoles experimentais Java e C++ x64 somente de leitura, com seleção das três variantes auditadas, verificação de arquitetura/hash e identificação da DLL carregada antes da primeira função SDK. O C++ independe de WadaHouse, Java, JNA e SQLite. Os dois instrumentos agora conduzem baterias sequenciais com estados explícitos, seleção numerada de dedos, quantidade validada e consolidação de resultados; este complemento integra a mesma entrega.

**Não houve teste físico, abertura de porta do leitor ou execução das DLLs oficiais nesta entrega.** Os sete templates existentes, parâmetros, firmware, drivers, banco operacional e chave não foram consultados ou modificados. BUZZER_ON aparece apenas como consulta nos novos consoles; nenhuma escrita foi implementada. Os testes usam mocks Java ou a DLL própria `idbio-fake.dll`, sem hardware.

Não há conclusão de que a perda de reconhecimento foi resolvida. A única correção comprovada é a propagação de retorno. O carregamento das variantes oficiais, a identificação efetiva de seus módulos nas duas máquinas e o reconhecimento físico permanecem para sessões futuras assistidas.

Estado inicial do Git: nenhum rastreado modificado; somente ZIP novo, extração nova e relatório anterior não rastreados. A auditoria foi registrada na branch dedicada antes da implementação. O ZIP e a extração continuam fora do Git. Comparação final dos 63 arquivos oficiais nas duas pastas e contra o ZIP confirmou os mesmos bytes da auditoria; o ZIP conserva SHA-256 `79be2fb2cb37f3212e7b0501bff60a1b9d736f02973dafc25599e843dd878deb`. Não foram modificados `pom.xml`, `DiagnosticoIDBio.ps1`, JARs/DLLs originais, FXML ou CSS. Nenhuma ferramenta de compilação foi instalada.

## Correção da captura e consumidores

`NativeControlIdSdk.captureTemplate()` lê agora o `RetCode` externo e cria um resultado Java com esse código. Se o externo divergir do interno, emite aviso contendo **ambos os códigos**, sem conteúdo biométrico. Um erro externo descarta template/qualidade para os consumidores, mesmo que o objeto interno diga SUCCESS. Sucesso sem conteúdo utilizável conserva o código externo, mas devolve template vazio e qualidade −1. Não há limiar novo de qualidade ou similaridade.

Os consumidores existentes (`ControlIdDiagnostic`, `TemplateDiagnostic`, `InterferenceDiagnostic`) recebem o código corrigido pela fronteira comum. Seus bloqueios de comparação por erro/conteúdo vazio continuam válidos. O novo `ReadOnlySdkExperiment` também impede comparações e segunda captura dependentes de uma primeira captura malsucedida. Não foram reimplementadas regras acadêmicas ou de persistência.

O contrato continua retornando `CIDBio.Template` ao consumidor, porém construído pelo adaptador com o código externo; não se confia no código interno do fornecedor. O retorno numérico bruto desconhecido ainda pode ser convertido pelo wrapper Java em ERROR_UNKNOWN: para preservar esse inteiro existe o controle C++ independente.

## Instrumentos e arquivos

| Arquivo / grupo | Finalidade |
|---|---|
| `src/main/java/br/com/wadahouse/service/biometric/controlid/NativeControlIdSdk.java` | Correção da captura; construtor injetável para teste sem SDK nativo |
| `IsolationDiagnostic.java`, no mesmo pacote | Entrada experimental, cópia privada, hash/AMD64, carga explícita e bloqueio antes da sessão |
| `NativeLibraryEvidence.java`, no mesmo pacote | PID, Java absoluto, versão/arquitetura, diretório, propriedades e módulos reais do processo |
| `ReadOnlySdkExperiment.java` e `DiagnosticBatch.java`, no mesmo pacote | Sessão sem banco, máquina de estados, configuração e consolidação das seis baterias de leitura |
| `ControlIdDiagnostic.java`, `TemplateDiagnostic.java`, `InterferenceDiagnostic.java`, no mesmo pacote | Integração das baterias nos modos de leitura e validação estrita da interferência sem repetição de escrita |
| `biometric-test/DiagnosticoIsoladoIDBio.ps1` | Uma JVM independente por variante; não compila nem inicia um segundo consumidor |
| `biometric-test/ObservarBibliotecasIDBio.ps1` | Observação de processo já aberto, incluindo a interface gráfica, sem sessão SDK adicional |
| `biometric-test/PrepararVarianteIDBio.ps1` | Cópia/extração privada, validação SHA-256 e PE AMD64; não carrega a DLL |
| `biometric-test/DiagnosticoNativoIDBio.ps1` | Seleção e execução do console C++ |
| `biometric-test/EmpacotarDiagnosticoNativo.ps1` | Distribuição portátil sem componentes do fornecedor ou mocks |
| `biometric-test/native/idbio-diagnostic.cpp`, `diagnostic-batch.hpp` | Console Windows x64, API C dinâmica, códigos originais, buffers RAII e estados/estatísticas de baterias |
| `biometric-test/native/{CMakeLists.txt,build.cmd}` | Compilação com ferramentas instaladas, headers oficiais intactos e dependência explícita do cabeçalho de baterias para MSVC localizado |
| `biometric-test/native/{fake-sdk.cpp,test.ps1}` | DLL simulada e bateria sem hardware |
| `biometric-test/native/PORTABLE.txt` | Instruções incluídas no pacote portátil |
| `src/test/java/.../controlid/{NativeControlIdSdkTest,NativeLibraryEvidenceTest,ReadOnlySdkExperimentTest,DiagnosticBatchTest}.java` | Regressões novas da correção e do experimento |
| `README.md` e este relatório | Acesso aos comandos, evidências e limitações |

Os scripts legados mantêm seus comportamentos, inclusive cadastro/restauração em alguns modos. **Para este protocolo, usar as novas entradas isoladas.** A aplicação operacional conserva seleção nativa e configuração anteriores; não foi imposto o seletor experimental à interface gráfica.

## Seleção das três variantes

Os nomes são identificadores experimentais, não versões oficiais. Todos os arquivos selecionados devem ser AMD64.

| Variante | Origem oficial | SHA-256 esperado |
|---|---|---|
| EXTERNAL_WIN64 | `lib/C_C++/win64/libcidbio.dll` | `e9ddfff1f7476fe4039f08ec501bc22f8d0b0d8fbb4357a5a23dbef67a336702` |
| EXTERNAL_WIN32_X64 | `lib/C_C++/win32/libcidbio.dll` | `c3aa94c0552eaac441f4f815849f3f87e8de29ae7469562019abf64834b53f60` |
| EMBEDDED_X64 | `CIDBio.jar!/win32-x86-64/cidbio.dll` | `76b4e5d43b69e5da3b7cfffc9ff3c575fc288f761fd00fe3abc89f1cd0333a5f` |

Cada invocação cria cópia privada chamada `cidbio.dll`, sem substituir originais, escrever em diretórios Windows ou alterar PATH global. Cópias são mantidas para evidência e não removidas enquanto mapeadas. Não usar múltiplas invocações simultâneas.

### Java

Executar na raiz, somente durante futura sessão autorizada:

```powershell
.\biometric-test\DiagnosticoIsoladoIDBio.ps1 -Variant EXTERNAL_WIN64 -Port COM5
.\biometric-test\DiagnosticoIsoladoIDBio.ps1 -Variant EXTERNAL_WIN32_X64 -Port COM5
.\biometric-test\DiagnosticoIsoladoIDBio.ps1 -Variant EMBEDDED_X64 -Port COM5
```

Executar **uma linha por vez**, encerrando a sessão anterior com SAIR e conferindo Terminate. O script usa o JAR padrão já empacotado; não há build implícito. Aceita `-SdkDirectory <pasta>` e `-JavaExecutable <java.exe absoluto>`; o padrão do Java aponta ao JDK 21 local, sem atualizar a JVM. EMBEDDED_X64 é extraída do CIDBio.jar do **classpath da JVM**, não de um arquivo externo indicado por SdkDirectory.

Antes de qualquer função `CIDBIO_*`, a entrada Java:

1. Valida Windows/JVM 64 bits, copia a DLL e confere AMD64/SHA-256.
2. Configura caminho privado e debug do JNA; registra ambiente, PID e executável Java.
3. Carrega o caminho absoluto e exige que a resolução por nome `cidbio` aponte ao mesmo arquivo.
4. Inicializa a interface `CIDBio$CLibrary` do fornecedor, o que carrega o binding **sem chamar Init ou configurar a porta**.
5. Enumera os módulos dessa JVM por PowerShell 64 bits e confirma um único CIDBio com caminho/hash exatos, além de `jnidispatch` x64 do JNA 4.5.1 pelo SHA-256 `0525f9e2db0146f7abcc8cd86cf4fb01721fad0d5c9a1806b5805bb789eb8c98`.
6. Somente então abre o console e permite SetSerialCommPort/Init. Falha de observação, hash, duplicidade ou caminho impede a sessão.

O JNA conserva seus mecanismos internos de busca, mas não há aceitação silenciosa de outra DLL: caminho absoluto, resolução por nome, binding real do fornecedor e módulos do sistema precisam concordar. Os logs de debug complementam essa verificação. Os arquivos extraídos temporariamente pelo JNA são identificados pelo caminho/hash do módulo, inclusive quando o nome é gerado. O código calcula hash dos arquivos dos módulos enumerados para localizar também `jnidispatch` pelo conteúdo conhecido.

### C++

Na raiz, durante futura sessão autorizada:

```powershell
.\biometric-test\DiagnosticoNativoIDBio.ps1 -Variant EXTERNAL_WIN64 -SdkDirectory C:\SDK\IDBIO_SDK -Port COM5
.\biometric-test\DiagnosticoNativoIDBio.ps1 -Variant EXTERNAL_WIN32_X64 -SdkDirectory C:\SDK\IDBIO_SDK -Port COM5
.\biometric-test\DiagnosticoNativoIDBio.ps1 -Variant EMBEDDED_X64 -SdkDirectory C:\SDK\IDBIO_SDK -Port COM5
```

Cada invocação inicia processo independente. O preparador extrai EMBEDDED_X64 de `SdkDirectory/lib/java/CIDBio.jar`. O executável valida variante/hash/PE e usa `LoadLibraryExW` com caminho absoluto e busca restrita à pasta da DLL e diretórios de sistema. Confere `GetModuleFileNameW` e hash do arquivo correspondente ao handle antes de resolver a API e abrir a sessão. Não há tentativa de outra variante ou recuperação automática.

Também é possível chamar o EXE diretamente com uma DLL já preparada:

```powershell
.\target\idbio-native\idbio-diagnostic.exe --help
.\target\idbio-native\idbio-diagnostic.exe --dll C:\experimento\cidbio.dll --variant EXTERNAL_WIN64 --sha256 e9ddfff1f7476fe4039f08ec501bc22f8d0b0d8fbb4357a5a23dbef67a336702 --port COM5
```

O executável de produção aceita somente as três combinações auditadas. `TEST_DOUBLE` só existe na compilação de testes; sua rejeição pelo executável de produção foi verificada antes da carga de qualquer DLL.

## Observação da interface gráfica sem nova sessão

Depois do primeiro uso do leitor no processo existente, identificar seu PID correto no Gerenciador de Tarefas e executar PowerShell x64:

```powershell
.\biometric-test\ObservarBibliotecasIDBio.ps1 -ProcessId 12345
```

Para comparar uma expectativa conhecida com o módulo observado:

```powershell
.\biometric-test\ObservarBibliotecasIDBio.ps1 -ProcessId 12345 -ExpectedDll C:\experimento\cidbio.dll -ExpectedSha256 e9ddfff1f7476fe4039f08ec501bc22f8d0b0d8fbb4357a5a23dbef67a336702
```

O script informa PID, executável, linha de comando e caminhos/hashes de CIDBio/jnidispatch, inclusive nomes temporários conhecidos. Não invoca SDK, jcmd, monitor, banco ou nova JVM. Hash indisponível é indicado e não satisfaz a confirmação de expectativa. Lista vazia antes da carga não comprova nenhuma biblioteca. A observação externa pode exigir permissões compatíveis com o processo; falha de acesso não autoriza presumir caminho.

Na JVM experimental, o próprio Java registra versão, arquitetura, diretório e propriedades relevantes (`java.library.path`, `jna.library.path`, `jna.boot.library.path`, `jna.platform.library.path`, temporários, opções de carga e encoding) antes da carga. Valores automáticos posteriores podem aparecer nos logs de debug JNA. Na interface gráfica já aberta, o script externo fornece a linha de comando, **não uma leitura certificada de todas as propriedades internas da JVM**. Essa limitação evita alterar ou iniciar a aplicação para observá-la.

O hash registrado é do arquivo associado ao módulo, não das páginas de memória relocadas. Não alterar o arquivo entre a carga e a observação. Copiar um nome de configuração para o relatório não é equivalente à confirmação de módulo.

## Comandos, estados e baterias

Os consoles isolados primeiro solicitam os IDs cuja consulta de **conteúdo** foi autorizada. Enter vazio autoriza nenhum template. Depois, o menu oferece IDENTIFICAR, COMPARAR, AUTOCOMPARAR, TESTAR_CAPTURA, TESTAR_DISTINTOS, INVENTARIO e SAIR. Não é mais necessário digitar CONTEXTO.

Ao escolher um comando válido, configurar uma vez a bateria:

| Comando | Dados solicitados antes da quantidade |
|---|---|
| IDENTIFICAR | Dedo numerado e ID esperado/autorizado |
| COMPARAR | Dedo numerado e ID esperado/autorizado |
| AUTOCOMPARAR | Somente ID autorizado; não solicita dedo nem captura |
| TESTAR_CAPTURA | Um dedo numerado; duas apresentações do mesmo dedo por tentativa; não solicita ID |
| TESTAR_DISTINTOS | Dois dedos numerados e distintos; não solicita ID |
| INVENTARIO | Nenhum dedo ou ID adicional; usa a autorização inicial para extração |

O menu numera: 1 polegar direito; 2 indicador direito; 3 médio direito; 4 anelar direito; 5 mínimo direito; 6 polegar esquerdo; 7 indicador esquerdo; 8 médio esquerdo; 9 anelar esquerdo; 10 mínimo esquerdo. O segundo dedo de TESTAR_DISTINTOS deve ter outro número. São declarações/orientações do operador, não comprovação do dedo físico apresentado.

Todos os seis comandos solicitam quantidade inteira positiva, entre 1 e 2147483647 (capacidade do contador). Valores vazios, negativos, zero, fracionários, não numéricos ou fora da faixa são rejeitados e solicitados novamente, assim como dedos/IDs inválidos. Nenhuma chamada SDK é feita por essas entradas. O resumo inicial apresenta comando, dedos, ID quando aplicável e total programado.

Para cada tentativa, a saída identifica comando e índice atual/total. Antes de **cada** captura, retirar o dedo, preparar o indicado, pressionar Enter com sensor livre e **só apresentar quando aparecer APRESENTE AGORA**. A segunda captura de uma tentativa também exige novo Enter. Não colar uma sequência de comandos nem pressionar Enter durante a captura bloqueante. Não há consulta automática ao sensor para comprovar que o operador retirou o dedo.

Enquanto aguarda preparo, somente Enter e SAIR são aceitos. Qualquer outro texto — inclusive comandos do menu e espaços — recebe exatamente:

> Entrada inválida. Existe uma bateria de testes em andamento. Pressione Enter para continuar ou digite SAIR para cancelar.

A entrada inválida mantém contador, resultados e próxima operação; não chama SDK, não cancela a bateria e não executa o comando digitado. A execução é síncrona: não há leitura concorrente do console, polling ou CancelCapture durante a chamada nativa. O timeout natural permanece responsável por concluir uma captura ociosa. Pedidos de cancelamento são processados num ponto seguro após o retorno nativo.

SAIR durante configuração/preparo cancela a bateria e retorna ao menu sem encerrar a sessão. SAIR no menu encerra a sessão e o programa. EOF também cancela de forma segura; sem mais entrada o menu termina a sessão. Falha crítica de comunicação, retorno desconhecido/ausente, estado ocupado/indeterminado ou falha de liberação interrompe a bateria; não se inicia nova tentativa nem outra bateria naquela sessão, e o encerramento é solicitado somente após a chamada síncrona ter retornado. Não há reinicialização ou recuperação automática.

### Resultados individuais e consolidados

Cada tentativa mantém em memória apenas metadados/resultados e os exibe novamente em linhas INDIVIDUAL ao finalizar. O consolidado contém comando, dedos declarados, ID aplicável, programadas, realizadas, sucessos experimentais, falhas, capturas inválidas, não realizadas, taxa com denominador explícito, estatísticas de scores/qualidade, IDs inesperados, duração e situação concluída/cancelada/interrompida por erro crítico.

Regras de contagem e medição:

- Uma tentativa começa a contar como realizada na primeira chamada SDK prevista para ela. Entrada inválida ou cancelamento antes dessa chamada não consome tentativa.
- Se a primeira captura ocorreu e a segunda foi cancelada, a tentativa parcial permanece realizada/falha, com resultados já obtidos; o cancelamento do operador não fabrica uma captura nativa inválida. Sucessos + falhas = realizadas; não realizadas = programadas − realizadas.
- Timeout, cancelamento nativo, falha de captura, retorno ausente ou conteúdo vazio são capturas inválidas; não permitem comparações dependentes. ERROR_NOT_IDENTIFIED é falha experimental de identificação, sem inferir captura inválida ou identidade.
- Scores entram nas estatísticas somente quando a correspondência nativa retorna SUCCESS, inclusive se o ID estiver errado ou se houver falsa aceitação no controle negativo. Esses casos são falhas **experimentais**, separados do sucesso nativo. Zero em ERROR_MATCHING/ERROR_NOT_IDENTIFIED ou outro erro não é medição efetiva e não entra na média.
- No controle negativo, somente ERROR_MATCHING na comparação de duas capturas válidas é a rejeição esperada e conta como sucesso experimental. Falha de captura ou comunicação não aprova esse controle. Não se infere que os dedos apresentados eram distintos.
- TESTAR_CAPTURA também conserva as autocomparações da primeira e segunda amostras, além da comparação cruzada; todos os controles previstos precisam ser bem-sucedidos para aprovar a tentativa. Uma autocomparação malsucedida não suprime as outras verificações independentes, salvo erro crítico.
- Qualidade entra nas estatísticas apenas de capturas com SUCCESS e dados utilizáveis, no intervalo de representação documentado 0–100; zero é aceito. Não foi criado limiar de aceitação. Valores retornados em erro não são tratados como medições válidas.
- Sem tentativas, taxa = 0/0 (N/A). Sem medições, mínimo/máximo/média = N/A e n=0. A taxa usa tentativas realizadas, não capturas nem programadas.
- Duração total usa relógio monotônico desde a configuração da bateria e inclui espera do operador; duração individual também inclui preparo. Não é latência isolada da DLL.

Imagens e conteúdo dos templates nunca são exibidos ou persistidos pelos consoles isolados. Inventários consultam hashes apenas dos IDs autorizados. Saída individual e consolidada compartilham o mesmo fluxo de relatório; para preservá-las entre processos, em sessão futura autorizada pode-se usar PowerShell 7 com Tee-Object:

```powershell
.\biometric-test\DiagnosticoIsoladoIDBio.ps1 -Variant EXTERNAL_WIN64 -Port COM5 | Tee-Object -FilePath .\relatorio-maquina-A-EXTERNAL_WIN64.txt
```

Proteger esse arquivo por conter IDs e dedos declarados. A coleta permanece assistida e interativa; não alimentar comandos de captura automaticamente pelo pipeline.

### Consoles legados e interferência

As mesmas baterias atendem os modos Java `-ReadOnly` e `-Templates`. No console com banco, COMPARAR/AUTOCOMPARAR continuam comparando também a cópia SQLite quando disponível; os comandos aceitam ID fornecido na linha original, evitando solicitá-lo novamente. Inventário de partida e fluxos administrativos anteriores continuam preservados. O protocolo comparável entre máquinas deve preferir os instrumentos isolados sem banco, para manter o mesmo conjunto de operações.

IMPORTAR, RESTAURAR e cadastro não passam pelo repetidor. O caminho administrativo legado sem `-ReadOnly` conserva seu fluxo avulso e não é o instrumento de bateria deste protocolo. Os consoles isolados não contêm operações de escrita.

TESTAR_INTERFERENCIA conserva seu experimento específico e um único cadastro explicitamente autorizado. Solicita os dois dedos pelo menu, não solicita quantidade, rejeita comandos durante o preparo e repete a solicitação de autorização até receber exatamente CADASTRAR <NOVO_ID> ou SAIR/EOF. Somente a confirmação exata pode acionar aquele cadastro uma vez; não há repetição automática, alteração de parâmetros, cancelamento nativo automático ou expansão do escopo físico autorizado. Os controles finais e a preservação de evidências do fluxo anterior permanecem intactos.

## Compilação, testes e executáveis

Foram localizados Visual Studio 2019 Build Tools, MSVC 19.29.30159 x64, Windows SDK 10.0.19041.0 e CMake já instalados. Não estavam disponíveis pelo PATH inicial como `cl`, mas o ambiente foi carregado por vcvars64. Nenhuma instalação foi necessária.

Comandos de build e testes utilizados:

```powershell
$env:JAVA_HOME='C:/Program Files/Java/jdk-21'
.\mvnw.cmd -B '-Dtest=DiagnosticBatchTest,ReadOnlySdkExperimentTest,TemplateDiagnosticTest,ControlIdDiagnosticTest,InterferenceDiagnosticTest,NativeControlIdSdkTest,DiagnosticConsoleTest' test
.\biometric-test\native\build.cmd 'C:/Program Files (x86)/Microsoft Visual Studio/2019/BuildTools/VC/Auxiliary/Build/vcvars64.bat'
.\biometric-test\native\test.ps1
.\mvnw.cmd -B -DskipTests package
.\biometric-test\EmpacotarDiagnosticoNativo.ps1 -DestinationDirectory .\target\idbio-portable-2026-12-04-baterias
```

| Verificação | Resultado |
|---|---|
| Java: sete classes acima | 92 testes distintos aprovados: DiagnosticBatchTest 23, ReadOnlySdkExperimentTest 9, TemplateDiagnosticTest 20, ControlIdDiagnosticTest 5, InterferenceDiagnosticTest 27, NativeControlIdSdkTest 7 e DiagnosticConsoleTest 1 |
| Captura corrigida | Sucesso, qualidade zero sem limiar, timeout, cancelamento, erro de captura/comunicação, vazio e divergência externo/interno cobertos sem carregar DLL oficial |
| Consumidores | Falha/vazio impedem comparação dependente; orientação, autorização de IDs, cancelamento antes de captura e ausência de escrita/exposição de conteúdo verificados |
| Seleção/observação Java | Regressões anteriores com arquivos sintéticos foram preservadas; componentes de seleção inalterados não foram retestados neste complemento e a carga real do SDK segue pendente |
| C++ com DLL simulada | 27 cenários aprovados: fluxo completo, validações de quantidade/dedos, comandos rejeitados durante preparo, cancelamento parcial, métricas/IDs errados, controles negativos, timeout, vazio, falhas de captura/comunicação/recursos, interrupção imediata após erro de liberação e guarda de hash |
| Recursos/concorrência C++ | allocated=freed, outstanding=0 e overlap=0 em todos os cenários com sessão; falhas impedem comparações dependentes; templates simulados não aparecem na saída |
| EXE de produção | Rejeita TEST_DOUBLE antes da carga; `--help` funciona sem SDK; imports diretos somente bcrypt.dll e KERNEL32.dll, runtime C++ estático /MT |
| Entradas inválidas | Autorização não numérica recebe orientação em português e não inicia sessão, verificada em Java e no C++ com DLL simulada |
| Preparação das variantes | Três cópias validadas por hash/AMD64, sem execução de fornecedor; inclusive extração do JAR |
| PowerShell | Parser aprovado para scripts; pacote portátil aberto e conferido sem DLL/JAR/mock/dados |
| Maven package | Sucesso, `-DskipTests`; JAR padrão gerado e classes novas presentes |
| Integridade/Git | 63 arquivos oficiais preservados, dependências empacotadas idênticas à auditoria, diff sem problemas de whitespace |

A entrega anterior registrou 105 testes aprovados. Para o complemento, foram agrupadas as mudanças dos consoles e executadas regressões direcionadas; somente os componentes com ajustes/falhas foram repetidos. A compilação sinalizou que o wrapper Java não expõe ERROR_INVALID_TEMPLATE, embora o header C possua esse código: manteve-se o wrapper intacto e o tratamento conservador de ERROR_UNKNOWN. Duas divergências de feedback foram corrigidas e os testes afetados aprovados. A bateria C++ usa somente a DLL simulada e COM_TEST, com contagem de alocações/liberações e detecção de sobreposição. Garantiu-se no CMake a recompilação do cabeçalho de baterias mesmo quando o gerador não reconhece o prefixo localizado de /showIncludes; os executáveis finais foram recompilados e os 27 cenários aprovados após esse ajuste. Não houve suíte geral ou testes JavaFX: nenhuma tela foi alterada.

### Artefatos gerados

| Artefato | Bytes | SHA-256 |
|---|---:|---|
| `target/wadahouse-0.1.0-SNAPSHOT.jar` | 41323048 | `b3ced98a37ef9187002de69ea34fc3d03d10bfcf0605234855bd778952a5024c` |
| `target/idbio-native/idbio-diagnostic.exe` | 363520 | `a56f9f4d119f693b4776aac89410917247bbb2006db05f5d0537a42b373ac588` |
| `target/idbio-portable-2026-12-04-baterias.zip` | 192498 | `97c675c5a83d8429671496c86706524ddce2e3c199c98d52077e3c903d8d3837` |

Hashes correspondem aos arquivos produzidos nesta entrega; reconstruções podem diferir por timestamps. O JAR preserva CIDBio/JNA originais com hashes `1792f3c8aa359c244ac45049f7838642eaba661c731d8e60b1d72b7b19eae474` e `fbc9de96a0cc193a125b4008dbc348e9ed54e5e13fc67b8ed40e645d303cc51b`. Não houve troca de JVM/JNA.

O empacotador exige destino novo e recusa substituir arquivos. Para reconstruir novamente, informe outro `-DestinationDirectory`; não é necessário apagar os pacotes existentes. O ZIP com sufixo `-baterias` é o artefato atualizado indicado para esta entrega.

## Segunda máquina e comparação controlada

O ZIP portátil contém apenas o EXE próprio, três scripts, LEIA-ME e SHA256SUMS. Não inclui DLLs/JARs/driver/firmware do fornecedor: a auditoria não identificou termos suficientes para presumir redistribuição desses componentes. A segunda máquina precisa obter uma cópia autorizada e íntegra do SDK original. Isso é requisito de preparação, não licença presumida. O executável C++ não precisa Java, SQLite, compilador ou redistribuível MSVC adicional segundo seus imports inspecionados. Execução real na segunda máquina permanece pendente.

1. Extrair o portátil em pasta própria, conferir seus hashes e disponibilizar o SDK autorizado em outra pasta. Identificar a COM real e verificar a configuração de driver já existente; não atualizar nada como parte do experimento.
2. Encerrar de forma assistida todos os consumidores do leitor antes de uma sessão. Nenhum script para processos/serviços automaticamente. Para observar a GUI existente, usar somente o observador; para testar consoles, assegurar exclusividade primeiro.
3. Usar o mesmo leitor, dedo declarado, ID esperado e lista de templates autorizados nas duas máquinas. Nunca cadastrar, apagar, restaurar ou recalibrar entre as sessões. Preservar 900001 e os outros seis templates. Registrar firmware/modelo/série, sistema operacional, porta e seis parâmetros, sem alterá-los.
4. Na máquina A, executar uma variante por vez; registrar PID, variante, módulo absoluto e hash confirmado. Repetir na B com exatamente a mesma variante/hash. Para comparar Java e C++, manter também os hashes de CIDBio/JNA/JVM onde aplicáveis. Um processo por invocação, nenhuma sobreposição.
5. Fazer a mesma sequência: INVENTARIO autorizado, AUTOCOMPARAR, COMPARAR, IDENTIFICAR, TESTAR_CAPTURA, TESTAR_DISTINTOS. Programar as mesmas quantidades em ambas as máquinas, com os mesmos números de dedo e IDs. Registrar resultados individuais e consolidados, retornos, scores, qualidade, dedo declarado, ID esperado, ordem e horário. Não transformar qualidade/score em regra nova. Guardar logs sem conteúdo biométrico e com acesso restrito.
6. Esperar timeout natural; não introduzir cancelamento nativo, reinicialização de parâmetros ou recuperação automática. Registrar desconexões USB e fronteiras de alimentação ao transferir o leitor: o transporte A→B é uma variável. Uma sequência A→B→A pode ajudar a separar efeito de máquina e efeito acumulado, sem apagar esse fator.
7. Encerrar com SAIR e conferir Terminate. Se carga, módulos ou encerramento não forem confirmados, interromper a comparação e conferir manualmente; não iniciar o próximo processo para tentar recuperar.

Se o defeito acompanhar o leitor em duas máquinas e no controle C++, com mesma variante, isso reduz hipóteses ligadas a Java/JNA/WadaHouse, mas não distingue sozinho firmware, sensor ou condições da digital. Se depender de variante ou consumidor, registrar essa diferença sem substituir componentes da instalação operacional.

## Limitações e commits

Os módulos oficiais não foram carregados nesta entrega, mesmo sem Init. Assim, verificação Java via enumeração Windows e binding real, ligação das três variantes no C++ e sua interação com o equipamento ainda exigem execução autorizada. Testes sintéticos verificam decisões de bloqueio e os mocks nativos verificam buffers/fluxos, mas não certificam o ABI/comportamento dos binários do fornecedor em runtime. Não houve acesso à outra máquina nem confirmação física de reconhecimento.

O observador externo não obtém todas as propriedades internas da GUI; falhas de permissões e arquivos temporários indisponíveis impedem comprovar hash. Os novos consoles não corrigem a documentação ou os exemplos oficiais incompatíveis da distribuição. Não há alteração de segurança, calibração ou recuperação especulativa.

Commits desta branch:

- `672f138` — `docs: preserve Control iD SDK audit baseline`: referência preservada antes das mudanças.
- `2fe81c3` — `fix: preserve capture status and isolate biometric SDK diagnostics`: correção, instrumentos, testes e README.
- `c0066ea` — `fix: validate diagnostic operator input and document SDK isolation`: estado preservado antes deste complemento.
- O complemento integrado de baterias é registrado no commit `feat: guide and summarize biometric diagnostic batteries`, identificável por `git log --oneline`; seu próprio hash não é inserido no conteúdo para evitar autorreferência.

Nenhuma integração à branch principal foi realizada. Somente os dois itens do SDK recém-baixado devem permanecer não rastreados após os commits de entrega; executáveis e evidências de teste ficam em `target`, ignorado pelo Git.
