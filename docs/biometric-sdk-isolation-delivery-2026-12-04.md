# Correção e isolamento experimental do SDK biométrico — 04/12/2026

Referência: [auditoria do SDK](biometric-sdk-audit-2026-12-04.md). Branch: `codex/biometric-sdk-isolation-2026-12-04`.

## Resultado e preservação

Foi corrigida a perda do retorno externo de `CaptureImageAndTemplate`, sem modificar o wrapper do fabricante. Foram entregues consoles experimentais Java e C++ x64 somente de leitura, com seleção das três variantes auditadas, verificação de arquitetura/hash e identificação da DLL carregada antes da primeira função SDK. O C++ independe de WadaHouse, Java, JNA e SQLite.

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
| `ReadOnlySdkExperiment.java`, no mesmo pacote | Console sem banco e sem operações de escrita; contexto e preparo explícitos |
| `biometric-test/DiagnosticoIsoladoIDBio.ps1` | Uma JVM independente por variante; não compila nem inicia um segundo consumidor |
| `biometric-test/ObservarBibliotecasIDBio.ps1` | Observação de processo já aberto, incluindo a interface gráfica, sem sessão SDK adicional |
| `biometric-test/PrepararVarianteIDBio.ps1` | Cópia/extração privada, validação SHA-256 e PE AMD64; não carrega a DLL |
| `biometric-test/DiagnosticoNativoIDBio.ps1` | Seleção e execução do console C++ |
| `biometric-test/EmpacotarDiagnosticoNativo.ps1` | Distribuição portátil sem componentes do fornecedor ou mocks |
| `biometric-test/native/idbio-diagnostic.cpp` | Console Windows x64, API C dinâmica, códigos originais e buffers RAII |
| `biometric-test/native/{CMakeLists.txt,build.cmd}` | Compilação com ferramentas já instaladas e headers oficiais intactos |
| `biometric-test/native/{fake-sdk.cpp,test.ps1}` | DLL simulada e bateria sem hardware |
| `biometric-test/native/PORTABLE.txt` | Instruções incluídas no pacote portátil |
| `src/test/java/.../controlid/{NativeControlIdSdkTest,NativeLibraryEvidenceTest,ReadOnlySdkExperimentTest}.java` | Regressões novas da correção e do experimento |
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

## Comandos e orientação do operador

Os novos consoles primeiro solicitam a lista de IDs cuja consulta de **conteúdo** de templates foi autorizada. Enter vazio autoriza nenhum. INVENTARIO lista IDs e só extrai/hasha os autorizados; não descobre ou presume seus titulares. Depois configurar, por exemplo:

```text
CONTEXTO 900001 indicador direito
INVENTARIO
AUTOCOMPARAR
COMPARAR
IDENTIFICAR
TESTAR_CAPTURA
TESTAR_DISTINTOS
SAIR
```

Não colar a lista inteira durante captura. Ler cada orientação e executar um comando por vez. Antes de uma captura: retirar o dedo, preparar o dedo declarado, pressionar Enter com sensor livre e **só apresentar quando aparecer APRESENTE AGORA**. SAIR nesse pedido cancela a operação antes de acionar captura. Durante captura, aguardar retorno ou timeout natural, sem Enter adicional. O encerramento da operação solicita retirar o dedo.

O resultado registra dedo **declarado** e ID esperado; não afirma qual dedo físico o operador apresentou. No teste negativo, o nome do segundo dedo é solicitado explicitamente. O ID continua referência da sessão; o resultado esperado da comparação negativa é não corresponder, não identificar esse segundo dedo pelo mesmo ID.

AUTOCOMPARAR usa GetTemplate, MatchTemplates(template,template) e MatchTemplateByID. COMPARAR usa uma captura sem cadastro contra o template extraído e contra o ID no aparelho. TESTAR_CAPTURA compara duas capturas do mesmo dedo declarado; TESTAR_DISTINTOS compara dedos declarados diferentes. IDENTIFICAR chama CaptureAndIdentify. Não há qualquer comando de cadastro, exclusão, restauração, calibração, escrita de parâmetros ou atualização nos novos consoles.

O C++ preserva os inteiros originais dos retornos, inclusive desconhecidos, e exibe símbolos conhecidos. Usa os tipos do header oficial via `decltype`, IDs de 64 bits e buffers com liberação pelas três funções oficiais. RAII garante a liberação também quando a API devolve erro com buffer não nulo ou uma operação C++ lança exceção. Falha de liberação é registrada e interrompe a experiência; não há tentativa automática de recuperar a sessão. Imagens e strings de template não são persistidas nem exibidas. Hashes e metadados permanecem na saída do console; proteger eventuais logs por conterem IDs e dedos declarados.

## Compilação, testes e executáveis

Foram localizados Visual Studio 2019 Build Tools, MSVC 19.29.30159 x64, Windows SDK 10.0.19041.0 e CMake já instalados. Não estavam disponíveis pelo PATH inicial como `cl`, mas o ambiente foi carregado por vcvars64. Nenhuma instalação foi necessária.

Comandos de build e testes utilizados:

```powershell
$env:JAVA_HOME='C:/Program Files/Java/jdk-21'
.\mvnw.cmd -B '-Dtest=NativeControlIdSdkTest,NativeLibraryEvidenceTest,ReadOnlySdkExperimentTest,TemplateDiagnosticTest,ControlIdDiagnosticTest,InterferenceDiagnosticTest,ControlIdBiometricReaderTest,DiagnosticConsoleTest' test
.\biometric-test\native\build.cmd 'C:/Program Files (x86)/Microsoft Visual Studio/2019/BuildTools/VC/Auxiliary/Build/vcvars64.bat'
.\biometric-test\native\test.ps1
.\mvnw.cmd -B -DskipTests package
.\biometric-test\EmpacotarDiagnosticoNativo.ps1 -DestinationDirectory .\target\idbio-portable-2026-12-04-final
```

| Verificação | Resultado |
|---|---|
| Java: oito classes acima | 105 testes distintos aprovados no estado final: 35 + 5 + 1 + 25 + 7 + 3 + 9 + 20, conforme cada relatório Surefire |
| Captura corrigida | Sucesso, qualidade zero sem limiar, timeout, cancelamento, erro de captura/comunicação, vazio e divergência externo/interno cobertos sem carregar DLL oficial |
| Consumidores | Falha/vazio impedem comparação dependente; orientação, autorização de IDs, cancelamento antes de captura e ausência de escrita/exposição de conteúdo verificados |
| Seleção/observação Java | Testes com arquivos sintéticos para PE/hash, divergência de caminho, múltiplos módulos e jnidispatch ausente; não equivalem a carga real do SDK |
| C++ com DLL simulada | 15 cenários aprovados: fluxo completo, timeout, cancelamento, erro, código desconhecido, vazio, preparo cancelado, falhas de template/IDs/informação/parâmetros/liberação/Init/Terminate e hash divergente |
| Recursos C++ | Contagens allocated=freed, outstanding=0 em todos os cenários com sessão; falhas impedem comparações dependentes; templates simulados não aparecem na saída |
| EXE de produção | Rejeita TEST_DOUBLE antes da carga; `--help` funciona sem SDK; imports diretos somente bcrypt.dll e KERNEL32.dll, runtime C++ estático /MT |
| Entradas inválidas | Autorização não numérica recebe orientação em português e não inicia sessão, verificada em Java e no C++ com DLL simulada |
| Preparação das variantes | Três cópias validadas por hash/AMD64, sem execução de fornecedor; inclusive extração do JAR |
| PowerShell | Parser aprovado para scripts; pacote portátil aberto e conferido sem DLL/JAR/mock/dados |
| Maven package | Sucesso, `-DskipTests`; JAR padrão gerado e classes novas presentes |
| Integridade/Git | 63 arquivos oficiais preservados, dependências empacotadas idênticas à auditoria, diff sem problemas de whitespace |

A bateria inicial de 104 testes encontrou uma falha de orientação no console novo (mensagem contextual ocultada). Corrigiu-se a mensagem e repetiu-se somente `ReadOnlySdkExperimentTest`, inclusive após o ajuste dos rótulos junto aos resultados; a validação final acrescentou uma regressão de autorização inválida, totalizando 9 aprovados nesse componente e 105 distintos na entrega. Os 96 testes de componentes não alterados novamente não foram repetidos. A compilação C++ inicialmente encontrou um problema de aspas em caminho terminado em barra no script; o comando foi corrigido antes da validação. Os 15 cenários nativos foram repetidos depois dos ajustes de instrução/entrada, com sucesso; também se verificaram separadamente rejeição de TEST_DOUBLE no EXE de produção e autorização inválida antes de Init no EXE de testes. Não houve suíte geral ou testes JavaFX: nenhuma tela foi alterada.

### Artefatos gerados

| Artefato | Bytes | SHA-256 |
|---|---:|---|
| `target/wadahouse-0.1.0-SNAPSHOT.jar` | 41315629 | `5ab9a2c35a301de067f30f43c5b02a79a41394ee926ef72bbc5b0a2830ca86e8` |
| `target/idbio-native/idbio-diagnostic.exe` | 328704 | `2ee6555b5c2a5ca6728499067ddd2c23b3e61e390bf8cbcf56fd8b47cde5ea8d` |
| `target/idbio-portable-2026-12-04-final.zip` | 176370 | `a6470425760dd306114266f28fa4db92d59d16133633a0e693069041d700c410` |

Hashes correspondem aos arquivos produzidos nesta entrega; reconstruções podem diferir por timestamps. O JAR preserva CIDBio/JNA originais com hashes `1792f3c8aa359c244ac45049f7838642eaba661c731d8e60b1d72b7b19eae474` e `fbc9de96a0cc193a125b4008dbc348e9ed54e5e13fc67b8ed40e645d303cc51b`. Não houve troca de JVM/JNA.

O empacotador exige destino novo e recusa substituir arquivos. Para reconstruir novamente, informe outro `-DestinationDirectory`; não é necessário apagar os pacotes existentes. O ZIP com sufixo `-final` é o artefato indicado para esta entrega.

## Segunda máquina e comparação controlada

O ZIP portátil contém apenas o EXE próprio, três scripts, LEIA-ME e SHA256SUMS. Não inclui DLLs/JARs/driver/firmware do fornecedor: a auditoria não identificou termos suficientes para presumir redistribuição desses componentes. A segunda máquina precisa obter uma cópia autorizada e íntegra do SDK original. Isso é requisito de preparação, não licença presumida. O executável C++ não precisa Java, SQLite, compilador ou redistribuível MSVC adicional segundo seus imports inspecionados. Execução real na segunda máquina permanece pendente.

1. Extrair o portátil em pasta própria, conferir seus hashes e disponibilizar o SDK autorizado em outra pasta. Identificar a COM real e verificar a configuração de driver já existente; não atualizar nada como parte do experimento.
2. Encerrar de forma assistida todos os consumidores do leitor antes de uma sessão. Nenhum script para processos/serviços automaticamente. Para observar a GUI existente, usar somente o observador; para testar consoles, assegurar exclusividade primeiro.
3. Usar o mesmo leitor, dedo declarado, ID esperado e lista de templates autorizados nas duas máquinas. Nunca cadastrar, apagar, restaurar ou recalibrar entre as sessões. Preservar 900001 e os outros seis templates. Registrar firmware/modelo/série, sistema operacional, porta e seis parâmetros, sem alterá-los.
4. Na máquina A, executar uma variante por vez; registrar PID, variante, módulo absoluto e hash confirmado. Repetir na B com exatamente a mesma variante/hash. Para comparar Java e C++, manter também os hashes de CIDBio/JNA/JVM onde aplicáveis. Um processo por invocação, nenhuma sobreposição.
5. Fazer a mesma sequência: INVENTARIO autorizado, AUTOCOMPARAR, COMPARAR, IDENTIFICAR, TESTAR_CAPTURA, TESTAR_DISTINTOS. Registrar retornos, scores, qualidade, dedo declarado, ID esperado, ordem e horário. Não transformar qualidade/score em regra nova. Guardar logs sem conteúdo biométrico e com acesso restrito.
6. Esperar timeout natural; não introduzir cancelamento nativo, reinicialização de parâmetros ou recuperação automática. Registrar desconexões USB e fronteiras de alimentação ao transferir o leitor: o transporte A→B é uma variável. Uma sequência A→B→A pode ajudar a separar efeito de máquina e efeito acumulado, sem apagar esse fator.
7. Encerrar com SAIR e conferir Terminate. Se carga, módulos ou encerramento não forem confirmados, interromper a comparação e conferir manualmente; não iniciar o próximo processo para tentar recuperar.

Se o defeito acompanhar o leitor em duas máquinas e no controle C++, com mesma variante, isso reduz hipóteses ligadas a Java/JNA/WadaHouse, mas não distingue sozinho firmware, sensor ou condições da digital. Se depender de variante ou consumidor, registrar essa diferença sem substituir componentes da instalação operacional.

## Limitações e commits

Os módulos oficiais não foram carregados nesta entrega, mesmo sem Init. Assim, verificação Java via enumeração Windows e binding real, ligação das três variantes no C++ e sua interação com o equipamento ainda exigem execução autorizada. Testes sintéticos verificam decisões de bloqueio e os mocks nativos verificam buffers/fluxos, mas não certificam o ABI/comportamento dos binários do fornecedor em runtime. Não houve acesso à outra máquina nem confirmação física de reconhecimento.

O observador externo não obtém todas as propriedades internas da GUI; falhas de permissões e arquivos temporários indisponíveis impedem comprovar hash. Os novos consoles não corrigem a documentação ou os exemplos oficiais incompatíveis da distribuição. Não há alteração de segurança, calibração ou recuperação especulativa.

Commits desta branch:

- `672f138` — `docs: preserve Control iD SDK audit baseline`: referência preservada antes das mudanças.
- `2fe81c3` — `fix: preserve capture status and isolate biometric SDK diagnostics`: correção, instrumentos, testes e README.
- A validação contextual das entradas e este relatório são registrados no commit final `fix: validate diagnostic operator input and document SDK isolation`, identificável por `git log --oneline -3`; seu próprio hash não é inserido no conteúdo para evitar autorreferência.

Nenhuma integração à branch principal foi realizada. Somente os dois itens do SDK recém-baixado devem permanecer não rastreados após os commits de entrega; executáveis e evidências de teste ficam em `target`, ignorado pelo Git.
