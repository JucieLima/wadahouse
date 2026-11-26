# Fase 4.4.2 — Identificação biométrica física: diagnóstico e correção

Data: 25/11/2026. Leitor: Control iD iDBio Pro, firmware 1.6.4, série `0D0100/00929E`,
porta `COM5`, serviço BioUSB em execução, Java 21 no Windows.

A identificação física foi corrigida no executável. Foram encontradas **duas causas
independentes** que impediam qualquer resposta ao aluno, ambas comprovadas com o
equipamento real:

1. a biometria real estava **desabilitada por padrão** e nenhum lançador a habilitava;
2. a sondagem ociosa de 20 s **cancelava a captura** e, neste firmware, deixava a
   operação nativa seguinte sem resposta — o monitor travava ~20 s após iniciar.

Depois das correções, o aplicativo conecta sozinho, permanece lendo o leitor e
cicla em espera sem travar (verificado em duas esperas consecutivas de ~30 s).

## 1. Causa raiz

### 1.1 Biometria desabilitada na configuração efetiva

`wadahouse.biometric.enabled` valia `false` por padrão. O bean `BiometricReader` é
condicional a `enabled=true`, e a configuração de execução do projeto
(`.run/WadaHouse - JAR local.run.xml`) passa apenas `--wadahouse.data-dir`; não há
`.env` nem `WADAHOUSE_BIOMETRIC_ENABLED` no ambiente. Em cadeia:

1. `BiometricConfiguration` não cria o `BiometricReader`.
2. `StudentBiometricService.enabled()` retorna `false`.
3. `AutomaticBiometricCoordinator.tick()` retorna na primeira linha
   (`if(!monitor.enabled())return;`), a cada 10 segundos.
4. Nenhuma chamada nativa acontece: `Init`, `CaptureAndIdentify` e sondagens nunca
   executam.
5. O terminal abre e permanece em "leitor indisponível", sem resposta à digital.

O fluxo nativo não estava quebrado: a identificação 1:N respondeu corretamente no
equipamento durante o diagnóstico (seção 2.2).

### 1.2 Sondagem por cancelamento travava o monitor

Com a biometria habilitada, o monitor iniciava, conectava e aguardava. Aos 20 s a
sondagem ociosa cancelava a captura; a captura retornava `ERROR_CAPTURE_CANCELED` e
a consulta ao dispositivo seguinte **nunca retornava**. O monitor ficava preso para
sempre em `MonitorLease.information()`, sem identificar mais nada.

Evidência de thread dump (`jcmd <pid> Thread.print`), reproduzida em três execuções
do aplicativo (10:36, 10:38 e 10:47); na última foi confirmada uma única instância
em execução, com o leitor livre antes da abertura:

```
"idbio-operation" ... java.lang.Thread.State: RUNNABLE
    at com.sun.jna.Native.invokeInt(Native Method)
    at CIDBio.CIDBio.GetDeviceInfo(CIDBio.java:285)
    at br.com.wadahouse.service.biometric.controlid.NativeControlIdSdk.information(...)

"biometric-attendance-monitor" ... WAITING (parking)
    at br.com.wadahouse.service.StudentBiometricService.await(...)
    at ...StudentBiometricService$MonitorLease.information(...)
    at br.com.wadahouse.service.BiometricAttendanceMonitor.run(...)
```

O equipamento informa `DETECT_TIMEOUT = 30000` (lido com `GetParameter`), portanto
uma captura ociosa termina sozinha em ~30 s — não era necessário cancelá-la para
sondar. A sondagem por cancelamento foi removida e cada ciclo passou a terminar
pelo timeout do próprio equipamento, seguido da consulta positiva ao dispositivo.

Transparência sobre o mecanismo: a mesma sequência (captura ociosa, cancelamento,
consulta) executada fora do aplicativo **não** travou — a consulta respondeu em
78 ms. O que está comprovado é o comportamento no aplicativo (3/3 travamentos no
mesmo ponto) e que removê-lo elimina o problema: duas esperas consecutivas de ~30 s
terminaram com consulta bem-sucedida e o monitor continuou ativo (seção 2.4). A
causa primária do travamento é o cancelamento da captura em espera neste firmware;
o motivo pelo qual o SDK só trava nesse contexto não foi isolado, e o código passou
a não depender dele.

### 1.3 Defeitos secundários corrigidos

| # | Defeito | Efeito no uso real |
|---|---|---|
| 1 | `CAPTURE` (dedo ausente/mal posicionado, erro de captura) era tratado como falha fatal | Monitor encerrava e o leitor ficava indisponível por até 10 s |
| 2 | Resultado de identificação repetido e idêntico não era publicado | A segunda leitura do mesmo aluno não aparecia no terminal |
| 3 | `recordAutomaticBiometric` concluía `NO_LESSON` antes de resolver o vínculo | Sem aula aberta, não mostrava o nome do aluno e uma digital sem vínculo era informada como "nenhuma aula" |
| 4 | Estados do terminal não distinguiam desabilitado, conectando e reconectando | Operador não diferenciava configuração desligada de falha de comunicação |

## 2. Evidências do diagnóstico

### 2.1 Ambiente

- `COM5` = "Dispositivo Serial USB" `USB\VID_3036&PID_0002&MI_00` (Control iD);
  `COM3`/`COM4` são portas Bluetooth e não pertencem ao leitor.
- Serviço `BioUSB` (Control iD - BioUSB) em execução.
- Parâmetros do leitor (`GetParameter`): `DETECT_TIMEOUT=30000`,
  `SIMILIARITY_THRESHOLD=12300`, `BUZZER_ON=1`, `TEMPLATE_FORMAT=ICS`, `ROTATION=30`.
- O equipamento **não** possui o template `900001` atualmente. Nenhuma digital foi
  criada, alterada ou removida em nenhuma etapa.

### 2.2 Sondagem direta do SDK (sem Spring, sem banco)

`target/phase442-probe/Probe.java`:

```
SetSerialCommPort=SUCCESS
Init=SUCCESS
info ret=SUCCESS model=iDBio Pro fw=1.6.4 serial=0D0100/00929E
ids ret=SUCCESS ids=[301015178, 338002347, 507878143, 853803767, 884582602]
identify#0 elapsedMs=6313 ret=SUCCESS id=884582602 score=20000
Terminate=SUCCESS
```

### 2.3 Timeout natural da captura ociosa

`Probe6` (duas capturas sem dedo, sem cancelamento):

```
identify1 ret=ERROR_CAPTURE_TIMEOUT elapsedMs=30339
info1 ret=SUCCESS
identify2 ret=ERROR_CAPTURE_TIMEOUT elapsedMs=30352
info2 ret=SUCCESS
```

Confirma que o equipamento encerra a espera sozinho e responde à consulta em
seguida — base da correção.

### 2.4 Execução do executável, antes e depois

**Antes (sondagem de 20 s)** — `target/phase442-biometria.log` e `-3.log`:

```
10:47:20 INFO  Monitor biométrico automático iniciado: leitor 0D0100/00929E (iDBio Pro)
10:47:40 DEBUG Operação nativa 'cancelar' retornou SUCCESS
10:47:40 DEBUG Operação nativa 'identificar' retornou ERROR_CAPTURE_CANCELED
   (nenhuma linha depois; thread dump preso em CIDBIO_GetDeviceInfo)
```

**Depois (timeout do equipamento)** — `target/phase442-biometria-4.log`:

```
10:59:17 INFO  Monitor biométrico automático iniciado: leitor 0D0100/00929E (iDBio Pro)
10:59:48 DEBUG Operação nativa 'identificar' retornou ERROR_CAPTURE_TIMEOUT (30.375 ms)
10:59:48 DEBUG Operação nativa 'informacoes' retornou SUCCESS
10:59:49 DEBUG Operação nativa 'informacoes' retornou SUCCESS
11:00:19 DEBUG Operação nativa 'identificar' retornou ERROR_CAPTURE_TIMEOUT (30.390 ms)
11:00:19 DEBUG Operação nativa 'informacoes' retornou SUCCESS
11:00:20 DEBUG Operação nativa 'informacoes' retornou SUCCESS
```

Duas esperas consecutivas de ~30 s concluídas, consulta positiva e monitor ativo.

## 3. Configuração efetivamente utilizada

| Item | Antes | Depois |
|---|---|---|
| `wadahouse.biometric.enabled` | `false` (padrão) | `true` (padrão) |
| Porta serial | `COM5` (nunca usada) | `COM5` (confirmada no equipamento) |
| Monitor automático | nunca iniciava | inicia na inicialização, sem login |
| Espera ociosa | cancelamento a cada 20 s (travava) | timeout do equipamento (30 s), sem cancelar |
| Desabilitar | padrão | `WADAHOUSE_BIOMETRIC_ENABLED=false` ou `--wadahouse.biometric.enabled=false` |

Em máquinas sem leitor, desabilitar explicitamente evita tentativas a cada 10 s; a
aplicação continua funcional e o Dashboard informa a indisponibilidade.

## 4. Arquivos modificados

- `src/main/resources/application.properties` — biometria habilitada por padrão.
- `src/main/java/br/com/wadahouse/config/BiometricConfiguration.java` — log da porta efetiva.
- `src/main/java/br/com/wadahouse/service/biometric/controlid/ControlIdBiometricReader.java` — log de início/fim das operações nativas e dos retornos do SDK.
- `src/main/java/br/com/wadahouse/service/AutomaticBiometricCoordinator.java` — log de configuração, reconexão e falha sem repetição excessiva.
- `src/main/java/br/com/wadahouse/service/BiometricAttendanceMonitor.java` — remoção da sondagem por cancelamento, `CAPTURE` como condição ociosa, publicação garantida de cada identificação e log do resultado 1:N.
- `src/main/java/br/com/wadahouse/service/ClassAttendanceService.java` — `recordAutomaticBiometric` resolve vínculo/aluno antes de concluir "sem aula".
- `src/main/java/br/com/wadahouse/controller/StudentTerminalController.java` — título "cadastro a verificar", estados desabilitado/conectando/reconectando e log de recebimento.
- `src/test/java/br/com/wadahouse/BiometricAttendanceMonitorTest.java` — quatro testes novos.
- `src/test/java/br/com/wadahouse/AttendanceAutomationTest.java` — três testes de sondagem substituídos por dois do ciclo de timeout.
- `src/test/java/br/com/wadahouse/StudentTerminalUiTest.java` — título esperado passa a ser o nome do aluno.
- `src/test/java/br/com/wadahouse/config/BiometricConfigurationTest.java` — guarda do padrão publicado.
- `AGENTS.md` — política permanente de testes direcionados; regra de espera ociosa atualizada.
- `README.md`, `biometric-test/README.md`, `docs/phase4-4-automation-and-terminal.md`, `docs/phase4-4-delivery-report.md` — configuração e comportamento atuais.
- `docs/phase4-4-2-delivery-report.md` — este relatório.

## 5. Correções realizadas

1. **Configuração**: `wadahouse.biometric.enabled=${WADAHOUSE_BIOMETRIC_ENABLED:true}`.
   O leitor passou a ser parte da operação, não um recurso atrás de variável oculta.
2. **Espera ociosa**: removida a sondagem que cancelava a captura a cada 20 s. Cada
   ciclo termina por identificação ou pelo `DETECT_TIMEOUT` do equipamento (~30 s) e
   é seguido de consulta positiva ao dispositivo. Nenhum cancelamento durante a
   espera; parada e pausa continuam cancelando e aguardando o retorno nativo.
3. **Captura sem dedo**: `TIMEOUT`, `CANCELED` e `CAPTURE` mantêm o monitor em espera
   com mensagem neutra ("Não foi possível ler a digital…"), sem confundir ausência de
   dedo com digital desconhecida e sem derrubar o leitor. `COMMUNICATION`,
   `NATIVE_LIBRARY`, `BUSY` e demais falhas continuam encerrando o ciclo para
   reconexão controlada.
4. **Publicação**: toda tentativa 1:N concluída publica um evento, mesmo repetindo o
   resultado anterior; o terminal volta a responder em leituras sucessivas.
5. **Sem aula elegível**: vínculo e aluno são resolvidos antes da conclusão. O
   terminal mostra o nome e orienta a tentar mais tarde; digital sem vínculo informa
   "cadastro a verificar" também quando não há aula aberta. A captura independe de
   existir aula — a elegibilidade é avaliada depois.
6. **Estado real**: o terminal distingue "monitoramento desabilitado", "conectando",
   "aguardando digital", "desconectado/falha de comunicação — tentando reconectar",
   "pausado", "encerrando" e "sessão encerrada". `monitor.running()` isolado não é
   mais apresentado como leitor disponível.
7. **Logs**: configuração efetiva e porta na inicialização; início/fim e retorno de
   cada operação nativa; resultado da identificação; publicação; recebimento no
   terminal; reconexão. Sem imagens, templates, senhas ou amostras; a espera ociosa
   não gera linhas por ciclo.

Nenhuma regra acadêmica, de auditoria, de exclusividade do leitor ou de proteção
contra faltas indevidas foi alterada. `StudentTerminalWindow`, `TerminalScreenPlacement`,
`ControlIdSdk` e o contrato `BiometricReader` permanecem intactos.

## 6. Testes automatizados

Política direcionada (`AGENTS.md`), uma bateria ao final sobre os componentes alterados:

| Comando | Resultado |
|---|---|
| `./mvnw.cmd -B -DskipTests compile` | BUILD SUCCESS — 108 fontes |
| `./mvnw.cmd -B test -Dtest=BiometricAttendanceMonitorTest,BiometricConfigurationTest,AttendanceAutomationTest,ControlIdBiometricReaderTest` | 93 testes, 0 falhas, 0 erros (33 + 3 + 31 + 26) |
| `./mvnw.cmd -B test -Dtest=StudentTerminalUiTest -Dwadahouse.terminalUiTest=true` | 1 teste, 0 falhas |
| `./mvnw.cmd -B -DskipTests package` | BUILD SUCCESS — `target/wadahouse-0.1.0-SNAPSHOT.jar` (38.159.064 bytes, SHA-256 `53be2b715a25a01d7a972df4a317648a79f6a75009e8fa36b64385af90c34240`) |

Testes novos em `BiometricAttendanceMonitorTest`: `captureFailureKeepsMonitoringInsteadOfStopping`,
`repeatedIdenticalIdentificationIsPublishedEachTime`,
`automaticIdentificationWithoutOpenLessonStillNamesTheStudent`,
`automaticIdentificationWithoutOpenLessonReportsUnlinkedFinger`.
Em `BiometricConfigurationTest`: `shippedConfigurationEnablesTheReaderByDefault`.
Em `AttendanceAutomationTest`, os três casos de sondagem por cancelamento foram
substituídos por `idleCaptureTimeoutConfirmsTheReaderWhileKeepingItsExclusiveLease`
e `failedIdleDeviceQueryDoesNotCertifyCollection`, que cobrem o ciclo por timeout.

A suíte completa (`./mvnw.cmd -B verify`) **não** foi executada nesta entrega,
conforme a política direcionada; permanece disponível para a versão candidata.

## 7. Testes físicos

Executados nesta entrega, com o equipamento real:

| Verificação | Resultado |
|---|---|
| Porta e serviço (COM5 / BioUSB) | Confirmados |
| `Init`, `GetDeviceInfo`, `GetTemplateIDs` | SUCCESS (iDBio Pro, fw 1.6.4) |
| Identificação 1:N no SDK | SUCCESS, template 884582602, 6,3 s |
| `DETECT_TIMEOUT` do equipamento | 30.000 ms; duas capturas ociosas terminaram em ~30,3 s |
| Inicialização automática do monitor no executável | Confirmada no log, sem login |
| Comunicação pelo adaptador do aplicativo | Confirmada (`inicializar` SUCCESS) |
| Espera ociosa com o monitor ativo | Duas esperas consecutivas concluídas, consulta positiva, sem travar |
| Sondagem antiga por cancelamento | Reproduziu o travamento em 3 execuções (documentado) |

Pendente de execução assistida (exige um dedo no sensor e uma aula de teste): as
respostas do terminal a digital desconhecida, aluno sem aula elegível, registro de
presença, duplicidade, empate, desconexão/reconexão do cabo e continuidade após
fechar/reabrir o terminal. O roteiro está na seção 9. **A integração física não é
declarada homologada** por estes resultados parciais.

Critérios de aceitação:

| # | Critério | Situação |
|---|---|---|
| 1 | Inicialização automática | Comprovado no equipamento |
| 2 | Comunicação efetiva | Comprovado no equipamento |
| 3 | Digital desconhecida responde | Automatizado; validação física pendente |
| 4 | Digital cadastrada identificada | Comprovado no SDK (884582602); pendente pela interface |
| 5 | Aluno sem aula elegível | Automatizado; validação física pendente |
| 6 | Presença com aula elegível | Automatizado; validação física pendente |
| 7 | Presença duplicada | Automatizado; validação física pendente |
| 8 | Desconexão detectada | Automatizado; validação física pendente |
| 9 | Recuperação após reconexão | Automatizado; validação física pendente |
| 10 | Monitoramento contínuo ao fechar/reabrir o terminal | Automatizado; validação física pendente |

## 8. Logs

O aplicativo grava no console; para arquivo, informe `--logging.file.name`:

```powershell
java -jar .\target\wadahouse-0.1.0-SNAPSHOT.jar `
  --wadahouse.data-dir=C:\WadaHouse-validacao-442 `
  --logging.file.name=logs\phase442-biometria.log `
  --logging.level.br.com.wadahouse.service.biometric=DEBUG
```

- `INFO`: configuração, conexão, resultado da identificação, publicação e reconexão.
- `DEBUG` em `br.com.wadahouse.service.biometric`: início/fim e retorno de cada
  operação nativa (sem dados biométricos).
- Evidências desta entrega: `target/phase442-biometria.log` (execução inicial),
  `-2.log` e `-3.log` (reprodução do travamento) e `-4.log` (execução final).
- No IntelliJ, a saída aparece no console da configuração "WadaHouse - JAR local".

## 9. Reprodução e validação manual

Banco isolado; não use o banco operacional nem digitais de alunos reais.

```powershell
# 1. Encerrar qualquer instância aberta do WadaHouse (o leitor aceita uma sessão por vez).
# 2. Banco isolado com uma conta administrativa descartável:
java -jar .\target\wadahouse-0.1.0-SNAPSHOT.jar `
  --wadahouse.data-dir=C:\WadaHouse-validacao-442 `
  --logging.file.name=logs\phase442-biometria.log `
  --logging.level.br.com.wadahouse.service.biometric=DEBUG `
  --wadahouse.bootstrap.username=validacao442 `
  --wadahouse.bootstrap.name="Validacao 442" `
  --wadahouse.bootstrap.password-hash="<hash BCrypt de custo 12 a 16>"
```

3. Entre com a conta criada e abra **Monitor biométrico** no menu lateral.
4. Confirme no terminal: "Leitor ativo — aguardando digital" (não "indisponível").
5. Aguarde mais de um minuto: o log deve mostrar ciclos `ERROR_CAPTURE_TIMEOUT`
   seguidos de `informacoes SUCCESS`, e o terminal deve continuar aguardando.
6. Apresente uma digital **não cadastrada** no aplicativo: "Digital reconhecida —
   cadastro a verificar" (se o ID existir no leitor) ou "Digital não reconhecida".
7. Cadastre um aluno fictício, vincule uma digital de teste (Alunos → Biometria real)
   e repita: sem aula aberta, o terminal deve exibir o **nome** e orientar a tentar
   mais tarde.
8. Crie e inicie uma aula de teste com o aluno matriculado; nova leitura deve
   registrar a presença com boas-vindas. Repita: "presença já registrada".
9. Desconecte o cabo USB durante a espera: o terminal deve informar indisponibilidade;
   reconecte e confirme a retomada automática em até 10 s.
10. Feche e reabra o terminal: o monitoramento deve continuar sem reiniciar o serviço.
11. Ao final, apague `C:\WadaHouse-validacao-442` para descartar o banco de teste.

Preservação: nenhuma etapa cria, altera ou exclui digitais do equipamento.

## 10. Limitações e pendências

- **Validação física completa pendente**: comunicação, inicialização automática,
  espera ociosa e identificação 1:N foram confirmadas no equipamento, mas as respostas
  do terminal com um dedo não foram observadas nesta execução; o roteiro da seção 9
  permanece necessário para homologar os critérios 3 a 10.
- **Mecanismo do travamento**: o cancelamento da captura em espera travava a operação
  nativa seguinte no aplicativo (3/3), mas a mesma sequência isolada não travou. O
  código deixou de depender desse cancelamento; a causa interna do SDK não foi
  isolada.
- **Dependência do timeout do equipamento**: a cobertura de disponibilidade passa a
  depender de `DETECT_TIMEOUT` (30 s neste leitor). Se um equipamento for configurado
  com timeout acima de 35 s, `OperationalAvailability` recusa o ciclo e nenhuma falta
  automática é concluída — comportamento seguro, mas a aula fica aberta para revisão.
  Manter o parâmetro em até 30 s.
- **Encerramento durante captura**: fechar a aplicação com captura nativa ativa pode
  registrar `TIMEOUT` ao encerrar o adaptador (documentado desde a fase 3). O processo
  encerra em seguida e o leitor fica livre para a próxima execução.
- **Sem leitor na máquina**: com o novo padrão, a aplicação tenta conectar a cada 10 s
  e registra o aviso no Dashboard. Desabilite explicitamente onde não houver equipamento.
- **Ambiente**: um único leitor, uma porta (`COM5`) e um firmware (1.6.4). Outras
  combinações de firmware/SDK não foram testadas.
- **Suíte completa**: não executada nesta entrega, por decisão de política; os testes
  existentes foram preservados para a execução consolidada.
