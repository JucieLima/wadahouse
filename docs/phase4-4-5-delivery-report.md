# Fase 4.4.5 — Correção das operações biométricas e feedback de captura

## Objetivo

Eliminar o conflito `"O leitor está ocupado por outra operação."` ao excluir uma digital com o monitoramento automático ativo e revisar o feedback sonoro do cadastro, preservando a arquitetura de reserva única introduzida na fase 4.4.4.

## Causa do defeito

O `BiometricDeviceManager` já era o ponto operacional único, mas a conferência da tela executava mais de uma chamada dentro do mesmo fluxo:

```java
new Snapshot(manager.inspect(), service.listChecked(id), service.pending())
```

`manager.inspect()` é uma operação exclusiva. Antes desta fase, ao terminar, ela chamava `finishExclusive()` e **retomava o monitoramento no meio da conferência**. A retomada reserva a porta nativa (`reserveAutomaticMonitor()` mantém `busy=true` durante toda a execução do monitor). A chamada seguinte, `service.listChecked(id)`, tentava a mesma porta e falhava exatamente com:

> O leitor está ocupado por outra operação.

O mesmo risco existia em ações que chamavam `StudentBiometricService` diretamente fora do gerenciador, como o desvínculo local. A exclusão selecionada também não consultava o diário `biometric_deletion` antes de repetir uma tentativa malsucedida.

## Solução

### Handoff aninhado sem retomada prematura

`BiometricDeviceManager.exclusive()` passou a controlar a profundidade da operação. Chamadas internas (`inspect()`, `listChecked()`, conferência de exclusão) reutilizam o mesmo handoff e o mesmo estado de cancelamento. Apenas a chamada mais externa que realmente adquiriu a reserva libera o leitor e chama `finishExclusive()`.

```text
exclusive (externa)  -> prepareExclusive / ensureConnected
  exclusive (interna) -> executa direto, sem novo handoff
  service.listChecked -> porta nativa já livre
exclusive (externa)  -> finishExclusive / retoma monitor
```

Isso preserva as garantias da fase 4.4.4: nenhum worker novo, nenhuma reserva paralela, nenhum cancelamento periódico e nenhum reinício do monitor entre etapas da mesma operação. O timeout natural da captura continua valendo. `prepareExclusive()` e `cancelExclusiveRequest()` são sincronizados com `startAutomatic()`, impedindo que uma nova tentativa automática do coordenador dispute a porta no instante da transferência.

### Desvínculo sem disputar a porta nativa

O desvínculo local não faz I/O nativo. Ele passou a ser executado diretamente como transação de banco, sem adquirir a porta do serviço. Assim permanece disponível com o monitor ativo ou o leitor desconectado e deixa de falhar com `"O leitor está ocupado por outra operação."`. A remoção da associação continua auditada e protegida por `revalidate`.

### Reconciliação de exclusão

`StudentBiometricService.deleteFromDevice()` agora:

- consulta as pendências de `biometric_deletion` do template antes de repetir a exclusão;
- se o template já não existe no leitor e há tentativa registrada, apenas reconcilia o vínculo local e encerra as pendências, sem enviar novo comando nativo;
- após uma retentativa bem-sucedida, marca a tentativa atual como `COMPLETED/SUCCESS` e encerra as anteriores com `RECONCILED_RETRY`;
- na reconciliação sem comando nativo, usa `RECONCILED_ABSENT`;
- mantém `biometric_deletion`, revisão, auditoria e consistência leitor/SQLite na mesma transação local, sem manter transação durante I/O nativo.

A exclusão permanece restrita ao ID selecionado e ao seu vínculo, mesmo que o aluno tenha várias digitais.

## Feedback sonoro do cadastro

Foram adicionados:

- `src/main/resources/sounds/enrollment-capture-success.mp3` (cópia fiel de `no-eligible-class.mp3`);
- `src/main/resources/sounds/enrollment-capture-error.mp3` (cópia fiel de `attendance-error.mp3`);
- `SoundEvent.ENROLLMENT_CAPTURE_SUCCESS` e `SoundEvent.ENROLLMENT_CAPTURE_ERROR`, mapeados no `SoundService`.

Comportamento atual:

| Situação | Som |
| --- | --- |
| Cadastro persistido e associado | `enrollment-success.mp3` |
| Rejeição recuperável da captura (amostras não combinadas, dedo não detectado, tempo de captura esgotado) | `enrollment-capture-error.mp3` |
| Falha definitiva (comunicação, ID ocupado, função indisponível, falha de aplicação/banco) | `enrollment-error.mp3` |
| Cancelamento, espera pelo leitor e ciclos ociosos | silêncio |

O volume, a habilitação, o cache, a fila de um item, o isolamento de falhas de áudio e o buzzer físico desabilitado foram preservados. Transições operacionais normais do gerenciador não emitem `READER_DISCONNECTED` nem `READER_RECONNECTED`; os testes verificam essa ausência durante cadastro e exclusão.

### Regressão após a sinalização por buzzer

A validação física seguinte mostrou uma regressão grave: após cadastrar uma nova digital, apenas a última era reconhecida pelo monitor; as anteriores deixavam de corresponder, embora seus IDs permanecessem no equipamento. O comportamento persistia após reconexão pelo sistema e após reiniciar a aplicação e desconectar o leitor USB.

A alteração temporária do buzzer foi isolada e removida por completo:

- o cadastro voltou a executar apenas a listagem de IDs e `CaptureAndEnroll`, sem consultar ou escrever `BUZZER_ON`;
- não há mais habilitação, restauração, reaplicação pendente nem espera adicional por cancelamento no fluxo de cadastro;
- `configureBuzzer()` permanece apenas na inicialização, como antes, aplicando a configuração habitual da aplicação;
- as demais correções da fase 4.4.5 (handoff do gerenciador, desvínculo local, reconciliação de exclusão e efeitos sonoros finais) foram preservadas.

A relação causal entre a escrita temporária de `BUZZER_ON` e uma possível alteração no índice 1:N do firmware **não está confirmada**. A alternância foi descartada por precaução; isso, isoladamente, não comprova recuperação dos templates.

Foi adicionado um teste de regressão que garante que o cadastro não executa `GetParameter`, `GetBuzzer` nem `SetBuzzer`, e que a identificação continua funcionando depois dele. Também foi incluído log de diagnóstico do retorno bruto de `CaptureAndIdentify()` (`retCode` e `id`), sem alterar a interpretação da aplicação: somente `ERROR_NOT_IDENTIFIED` produz "não reconhecida"; os demais códigos continuam gerando falha explícita.

### Limitação do SDK

A investigação do `CIDBio.jar` (Control iD 1.7.0) confirmou que o SDK expõe apenas `CaptureAndEnroll(long)`, `CaptureAndIdentify()`, `CaptureImage()`, `CheckFingerprint()` e `CancelCapture()`. Não há callback ou evento oficial de cada uma das três amostras; `CaptureAndEnroll` é bloqueante e retorna somente o resultado final, e `CheckFingerprint` é sonda de presença, não progresso das amostras.

Por isso:

- a sinalização das capturas 1, 2 e 3 não é feita por som do WadaHouse nem pelo buzzer temporário;
- o progresso visual por amostra **não** foi ativado;
- não houve simulação por temporizador;
- `ENROLLMENT_CAPTURE_SUCCESS` e seu arquivo permanecem provisionados para quando o fabricante oferecer um evento seguro;
- o som de conclusão é emitido somente após a persistência, sem interromper qualquer efeito de terceira captura.

## Arquivos alterados

- `src/main/java/br/com/wadahouse/service/BiometricDeviceManager.java` — profundidade do handoff.
- `src/main/java/br/com/wadahouse/service/StudentBiometricService.java` — reconciliação da exclusão e sons do cadastro.
- `src/main/java/br/com/wadahouse/repository/StudentBiometricRepository.java` — encerramento das pendências de exclusão.
- `src/main/java/br/com/wadahouse/service/biometric/controlid/ControlIdBiometricReader.java` — retorno bruto da identificação 1:N para diagnóstico; cadastro sem escrita de parâmetros.
- `src/main/java/br/com/wadahouse/controller/StudentBiometricController.java` — desvínculo local sem tomar a porta nativa.
- `src/main/java/br/com/wadahouse/model/SoundEvent.java` — novos eventos.
- `src/main/java/br/com/wadahouse/view/SoundService.java` — mapeamento dos novos arquivos.
- `src/main/resources/sounds/enrollment-capture-success.mp3` e `enrollment-capture-error.mp3` — novos arquivos físicos.
- `src/main/resources/sounds/LICENSES.md` — origem das cópias.
- `src/test/java/br/com/wadahouse/BiometricDeviceManagerTest.java`
- `src/test/java/br/com/wadahouse/StudentBiometricServiceTest.java`
- `src/test/java/br/com/wadahouse/service/biometric/controlid/ControlIdBiometricReaderTest.java`
- `src/test/java/br/com/wadahouse/view/SoundServiceTest.java`
- `README.md`

## Testes executados

### Não JavaFX

| Comando | Resultado |
| --- | --- |
| `.\mvnw.cmd -B '-Dtest=BiometricDeviceManagerTest,StudentBiometricServiceTest,SoundServiceTest' test` | 47 testes, 0 falhas, 0 erros |
| `.\mvnw.cmd -B '-Dtest=ControlIdBiometricReaderTest' test` | 30 testes, 0 falhas, 0 erros |

Cobertura relevante adicionada:

- exclusão de apenas um template enquanto outro permanece no leitor, com o monitor ativo;
- operação externa que chama `manager.inspect()` e depois `listChecked()` sem reiniciar o monitor;
- desvínculo local com o monitor ativo e com o leitor desconectado, sem adquirir a porta nativa;
- retentativa que encerra a pendência anterior com `RECONCILED_RETRY`;
- retentativa após exclusão física, sem novo comando nativo, com `RECONCILED_ABSENT`;
- sons de captura recuperável, falha definitiva, cancelamento e ausência de sons de conexão em transições operacionais;
- cadastro sem qualquer leitura/escrita de parâmetros do equipamento, com identificação funcional após a operação.

### JavaFX — invocação separada

| Comando | Resultado |
| --- | --- |
| `.\mvnw.cmd -B '-Dtest=StudentBiometricUiTest' '-Dwadahouse.biometricUiTest=true' test` | 1 teste, 0 falhas, 0 erros |

### Compilação e empacotamento

- `.\mvnw.cmd -B -DskipTests package` — sucesso.
- Executável: `target/wadahouse-0.1.0-SNAPSHOT.jar` (40.045.828 bytes).
- A suíte completa `./mvnw.cmd -B verify` não foi executada, conforme a política de testes direcionados.

## Validação física e limitações

- O operador confirmou fisicamente a exclusão de digitais, o cadastro com monitoramento ativo, o cancelamento, a conferência de vínculos e a retomada automática da identificação antes do ajuste do buzzer.
- A validação seguinte identificou a regressão de reconhecimento descrita acima. O ajuste do buzzer foi removido; a confirmação física de que todas as digitais voltam a ser reconhecidas **permanece pendente** e não deve ser presumida.
- Se o índice 1:N do firmware tiver sido afetado, a recuperação dos templates existentes exige avaliação assistida no equipamento, por mecanismos oficiais e não destrutivos. Não excluir, recadastrar, limpar a memória nem restaurar padrões de fábrica.
- A identificação diagnóstica e o monitor registram o retorno bruto de `CaptureAndIdentify()` para diferenciar `ERROR_NOT_IDENTIFIED` de falhas de comunicação ou de SDK.
- Qualquer nova validação física deve ser assistida, em banco isolado e com o template `900001` preservado, sem usar digitais reais em testes automatizados.
- O SDK não oferece eventos intermediários de captura; `enrollment-capture-success.mp3` e o progresso visual por amostra permanecem sem uso até suporte oficial.
- O problema ambiental de encerramento do `BiometricAttendanceMonitorTest` inteiro em uma única JVM não foi investigado nesta fase, pois não bloqueou as alterações. Os casos afetados foram cobertos em `BiometricDeviceManagerTest`.
- O registro manual de presença continua com a falha relatada pelo operador, prevista para a fase 4.4.6. As fases 4.4.6 e 4.5 não foram iniciadas.

## Investigação adicional da regressão — 25/11/2026

O código encontrado nesta execução já continha a retirada do buzzer temporário.
Sem histórico Git disponível nesta cópia, não foi possível reconstruir o diff
original. Foram revisados `configureBuzzer`, cadastro, retorno de identificação,
SDK nativo e alocação de IDs: cadastro não escreve parâmetros e recusa IDs
ocupados; alocação usa IDs aleatórios a partir de 1.000.000, excluindo os presentes
no leitor e no diário local. Somente `ERROR_NOT_IDENTIFIED` vira resultado vazio;
timeout, comunicação e demais erros não viram digital desconhecida.

Foi ampliado o diagnóstico existente com `--read-only` (script `-ReadOnly`).
Esse modo chama o SDK diretamente para comparar com o caminho do monitor:
consulta parâmetros, IDs, `GetTemplate` e `MatchTemplates` consigo mesmo,
sem exibir/salvar conteúdo biométrico. Não escreve parâmetros, cadastra, exclui,
cancela captura nem abre SQLite. O script agora usa as dependências do JAR via
`PropertiesLauncher`, evitando o classpath incompleto anterior.
Referência oficial: https://www.controlid.com.br/docs/idbio-pt/2_c_reference/.

Resultados físicos observados em COM5, iDBio Pro 1.6.4:

- Inicialização, informações e encerramento: `SUCCESS`.
- `MIN_VAR=1000`, `SIMILIARITY_THRESHOLD=12300`, `ROTATION=30`,
  `TEMPLATE_FORMAT=ICS`, `DETECT_TIMEOUT=30000`, `BUZZER_ON=0`.
  Os parâmetros de reconhecimento coincidem com os registros da fase 4.4.2;
  nenhum foi modificado nesta investigação.
- IDs: 148990342, 301015178, 338002347, 363664132, 507878143, 853803767,
  884582602. Todos retornaram `GetTemplate SUCCESS` e comparação consigo mesmo
  `SUCCESS score=20000`. Isso não prova titularidade, preservação histórica do
  conteúdo ou correspondência com dedos vivos. O ID 900001 não está presente,
  como já documentado na fase 4.4.2; não foi excluído nesta execução.
- Primeira captura: `ERROR_CAPTURE_TIMEOUT`, ID/score/qualidade 0, 30.340 ms;
  consulta posterior `SUCCESS`. Não é evidência de `ERROR_NOT_IDENTIFIED`.
- Evidência de consulta: `target/phase445-readonly-diagnostic.log`.

Testes direcionados: `ControlIdBiometricReaderTest` (30) e
`ControlIdDiagnosticTest` (4), 34 casos aprovados. O teste de cadastro garante
identificação simulada de um ID antigo (900001) e do novo (1234), sem chamadas de
parâmetros. Após acrescentar a comparação oficial no diagnóstico, somente
`ControlIdDiagnosticTest` foi repetido (4 aprovados). Sem suíte completa ou testes
JavaFX, pois nenhuma tela foi alterada. Empacotamento com `-DskipTests package`.
Executável habitual: `target/wadahouse-0.1.0-SNAPSHOT.jar`.

A causa efetiva e a recuperação **permanecem não confirmadas**. Não modificar
limiares, regravar templates, limpar memória ou presumir corrupção de índice.
A aceitação ainda exige reconhecimento assistido das digitais antigas, cadastro
de uma digital nova de teste e reconhecimento de ambas após reconexão e reinício
completo, além do silêncio ocioso. `BiometricDeviceManager`, vínculos SQLite,
firmware, SDK e efeitos sonoros não foram alterados nesta investigação.

Leituras assistidas adicionais (indicador e médio indicados pelo operador):
ambas retornaram diretamente do SDK `ERROR_NOT_IDENTIFIED`, ID/score/qualidade
0, em 16.937 ms e 15.133 ms; a consulta posterior ao dispositivo foi `SUCCESS`
nos dois casos. O defeito foi reproduzido fora do monitor e sem `SetParameter`.
Isso afasta a interpretação da interface como origem desses dois resultados,
mas não estabelece que a alternância do buzzer tenha causado o problema.

O comando `COMPARAR` captura uma amostra com `CaptureImageAndTemplate` e usa
`MatchTemplates` para comparar com cada template existente, sem busca 1:N,
persistência de amostra, recadastro ou alteração do limiar. A amostra existe
apenas em memória durante a operação. A regressão de diagnóstico foi novamente
executada após essa extensão (4 testes aprovados); os outros componentes não
foram retestados. O executável foi recompilado/empacotado sem suíte.

A comparação com amostra viva retornou `CaptureImageAndTemplate SUCCESS`,
qualidade 71. Todos os sete confrontos retornaram `ERROR_MATCHING score=0`,
seguidos de `GetDeviceInfo SUCCESS`. O operador confirmou que usou o indicador antigo correto. Não atribuir este resultado exclusivamente a índice 1:N corrompido:
a comparação direta também não encontrou correspondência. Sem evidência anterior
dos conteúdos dos templates, não é possível provar sua preservação histórica ou
que tenham sido sobrescritos. Não existe recuperação não destrutiva comprovada
nesta investigação; a análise dos retornos pelo suporte Control iD é a próxima
providência indicada antes de qualquer intervenção nos templates.

Nenhum novo cadastro foi realizado enquanto as digitais anteriores não eram
reconhecidas. Permanecem pendentes os critérios físicos de novo cadastro, leitura
das antigas e da nova após reconexão e reinício completo, e confirmação auditiva
do silêncio ocioso nesta execução. O ciclo natural de 30 s foi observado, sem
cancelamento periódico. O teste encerrou a sessão nativa com `Terminate SUCCESS`.

## Última tentativa de buzzer nativo — 26/11/2026 (experimental)

O operador informou que excluiu e recadastrou as digitais e recuperou o
reconhecimento. Isso foi uma intervenção manual anterior a esta tentativa.
Não houve exclusão/recadastro automático pelo código.

Preservação antes de alterar código:
- Tag `restore/phase445-before-final-buzzer-20261126`, commit `cd618a8`, incluindo
  a alteração preexistente do usuário em `AGENTS.md`, sem sobrescrevê-la.
- Branch `experiment/phase445-final-buzzer-20261126`, sem integração à principal.
- JAR funcional fora de target: `verification/restore-points/20261126-native-buzzer/wadahouse-0.1.0-SNAPSHOT.jar`.
  SHA-256: `4A683B358E35FCBAC48533FDF34D02E6D9B11809EE2883E8DCB9C9AB5698D2B4`.

Revisão: o estado inicial já não continha o buzzer temporário; não há evidência
suficiente para atribuir a regressão anterior a uma sequência nativa específica.
A tentativa atual trata explicitamente dois riscos: restauração concorrente com
cancelamento ainda em execução e retomada de identificação sem readback válido.
Nenhum worker, reserva ou refatoração do gerenciador foi criado.

O cadastro registra IDs antes/depois, preserva o valor original, evita escrever
se já habilitado, executa `CaptureAndEnroll` na reserva existente e restaura no
`finally`, após retorno nativo e eventual cancelamento. Se houver falha de escrita,
a restauração continua necessária porque o comando pode ter alcançado o leitor.
A pendência só é limpa após confirmação; enquanto existir, identificação é
recusada com erro de comunicação. A conexão existente tenta recuperar/restaurar
antes de liberar identificação, sem reinicializar durante o cadastro saudável.
Os efeitos sonoros finais e regras acadêmicas foram preservados.

Backup: a documentação oficial oferece `GetTemplate` e `SaveTemplate` para ICS,
mas não um backup/restauração atômicos homologados do dispositivo. Foi adicionado
`BackupTemplates.ps1`, exportando por pipe apenas em memória e cifrando por DPAPI
CurrentUser, com ACL privada, sem conteúdo biométrico em logs/Git/disco em claro.
Há dupla leitura dos templates, conferência dos IDs e decifragem de verificação.
O backup contém serial, IDs e templates; não é cópia do SQLite. A recuperação
individual por `SaveTemplate` não foi testada e não é executada automaticamente.
Referência: https://www.controlid.com.br/docs/idbio-pt/2_c_reference/.

Testes direcionados:
- `ControlIdBiometricReaderTest,ControlIdDiagnosticTest,BiometricDeviceManagerTest,StudentBiometricServiceTest`: 79 aprovados.
- Após acrescentar as proteções de teste para cancelamento nativo e exportação,
  somente `ControlIdBiometricReaderTest,ControlIdDiagnosticTest`: 38 aprovados.
  Total de 81 casos distintos aprovados; nenhuma suíte completa ou UI intocada.
- Empacotamento com `-DskipTests package`, nome habitual do executável.

Pré-validação: o leitor funcional tinha apenas dois IDs (597020994, 957872785),
ambos legíveis. O operador foi orientado a cadastrar a terceira digital pela
versão funcional preservada antes do ensaio. Nenhum cadastro experimental foi
iniciado sem os três reconhecimentos prévios.

Revisão final da recuperação: quando o valor original já era 1 e o equipamento
muda esse valor durante a operação, restaura 1 apenas após constatar a divergência.
Teste específico aprovado com a classe do adaptador (34 casos); nenhum módulo
intocado foi repetido. Total final: 82 casos distintos aprovados. JAR empacotado
com sucesso; primeiro empacotamento foi bloqueado na renomeação pelo sandbox e
foi repetido com autorização, sem testes adicionais. O JAR funcional preservado
continua com o SHA-256 original conferido.

A exportação cifrada dos templates e o ensaio experimental aguardam a conclusão
do terceiro cadastro funcional pelo operador e a liberação do leitor. A aprovação
física não foi presumida. O script de backup exige PowerShell 7 e a mesma conta
Windows para decifrar; sua cifragem/decifragem foi conferida com dados sintéticos,
sem acessar o leitor durante o cadastro realizado pelo operador.

### Resultado final do ensaio físico assistido — aprovado em 26/11/2026

Ambiente: iDBio Pro, firmware 1.6.4, SDK Java 1.7.0, COM5; banco SQLite isolado.
O operador confirmou os sinais auditivos e a desconexão/reconexão física do USB.
Os logs nativos confirmaram IDs, cadastro, retomada e identificações.

| Critério | Resultado observado |
| --- | --- |
| Três digitais antes do cadastro | SUCCESS: 597020994 (score 16208/qualidade 76), 957872785 (19292/83), 160378936 (15208/76) |
| Um cadastro experimental | Novo ID 556886592; CaptureAndEnroll SUCCESS |
| Três sinais nativos | Confirmados pelo operador |
| Buzzer | Get/Set/retornos SUCCESS; 0 → 1 → 0, readback de 0 antes da retomada |
| IDs preservados | Antes: 160378936, 597020994, 957872785. Depois: os três mais 556886592 |
| Quatro digitais após cadastro | SUCCESS para os quatro IDs no log, confirmado pelo operador |
| Reconexão lógica pelo sistema | Desconexão/inicialização SUCCESS; quatro IDs novamente reconhecidos |
| Aplicativo e USB reiniciados | Encerramento SUCCESS, novo processo e quatro IDs reconhecidos; power cycle confirmado pelo operador |
| Três ciclos ociosos após reinício | Timeouts naturais consecutivos às 00:38:02, 00:38:33 e 00:39:05, cada um seguido de comunicação positiva; operador confirmou silêncio no intervalo completo |

Backup realizado antes de qualquer cadastro experimental:
`biometric-test/private-backups/templates-20261126-002119-764.dpapi`.
Cifragem/decifragem conferidas; pasta com herança desabilitada e somente a conta
Windows atual com FullControl. O script foi ajustado para a limpeza de buffer
compatível com PowerShell e para não reaplicar uma ACL privada já válida. O
primeiro arquivo foi cifrado/verificado, mas o encerramento do script falhou;
a execução final concluiu sem erros. Conteúdo biométrico não foi exibido em logs.
Backup/SQLite e JAR funcional permanecem ignorados pelo Git. Não houve importação
ou restauração de templates; esse mecanismo não está homologado.

A cópia consistente do SQLite foi criada por conexão somente leitura na origem,
com `PRAGMA integrity_check` aprovado, em
`biometric-test/private-backups/validation-final-buzzer-20261126/`.
O novo vínculo de teste existe somente nessa cópia; o template 556886592 permanece
no leitor. Nenhum vínculo do banco habitual foi alterado pelo ensaio. O ID legado
900001 não constava do leitor antes do teste e não foi criado, alterado ou excluído.

A primeira inicialização por processo auxiliar não expôs janela no desktop; foi
encerrada por Platform.exit com cancelamento e encerramento nativos SUCCESS.
O ensaio efetivo foi iniciado pelo operador com `IniciarValidacaoBuzzer.cmd`,
que exige o banco isolado e registra em `target/phase445-final-buzzer-operator.log`.
Não foram criados workers/reservas na arquitetura nem modificadas regras acadêmicas.

82 casos automatizados distintos aprovados na implementação, suíte completa não
executada. Nesta rodada física, somente o script de backup e o iniciador foram
ajustados; não houve alteração Java nem repetição de testes de módulos intactos.
Executável validado: `target/wadahouse-0.1.0-SNAPSHOT.jar`.
SHA-256: `5AB3E90587C0A4F8C91A63249FCBBCCE8F1571DBBC7BF3C63D1827AF3836E158`.

Conclusão limitada ao ensaio: nenhuma reincidência observada neste leitor após o
recadastro manual anterior realizado pelo operador. Isso não estabelece a causa
da regressão passada nem garante outras combinações de firmware/equipamento.
A validação foi encerrada sem novos experimentos de buzzer ou alterações da fase 4.4.6.

## Controle experimental PASSIVE/MANAGED — 03/12/2026

Estado anterior preservado no commit `da92cc2`. A propriedade `wadahouse.biometric.buzzer-mode` / `WADAHOUSE_BIOMETRIC_BUZZER_MODE` passa a usar PASSIVE por padrão. Nesse modo o adaptador não configura nem restaura BUZZER_ON e não exige leitura do bipe para cadastrar. A proteção `BuzzerPolicySdk`, imediatamente antes do SDK delegado, bloqueia e registra qualquer tentativa inesperada de escrita. MANAGED mantém as rotinas anteriores, inclusive as restaurações por erro de identificação e por cancelamento de cadastro. A opção `buzzer-enabled` continua válida somente em MANAGED.

O console separado `DiagnosticoIDBio.ps1 -Buzzer -SkipBuild` aceita BUZZER_STATUS, BUZZER_ON e BUZZER_OFF, sem executar operações de bipe automaticamente. Usa uma sessão MANAGED explícita e confirma alterações por leitura; sair não restaura o estado. Não cadastrar nem identificar nesse console. Fechar a aplicação antes de usá-lo.

Leituras/escritas registram modo, data/hora com offset, origem, valor e retorno; bloqueios têm retorno NAO_EXECUTADO. Leituras posteriores registram o valor confirmado, e CaptureAndEnroll registra início/término, ID e retorno (SEM_RETORNO se houve exceção). Não registrar conteúdo de templates ou chave. Os modos somente leitura e de diagnóstico de templates também usam a proteção PASSIVE.

Não houve acesso ao leitor, mudança de parâmetros físicos, templates ou banco operacional. A estrutura de armazenamento, limiares, SDK e firmware permanecem preservados. A causalidade da falha histórica não é presumida. Não houve mudança de interface JavaFX; validação física fica pendente de autorização do operador.

### Arquivos da entrega experimental

- Produção: `BuzzerMode.java`, `BuzzerPolicySdk.java`, `ControlIdBiometricReader.java`, `ControlIdDiagnostic.java`, `TemplateDiagnostic.java`, `BiometricConfiguration.java` e `application.properties`.
- Testes: `PassiveBuzzerTest.java`, `BuzzerConsoleTest.java`, `ControlIdBiometricReaderTest.java` e `BiometricConfigurationTest.java`.
- Operação e documentação: `biometric-test/DiagnosticoIDBio.ps1`, `biometric-test/README.md`, `README.md` e este relatório.

### Testes automatizados

Comando direcionado:

```powershell
./mvnw.cmd -B test '-Dtest=PassiveBuzzerTest,BuzzerConsoleTest,ControlIdBiometricReaderTest,ControlIdDiagnosticTest,TemplateDiagnosticTest,BiometricConfigurationTest,StudentBiometricServiceTest,BiometricDeviceManagerTest,BiometricAttendanceMonitorTest,AttendanceAutomationTest,TrainingAttendanceServiceTest'
```

Resultado consolidado: **221 testes aprovados, sem falhas, erros ou ignorados após a repetição necessária**. A primeira execução teve 47 erros de preparação por AccessDenied ao configurar ACLs das chaves temporárias no sandbox. Somente `StudentBiometricServiceTest` e `BiometricDeviceManagerTest` foram repetidos com permissão adequada, aprovando seus 47 testes; nenhum código foi alterado para contornar essa restrição. Logs locais em `target/buzzer-policy-tests.log` e `target/buzzer-policy-service-retry.log`.

Os nove casos de PASSIVE cobrem inicialização, cadastro com sucesso/erro/cancelamento/exceção, cancelamento nativo, identificação positiva/negativa/com erro/exceção, reconexão, encerramento e bloqueio defensivo. Os 35 casos existentes do adaptador são executados explicitamente em MANAGED. Os cinco casos do novo console verificam ausência de operações automáticas, consulta, ordem escrita/leitura, retorno de erro e confirmação divergente. As regressões de serviços, monitor, automação, frequência, configuração e diagnóstico passaram com mocks e SQLite temporário. O parser PowerShell validou o script sem executá-lo. Não foram executados testes gráficos nem físicos.

### Empacotamento

`./mvnw.cmd -B -DskipTests package` concluiu com BUILD SUCCESS e gerou `target/wadahouse-0.1.0-SNAPSHOT.jar`, sem executar novamente os testes ou abrir a aplicação. Log local: `target/buzzer-policy-package.log`. Branch de entrega: `codex/experimental-buzzer-policy`.
