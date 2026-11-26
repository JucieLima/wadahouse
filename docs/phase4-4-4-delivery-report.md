# Fase 4.4.4 — Gestão central do leitor biométrico

## Objetivo

Permitir cadastro de digitais e operações técnicas enquanto a identificação automática está ativa, sem que o operador precise conectar, pausar ou reconectar manualmente o leitor.

## Causa do defeito

`StudentBiometricService` possui uma única porta nativa (`busy`). O `BiometricAttendanceMonitor` mantinha essa porta reservada durante toda a execução (`MonitorLease`). O cadastro chamava `exclusiveReader()` e falhava com:

> O leitor está ocupado por outra operação.

Não existia transferência da reserva: havia apenas tentativa de tomá-la, enquanto o monitor continuava dono do leitor.

## Solução

Foi introduzido `BiometricDeviceManager` como único ponto operacional do equipamento. Ele reaproveita `StudentBiometricService`, `BiometricAttendanceMonitor`, `BiometricReader` e as regras acadêmicas existentes; não cria segundo worker, segundo agendamento nem segunda reserva.

Fluxo de uma operação exclusiva:

1. `manager.exclusive()` valida `MANAGE_BIOMETRICS` e registra a solicitação.
2. `monitor.prepareExclusive()` impede novos ciclos de identificação e publica `PREPARING_EXCLUSIVE`/`EXCLUSIVE_OPERATION`.
3. A captura nativa em andamento **retorna naturalmente**; não há cancelamento periódico nem sondagem do aparelho.
4. O monitor libera o `MonitorLease` e só então completa o sinal de transferência.
5. A operação é executada com a porta já livre.
6. `finishExclusive()` retoma o monitoramento automaticamente apenas se ele estava ativo e não foi explicitamente pausado/parado.

A retomada respeita `automaticSuppressed`, logout, troca de sessão e fechamento controlado. `AutomaticBiometricCoordinator` ignora reservas legítimas (`exclusiveHold`). Cancelamentos antes da aquisição apenas abandonam a solicitação; depois da aquisição, o cancelamento perturbador pertence à própria operação nativa.

Durante a indisponibilidade da coleta por cadastro/manutenção, a disponibilidade é marcada como interrompida. Não são geradas faltas artificiais, não há encerramento automático de aula e nenhuma presença é inferida da leitura de diagnóstico.

## Interface

### Alunos → biometria real

- Removidos **Conectar leitor** e **Identificar aluno** da tela operacional de cadastro.
- Mantidos seleção de dedo, cadastro, conferência, vínculo de ID existente, desvínculo e exclusão.
- **Cancelar captura** continua disponível também durante a espera pela transferência.
- Status do equipamento consultado na abertura e nas conferências: fabricante/modelo, firmware, serial e estado do monitor.
- Mensagem de preparação exibida textualmente:

  > Preparando leitor biométrico para o cadastro. Aguarde alguns instantes.

### Terminal do aluno

Enquanto o cadastro detém o leitor, o terminal mostra exatamente:

> Leitor temporariamente ocupado. Aguarde a conclusão do cadastro.

Ao terminar, volta à espera sem intervenção.

### Configurações da Academia → Leitor biométrico

- Seção com estado, modelo, serial, porta, firmware, SDK, timeout, buzzer, modo e quantidade de digitais lidas do aparelho.
- Ações: testar comunicação, testar identificação, informações do dispositivo e reconectar.
- Teste de identificação usa somente `StudentBiometricService.identify()`: não registra presença, não cria vínculo e não altera digitais.
- Ações técnicas respeitam `MANAGE_ACADEMY_SETTINGS` na página e `MANAGE_BIOMETRICS` no gestor.

## Arquivos principais

- `src/main/java/br/com/wadahouse/service/BiometricDeviceManager.java`
- `src/main/java/br/com/wadahouse/service/BiometricAttendanceMonitor.java`
- `src/main/java/br/com/wadahouse/service/StudentBiometricService.java`
- `src/main/java/br/com/wadahouse/service/AutomaticBiometricCoordinator.java`
- `src/main/java/br/com/wadahouse/service/biometric/BiometricReader.java`
- `src/main/java/br/com/wadahouse/service/biometric/controlid/ControlIdBiometricReader.java`
- `src/main/java/br/com/wadahouse/controller/StudentBiometricController.java`
- `src/main/java/br/com/wadahouse/controller/StudentTerminalController.java`
- `src/main/java/br/com/wadahouse/controller/AcademySettingsController.java`
- `src/main/resources/fxml/academy-settings.fxml`
- `src/main/resources/fxml/student-biometrics.fxml`

## Validações executadas

### Não JavaFX

| Comando | Resultado |
| --- | --- |
| `.\mvnw.cmd -B '-Dtest=BiometricDeviceManagerTest,StudentBiometricServiceTest' test` | 37 testes, 0 falhas, 0 erros |
| `.\mvnw.cmd -B '-Dtest=TrainingAttendanceServiceTest,AttendanceAutomationTest,ControlIdBiometricReaderTest,AcademySettingsServiceTest' test` | 93 testes, 0 falhas, 0 erros |
| `BiometricAttendanceMonitorTest` em lotes pequenos com `-Dtest=BiometricAttendanceMonitorTest#...` | 34 casos, 0 falhas, 0 erros |
| Subconjunto do monitor após a uniformização da mensagem de estado parado | 4 testes, 0 falhas, 0 erros |

`BiometricAttendanceMonitorTest` foi dividido porque a classe inteira em uma única JVM derruba o processo nativo do SQLite (`Exit Code: -1073740791`) ao acumular dezenas de contextos Spring. Todos os casos passaram quando executados em lotes de três a cinco métodos, incluindo o teste com dois contextos isolado.

### JavaFX — invocações separadas

| Comando | Resultado |
| --- | --- |
| `.\mvnw.cmd -B '-Dtest=StudentBiometricUiTest' '-Dwadahouse.biometricUiTest=true' test` | 1 teste, 0 falhas, 0 erros |
| `.\mvnw.cmd -B '-Dtest=AcademySettingsUiTest' '-Dwadahouse.settingsUiTest=true' test` | 1 teste, 0 falhas, 0 erros |
| `.\mvnw.cmd -B '-Dtest=StudentTerminalUiTest' '-Dwadahouse.terminalUiTest=true' test` | 1 teste, 0 falhas, 0 erros |
| `.\mvnw.cmd -B '-Dtest=OperationalDashboardUiTest' '-Dwadahouse.operationsUiTest=true' test` | 1 teste, 0 falhas, 0 erros |

Uma execução inicial de `AcademySettingsUiTest` falhou em uma asserção de foco por TAB; a nova execução da mesma suíte passou integralmente.

### Compilação e empacotamento

- `.\mvnw.cmd -B -DskipTests test-compile` — sucesso.
- `.\mvnw.cmd -B -DskipTests package` — sucesso.
- Executável: `target/wadahouse-0.1.0-SNAPSHOT.jar` (39.983.089 bytes).
- A suíte completa `./mvnw.cmd -B verify` não foi executada, conforme a política de testes direcionados.

## Validação física e limitações

- Não foi realizada validação com iDBio Pro físico; não há aprovação física presumida. Ela permanece pendente, assistida e em banco isolado.
- O template `900001` foi preservado nos testes; nenhum teste automatizado acessou hardware real.
- O travamento da JVM ao executar `BiometricAttendanceMonitorTest` inteiro em um único fork é uma limitação ambiental observada com múltiplos contextos SQLite; a cobertura dos casos foi mantida por lotes.
- Não foram verificadas resolutions adicionais além dos tamanhos já exercitados pelos testes gráficos existentes (1366×768, 1680×900 e 1920×1080).
