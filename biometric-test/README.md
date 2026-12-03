# Infraestrutura Control iD iDBio Pro

## Interferência entre cadastros

Com WadaHouse fechado, execute `./biometric-test/DiagnosticoIDBio.ps1 -Templates -SkipBuild -DataDirectory 'C:/caminho/dados-experimento' -Port COM5` e use `TESTAR_INTERFERENCIA <ID_REFERENCIA> <NOVO_ID>`. São necessários uma cópia SQLite idêntica da referência, um novo ID livre no leitor/banco e a chave existente. O cadastro só ocorre após as duas comparações iniciais com SUCCESS e a confirmação exata `CADASTRAR <NOVO_ID>`.

O comando mantém uma única sessão PASSIVE: A antes do cadastro, comparações com os mesmos T/A preservados depois do cadastro, cinco novas capturas B e duas identificações com os dedos orientados explicitamente. Enter arma cada captura; retire o dedo anterior e apresente o solicitado. SAIR cancela a continuação. Relatórios e o novo template criptografado (sem vínculo acadêmico) ficam em `<diretório de dados>/diagnostic-interference/<UUID>/`. A/B nunca são gravados. Não há exclusão, restauração, recaptura ou reconexão automática, inclusive em falhas após cadastro. Preserve evidências parciais se a extração ou persistência falhar. Consulte `docs/biometric-template-persistence.md` para o protocolo completo. Nenhum teste físico foi executado nesta entrega.

## Controle experimental do bipe — 03/12/2026

A aplicação e o diagnóstico habitual de cadastro agora usam PASSIVE por padrão: nenhuma escrita de BUZZER_ON. Na aplicação, selecione `--wadahouse.biometric.buzzer-mode=MANAGED` para o comportamento anterior, ou `PASSIVE` para preservar o estado físico; a variável equivalente é `WADAHOUSE_BIOMETRIC_BUZZER_MODE`. Reinicie ao trocar. `buzzer-enabled` só tem efeito em MANAGED.

Para preparação manual de um experimento, com WadaHouse fechado, o console independente é:

```powershell
./biometric-test/DiagnosticoIDBio.ps1 -Buzzer -SkipBuild -Port COM5
```

Use `BUZZER_STATUS` para consultar, `BUZZER_ON` para escrever 1 e `BUZZER_OFF` para escrever 0. Cada escrita é seguida de leitura e só é anunciada como confirmada se escrita e leitura tiverem sucesso e o valor coincidir. `SAIR` encerra sem restaurar. Não há consulta ou alteração automática do bipe nesse console; ele usa MANAGED exclusivamente para comandos explícitos, independentemente da configuração Spring. Não combina com `-ReadOnly` ou `-Templates`. A entrada Java equivalente é `ControlIdDiagnostic --buzzer-console COM5` via PropertiesLauncher.

Nenhum comando acima foi executado no equipamento nesta entrega. Os demais registros abaixo são históricos e não validam fisicamente a nova política.

Esta integração adiciona somente a comunicação com o leitor. Não consulta alunos, não grava presença, não autoriza entrada e não aciona equipamentos. O simulador e suas telas permanecem com o comportamento anterior.

## Arquitetura e ciclo de vida

O projeto existente usa camadas `config`, `controller`, `model`, `repository`, `service` e `view`, com beans Spring e JDBC/SQLite. Foi preservado esse padrão:

- `service.biometric.BiometricReader`: porta assíncrona de hardware; expõe informações do dispositivo e IDs, sem imagens, templates, qualidade ou score.
- `service.biometric.BiometricException`: motivo normalizado e nome do retorno do SDK, sem amostras biométricas.
- `service.biometric.controlid.ControlIdBiometricReader`: adaptador, exclusão mútua, executor, tratamento de retornos e ciclo de vida.
- `ControlIdSdk` / `NativeControlIdSdk`: fronteira mínima para simular as chamadas estáticas e de instância do fabricante nos testes.
- `config.BiometricConfiguration`: bean opcional, encerrado pelo Spring. A criação do bean não conecta ao hardware.
- `ControlIdDiagnostic`: console independente do Spring, JavaFX e SQLite.

A interface existente `BiometricDevice` representa referências artificiais usadas pelo `BiometricSimulationService`. Substituí-la pelo leitor real conectaria o hardware ao fluxo de acesso e ao repositório da simulação. Por isso a porta de hardware foi adicionada no mesmo pacote, sem alterar esse contrato nem criar outra arquitetura de aplicação.

Cada chamada retorna um `CompletableFuture`; o trabalho nativo acontece no executor `idbio-operation`. Chamadas simultâneas são recusadas com `BUSY`, sem enfileirar capturas. Como `SetSerialCommPort`, `Init` e `Terminate` são globais no SDK, existe apenas um proprietário da sessão por JVM. Isso não bloqueia outros programas no Windows: feche os exemplos do SDK antes de usar o WadaHouse.

`CancelCapture` é a única chamada nativa deliberadamente concorrente com a captura, em `idbio-cancel`. Ela não concorre com listagem, consulta ou encerramento. O cancelamento fica associado à operação atual, para não cancelar uma captura posterior. Um cancelamento recebido durante a consulta prévia de IDs impede o início do cadastro. Cancelar o `CompletableFuture` com `cancel(true)` **não** interrompe o SDK; use `cancelCapture()`.

`closeAsync()` impede novas operações, solicita cancelamento e chama `Terminate` somente quando a operação nativa retornar. `close()` espera até cinco segundos e informa `TIMEOUT` se o SDK continuar bloqueado. A limpeza continua pendente; não se força `Terminate` por baixo de uma captura. Falha no encerramento mantém a reserva da sessão na JVM, pois o estado nativo é incerto. Reinicie o processo depois de investigar essa situação.

O timeout da captura continua sendo o do equipamento/SDK; não há alteração automática de parâmetros. Cancelamento é cooperativo: aceitação pelo SDK não prova que a captura já retornou. Há uma pequena janela entre a entrada no método Java de captura e a entrada efetiva na função nativa; resposta do cancelamento nessa situação exige validação física. O futuro de captura informa seu resultado efetivo.

Em uma futura tela JavaFX, atualize os controles com `Platform.runLater(...)` nos callbacks. Não use `join()`, `get()` ou `close()` na JavaFX Application Thread. O encerramento síncrono do bean durante a parada do Spring pode aguardar até cinco segundos; a futura tela deve preferir `closeAsync()` antes de sair.

## SDK e Maven

Foram examinados o exemplo oficial `IDBIO_SDK/example/java/src/Example/Main.java`, o teste `biometric-test/TesteIDBio.java`, os headers C e as classes reais com `javap` e `jdeps`, usando o JDK 21.

O bytecode de `CIDBio.CIDBio$CLibrary` usa `Native.loadLibrary("cidbio", CLibrary.class)` da JNA. As dependências externas observadas são apenas `com.sun.jna` e `com.sun.jna.ptr`; não é necessário `jna-platform`. JNA 4.5.1 foi mantida explicitamente, sem atualizar o wrapper nem substituir a DLL.

As assinaturas usadas são:

| Método do SDK | Retorno real |
| --- | --- |
| `CIDBio.SetSerialCommPort(String)` | `RetCode` |
| `CIDBio.Init()` / `CIDBio.Terminate()` | `RetCode` |
| `device.GetDeviceInfo()` | `DeviceInfo` (`getModel`, `getVersion`, `getSerialNumber`, `getRetCode`) |
| `device.GetTemplateIDs()` | `TemplateIDs` (`getIDs(): long[]`, `getRetCode`) |
| `device.CaptureAndEnroll(long)` | `RetCode` |
| `device.CaptureAndIdentify()` | `IdentifyResult` (`getId`, `getScore`, `getQuality`, `getRetCode`) |
| `device.CancelCapture()` | `RetCode` |

`CaptureAndIdentify()` implementa identificação **1:N**. Score e qualidade são descartados pelo adaptador.

Os dois JARs originais foram copiados sem modificação para um repositório Maven de arquivos em `vendor/maven/`, com POMs mínimos e checksums SHA-1. Não há `systemPath`, caminhos absolutos ou instalação manual no `.m2`. O POM usa `file://${project.basedir}/vendor/maven`; essa pasta deve acompanhar o código. As coordenadas locais `br.com.controlid:cidbio:1.7.0` identificam a distribuição SDK fornecida, sem afirmar uma versão interna do wrapper. O build Spring Boot inclui ambos em `BOOT-INF/lib`.

| Binário original | SHA-256 |
| --- | --- |
| `IDBIO_SDK/lib/java/CIDBio.jar` | `1792f3c8aa359c244ac45049f7838642eaba661c731d8e60b1d72b7b19eae474` |
| `IDBIO_SDK/lib/java/jna-4.5.1.jar` | `fbc9de96a0cc193a125b4008dbc348e9ed54e5e13fc67b8ed40e645d303cc51b` |

O JAR contém `win32-x86-64/cidbio.dll`, `win32-x86/cidbio.dll` e bibliotecas Linux. A resolução padrão da JNA pode procurar no sistema e extrair o recurso do classpath quando necessário. Não foi configurado caminho nativo absoluto. Documentação da JNA utilizada: https://java-native-access.github.io/jna/4.5.1/javadoc/com/sun/jna/Native.html

A DLL interna Windows x64 tem SHA-256 `76b4e5d43b69e5da3b7cfffc9ff3c575fc288f761fd00fe3abc89f1cd0333a5f`; a avulsa `lib/C_C++/win64/libcidbio.dll` tem `e9ddfff1f7476fe4039f08ec501bc22f8d0b0d8fbb4357a5a23dbef67a336702`. Portanto não são o mesmo binário. A integração preserva a resolução original do wrapper; não se deve copiar ou renomear a DLL avulsa sobre a interna sem validação específica.

## Configuração

Valores padrão (a partir da fase 4.4.2 o leitor é habilitado por padrão):

```properties
wadahouse.biometric.enabled=true
wadahouse.biometric.serial-port=COM5
```

Variáveis equivalentes: `WADAHOUSE_BIOMETRIC_ENABLED` e `WADAHOUSE_BIOMETRIC_PORT`. Em máquinas sem leitor, use `WADAHOUSE_BIOMETRIC_ENABLED=false` para evitar tentativas de conexão. Habilitar disponibiliza o bean `BiometricReader`; a fase 4.4 conecta e monitora automaticamente. A conexão manual (`initialize()`) continua disponível para a gestão em Alunos. O diagnóstico usa diretamente o adaptador e não precisa habilitar o bean.

## IDs e dados

O cadastro exige ID positivo escolhido no espaço de IDs do leitor. Uma consulta atualizada é feita imediatamente antes de `CaptureAndEnroll`; se o ID estiver ocupado, não há captura. Se a listagem falhar ou estiver indisponível, o cadastro é recusado. Essa checagem não é uma transação com programas externos; não utilize simultaneamente outra aplicação que altere a memória do leitor.

`WARNING_NO_IDS_ON_DEVICE` vira um conjunto vazio; `ERROR_NOT_IDENTIFIED` vira `OptionalLong.empty()`. Timeout, comunicação, ocupado, indisponível e cancelado têm motivos próprios. Outros erros ou códigos desconhecidos continuam como falha. `WARNING_ALREADY_INIT` não é adotado como sessão do adaptador. `WARNING_OVERWRITING_TEMPLATE` é informado como conflito, mas, por ser um retorno posterior à chamada nativa, não pode desfazer uma alteração feita pelo SDK.

Não foi criado armazenamento biométrico no SQLite. Para associação futura, usar uma tabela própria com chave independente (por exemplo, UUID de associação), `student_id` como FK, número de série/identidade estável do leitor e `device_template_id`, com unicidade por leitor e ID de template. Um aluno poderá ter mais de uma digital; um número no leitor nunca será interpretado automaticamente como a PK de aluno. Essa associação e sua persistência ficam para outra etapa.

O adaptador oferece exclusão individual por `DeleteTemplate(long)` para a gestão autorizada na tela de alunos; o diagnóstico de console não exclui digitais. Não há exclusão em massa, atualização de firmware, importação/exportação de imagens/templates, nem alterações de drivers ou do BioUSB nesta integração. Somente o diagnóstico solicitado imprime IDs e informações do dispositivo; não há logs automáticos de amostras ou de resultados de identificação no adaptador.

## Testes automatizados

Na raiz do projeto, com Java 21:

```powershell
./mvnw.cmd test
./mvnw.cmd clean verify
```

Somente os novos testes:

```powershell
./mvnw.cmd '-Dtest=ControlIdBiometricReaderTest,ControlIdDiagnosticTest,BiometricConfigurationTest' test
```

Os testes substituem `ControlIdSdk` por mock e não executam `Init`, captura ou cadastro reais. Cobrem ciclo de vida, informações, listagem vazia, recusa de ID ocupado/inválido, cadastro simulado, identificação, erros, carregamento nativo ausente, sessão global, concorrência, cancelamento, encerramento e confirmação no console. Os testes existentes da simulação continuam ativos.

Neste ambiente o cache Maven padrão é somente leitura. Foi usada uma cópia temporária do cache, sem alterar configurações globais:

```powershell
$testRepo = Join-Path $env:TEMP 'wadahouse-maven-repository'
./mvnw.cmd -B "-Dmaven.repo.local=$testRepo" clean verify
```

Fora dessa restrição, use os comandos normais. O teste gráfico existente é opt-in (`-Dwadahouse.uiTest=true`) e não é necessário para testar este módulo sem hardware.

## Diagnóstico manual com o equipamento

Pré-requisitos: Windows x64, Java 21 x64, equipamento conectado e BioUSB já instalado/em execução. Feche programas que estejam usando o leitor. A rotina não instala nem modifica serviço ou driver.

```powershell
./biometric-test/DiagnosticoIDBio.ps1 -Port COM5
```

Se o projeto já foi compilado, inclusive com um cache Maven alternativo:

```powershell
./biometric-test/DiagnosticoIDBio.ps1 -Port COM5 -SkipBuild
```

1. O diagnóstico inicializa, mostra modelo, firmware, série e IDs existentes.
2. Pressione Enter no campo de ID para pular cadastro. Para cadastrar conscientemente uma digital de teste, escolha um ID positivo livre e independente dos alunos.
3. Se o ID estiver ocupado, o cadastro será recusado. Caso contrário, é necessário digitar exatamente `CADASTRAR <id>`; qualquer outra resposta pula a gravação. O adaptador verifica novamente a disponibilidade antes da captura.
4. Apresente o dedo conforme as indicações do leitor. Durante uma captura, pode digitar `CANCELAR` e Enter. Caso a captura termine, pressione Enter para continuar o console e ver o resultado.
5. Digite `IDENTIFICAR` para identificação 1:N, ou Enter para pular. A identificação também permite o comando de cancelamento.
6. Ao final, a rotina encerra a comunicação. A digital de teste permanece no leitor; não há limpeza automática.

Se `ERROR_UNAVAILABLE_FEATURE` for retornado, a operação não está disponível na combinação equipamento/firmware/SDK em teste. Não habilitamos funções com base apenas na presença do método Java. Sem cadastro de teste previamente confirmado, não é possível validar uma identificação positiva nesta etapa.

## Verificação física desta entrega

Em 14/11/2026, o novo diagnóstico foi executado em COM5 com cadastro e identificação pulados: `Init` e `Terminate` retornaram `SUCCESS`; o dispositivo informou iDBio Pro, firmware 1.6.4 e lista vazia de IDs. Nenhuma digital foi cadastrada ou removida.

Cadastro, identificação positiva/negativa, timeout real, cancelamento físico e desconexão USB durante captura ainda precisam de validação acompanhada. Não se presume suporte dessas funções a partir do sucesso da consulta de informações.

## Inventário da alteração

Modificados: `pom.xml`, `src/main/resources/application.properties` e `README.md`.

Criados:

- `src/main/java/br/com/wadahouse/config/BiometricConfiguration.java`
- `src/main/java/br/com/wadahouse/service/biometric/BiometricReader.java`
- `src/main/java/br/com/wadahouse/service/biometric/BiometricException.java`
- `src/main/java/br/com/wadahouse/service/biometric/controlid/ControlIdSdk.java`
- `src/main/java/br/com/wadahouse/service/biometric/controlid/NativeControlIdSdk.java`
- `src/main/java/br/com/wadahouse/service/biometric/controlid/ControlIdBiometricReader.java`
- `src/main/java/br/com/wadahouse/service/biometric/controlid/ControlIdDiagnostic.java`
- `src/test/java/br/com/wadahouse/config/BiometricConfigurationTest.java`
- `src/test/java/br/com/wadahouse/service/biometric/controlid/ControlIdBiometricReaderTest.java`
- `src/test/java/br/com/wadahouse/service/biometric/controlid/ControlIdDiagnosticTest.java`
- `biometric-test/DiagnosticoIDBio.ps1` e este documento
- `vendor/maven/br/com/controlid/cidbio/1.7.0/cidbio-1.7.0.jar`, seu POM e os dois checksums `.sha1`
- `vendor/maven/net/java/dev/jna/jna/4.5.1/jna-4.5.1.jar`, seu POM e os dois checksums `.sha1`

Os arquivos originais do SDK e `biometric-test/TesteIDBio.java` foram preservados.
