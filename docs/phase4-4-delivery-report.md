# Entrega — WadaHouse fase 4.4

Data: 21/11/2026. Implementação e verificações automatizadas concluídas. Integração física não validada nesta entrega.

## 1. Resumo executivo

A fase acrescenta início automático de sessões existentes, coleta antecipada, seleção acadêmica da aula, atribuição persistente de empates, encerramento seguro, acompanhamento positivo da disponibilidade e terminal independente do aluno. A geração de sessões continua explícita. Uma aula sem comprovação integral da coleta permanece aberta e não recebe faltas automáticas.

O trabalho foi dividido em etapas internas de política temporal/persistência, transições, monitor/telemetria, interfaces e regressões. Os testes intermediários identificaram problemas de gravação da telemetria, proteção da navegação e carimbo temporal; foram corrigidos antes da verificação consolidada. Bancos operacionais e digitais reais não foram utilizados.

## 2. Componentes criados, modificados e reutilizados

Novos arquivos Java, relativos a `src/main/java/br/com/wadahouse`:

- `service/CollectionWindow.java`: cálculo e limites inclusivos.
- `service/SessionAutomationService.java`: reconciliação e ciclo acadêmico.
- `config/AttendanceAutomationScheduler.java`: execução independente da interface.
- `service/AutomaticBiometricCoordinator.java`: conexão e reconexão controladas.
- `service/OperationalAvailability.java`: comprovação positiva e veto por falhas.
- `repository/AttendanceAutomationRepository.java`: migrações, pendências, notificações e telemetria.
- `service/OperationalDashboardService.java` e `controller/OperationalDashboardController.java`: consulta autorizada, conferência e atribuição.
- `controller/StudentTerminalController.java`, `view/StudentTerminalWindow.java` e `view/TerminalScreenPlacement.java`: apresentação, janela e monitores.

Reutilizados e modificados: `AcademicOperations`, `ClassAttendanceService`, `TrainingSessionService`, `TrainingSessionRepository`, `BiometricAttendanceMonitor`, `BiometricIdentification`, `StudentBiometricService`, `BiometricReader`, `ControlIdBiometricReader`, `BiometricConfiguration`, serviços/repositório/controller de Configurações, controllers principal/Dashboard/aulas/monitor e o carregador `TrainingSessionView`.

Views novas: `fxml/student-terminal.fxml` e `fxml/operational-dashboard.fxml`. Ajustadas: Configurações, janela principal, monitor, CSS compartilhado e `application.properties`. Layouts permanecem em FXML. Testes novos: `AttendanceAutomationTest`, `StudentTerminalUiTest` e `OperationalDashboardUiTest`. Fixtures e regressões existentes foram ajustadas às novas regras, mantendo leitores mockados. README, AGENTS, design system e guias das fases 4.2/4.3 receberam referências ao comportamento vigente.

## 3. Banco e migrações

São sete tabelas aditivas: `attendance_automation_settings`, `session_collection_policy`, `attendance_notice`, `biometric_pending`, `biometric_pending_candidate`, `biometric_availability` e `attendance_automation_event`. A política por sessão é separada da configuração global. Não houve recriação do banco, exclusão de dados, remoção de triggers acadêmicos ou alteração do marco `academic_calendar_epoch`.

As migrações usam CREATE IF NOT EXISTS e inserção inicial idempotente da tolerância de 50%. Unicidade aluno/aula, revisões, chaves estrangeiras e bloqueio acadêmico existentes são preservados. A atribuição de uma pendência, a presença e seus eventos são persistidos na mesma transação.

## 4. Regras de negócio implementadas

- SCHEDULED → IN_PROGRESS no horário, com idempotência e eventos de automação. Intervenções humanas autorizadas continuam disponíveis.
- Coleta entre início − 15 minutos e início + duração × percentual, incluindo os dois limites. Cálculo em nanossegundos; identificação carimbada dentro da tarefa nativa Control iD antes de publicar o resultado.
- Percentual inteiro de 1 a 100%, padrão 50%, salvo com a revisão dos dados/logotipo. Uma janela já aberta preserva seu percentual.
- Matrícula no início concreto, aluno e turma ativos; a aula de início mais recente tem precedência, incluindo a antecipação.
- Empate persiste identificação e candidatas. Releitura reutiliza pendência ou presença existente. A decisão posterior dispensa nova digital, revalida a aula e é auditada mesmo quando reutiliza presença manual.
- Presença manual excepcional exige autorização, confirmação e justificativa; não cria matrícula. A origem de presença existente permanece preservada.
- Aulas concluídas bloqueiam novas inclusões, correções e reabertura. Presenças antecipadas e pendências impedem reagendamento/cancelamento que retire o contexto da leitura.
- Sem cobertura integral, com falha ou pendência, não há faltas nem encerramento automáticos. Encerramento manual também exige resolver identificações pendentes.

A restrição de alteração de aulas concluídas substitui a inclusão histórica da fase 4.2, conforme o escopo solicitado para a fase 4.4.

## 5. Serviço de automação

O Spring executa o ciclo a cada segundo e as tentativas de conexão a cada 10 segundos, com executores separados. Aulas fora da coleta e revisões já notificadas não adquirem continuamente o bloqueio de escrita. A operação automática é interna à aplicação e independe de login/página. Não concede novos papéis ou permissões humanas.

`WADAHOUSE_AUTOMATION_ENABLED=false` / `--wadahouse.automation.enabled=false` desativa o agendador. O leitor exige a configuração real existente `wadahouse.biometric.enabled=true` e a porta adequada. Os testes usam automação desativada e acionam explicitamente os serviços com relógio controlado.

A auditoria distingue SYSTEM. Como o esquema antigo exige uma conta em `recorded_by`/`actor_id`, a conta criadora da aula funciona como referência cadastral; eventos e justificativas identificam a execução automática. Não é criada conta fictícia. Ausências automáticas reutilizam a origem MANUAL do esquema existente, com justificativa e evento SYSTEM explícitos.

## 6. Terminal biométrico

Janela JavaFX não modal, redimensionável, sem regras acadêmicas próprias. Exibe sucesso somente após persistência confirmada, além das mensagens de duplicidade, matrícula, aula indisponível, digital desconhecida, empate e falha. Respostas sucessivas são apresentadas em ordem por aproximadamente cinco segundos; repetição contínua da mesma resposta é agrupada.

O terminal prefere o primeiro monitor secundário disponível e maximiza normalmente. A mudança da lista de Screen reposiciona a janela em área visível. Com um monitor, permanece uma janela independente. Fechar/minimizar não controla o leitor. A abertura é autorizada pelo Dashboard; o serviço funciona com o terminal fechado.

## 7. Disponibilidade operacional

São persistidos períodos confirmados e falhas, com identificador exclusivo por execução. Uma sequência de ciclos nativos concluídos e consultas positivas ao dispositivo pode formar cobertura contínua. Há limite de dois segundos entre ciclos e de 35 segundos para confirmação do ciclo.

Na espera sem digitais, sondagens a cada 20 segundos concluem o cancelamento/captura nativos, verificam a comunicação e retomam a captura mantendo a reserva. Cancelamento isolado não certifica funcionamento. Erro de cancelamento ou ausência de confirmação informa indisponibilidade; a reserva permanece até o retorno nativo efetivo. Sondagens não produzem avisos falsos de digital desconhecida.

> Substituído na fase 4.4.2: no iDBio Pro com firmware 1.6.4 o cancelamento da captura em espera deixava a operação nativa seguinte (consulta ao dispositivo) sem resposta, travando o monitor. A espera ociosa passou a usar o `DETECT_TIMEOUT` do próprio equipamento. Ver `docs/phase4-4-2-delivery-report.md`.

Pausa/parada invalidam a cobertura imediatamente em memória. Falha dentro da janela veta o encerramento, mesmo sobreposta a períodos positivos. Telemetria não persistida ou retrocesso do relógio bloqueia a comprovação durante a execução. Não há continuidade presumida através de reinicializações. A resolução temporal do protocolo não equivale a certificação física entre observações.

## 8. Interrupções e recuperação

A inicialização reconcilia aulas abertas vencidas ou não iniciadas. Elas recebem notificação única e conferência administrativa; não são iniciadas ou concluídas retroativamente. Lacunas relevantes do agendador e falhas transacionais também preservam a aula para revisão.

O Dashboard mostra estado do monitor, identificação do aluno/aula nas notificações, acesso direto à gestão da sessão e resolução de empates. Chaves estáveis evitam multiplicação de avisos. O rascunho de atribuição é preservado em falhas e protegido na navegação/logout/fechamento. Uma sessão de login anterior não consegue atribuir presença.

O monitor automático continua ao navegar. Logout fecha o terminal e invalida o monitor humano; o modo da aplicação é independente. Fechamento controlado pede parada e aguarda o fluxo nativo. A reconexão só ocorre após a captura e o cancelamento anteriores terminarem.

## 9. Testes executados

Resultado consolidado: **aprovado**. `phase44-delivery-verify.log` registra 235 casos: 223 executados, zero falhas/erros e 12 testes JavaFX opt-in ignorados nessa invocação. Oito testes gráficos foram ativados separadamente, todos aprovados.

| Verificação | Resultado |
| --- | --- |
| `AttendanceAutomationTest` | 33 aprovados, incluindo limites, sondagens, reinício, concorrência e rollback. |
| `BiometricAttendanceMonitorTest` | 29 aprovados. |
| `TrainingAttendanceServiceTest` | 25 aprovados. |
| `ControlIdBiometricReaderTest` | 26 aprovados, com SDK mockado e carimbo na tarefa nativa. |
| `AcademySettingsServiceTest` | 7 aprovados. |
| Suíte geral `verify` | 223 executados, zero falhas/erros; JAR padrão gerado. |
| JavaFX: terminal, painel operacional, monitor, aulas, configurações, Dashboard, navegação, cadastro biométrico | 8 invocações, todas aprovadas. |

A regressão específica de automação/adaptador também passou com 54 casos na etapa anterior; as extensões finais de sondagem e auditoria foram verificadas pela suíte geral. A bateria de fronteira temporal/adaptador passou com 27 casos. Logs finais foram preservados em `verification/phase44`.

Os testes de perfil, turmas, autocomplete e máscaras permanecem opt-in sem ativação gráfica nesta entrega; as regressões de serviço correspondentes foram incluídas no `verify` quando existentes.

Comando geral:

```powershell
.\mvnw.cmd -B verify
```

Regressões específicas executadas durante as etapas:

```powershell
.\mvnw.cmd -B test '-Dtest=TrainingAttendanceServiceTest,AcademySettingsServiceTest'
.\mvnw.cmd -B test '-Dtest=AttendanceAutomationTest,BiometricAttendanceMonitorTest,TrainingAttendanceServiceTest,AcademySettingsServiceTest'
.\mvnw.cmd -B test '-Dtest=AttendanceAutomationTest,ControlIdBiometricReaderTest'
.\mvnw.cmd -B test '-Dtest=AttendanceAutomationTest#nativeCompletion*+backwardsClock*,ControlIdBiometricReaderTest'
```

JavaFX, cada linha em uma invocação Maven separada:

```powershell
.\mvnw.cmd -B test '-Dtest=StudentTerminalUiTest' '-Dwadahouse.terminalUiTest=true'
.\mvnw.cmd -B test '-Dtest=OperationalDashboardUiTest' '-Dwadahouse.operationsUiTest=true'
.\mvnw.cmd -B test '-Dtest=BiometricMonitorUiTest' '-Dwadahouse.monitorUiTest=true'
.\mvnw.cmd -B test '-Dtest=TrainingSessionUiTest' '-Dwadahouse.sessionsUiTest=true'
.\mvnw.cmd -B test '-Dtest=AcademySettingsUiTest' '-Dwadahouse.settingsUiTest=true'
.\mvnw.cmd -B test '-Dtest=DashboardUiTest' '-Dwadahouse.dashboardUiTest=true'
.\mvnw.cmd -B test '-Dtest=NavigationUiTest' '-Dwadahouse.uiTest=true'
.\mvnw.cmd -B test '-Dtest=StudentBiometricUiTest' '-Dwadahouse.biometricUiTest=true'
```

Cobertura: limites exatos e fracionários; carimbo nativo com observação atrasada; início/fechamento; concorrência; matrícula; exceção manual; persistência do empate e resolução sem recaptura; origem e auditoria; rollback de presença/faltas/decisão; reinício; falhas e ausência de telemetria; sondagens sem digitais e cancelamento nativo; bloqueio de alterações concluídas; proteção de login; política de monitores; terminal minimizado/fechado e respostas ordenadas.

Configurações, monitor, calendário e Dashboard foram verificados em 1366×768, 1680×900 e 1920×1080 com os testes existentes. O terminal e o cartão operacional têm teste próprio nessas resoluções; o painel operacional verifica teclado e abertura da gestão contextual. Evidências consolidadas estão em `verification/phase44`: capturas do terminal, painel operacional, calendário/gestão, monitor, Configurações e Dashboard. Os testes inspecionam rolagem, teclado e limites horizontais dos controles; tabelas preservam sua rolagem própria.

## 10. Limitações e pendências

- A integração física e a conexão/desconexão de monitores reais não foram validadas. A escolha de um/dois monitores e o fallback são testados com áreas simuladas; a Stage e seu ciclo de vida são verificados por JavaFX.
- O protocolo exige retornos efetivos do SDK. Captura/cancelamento que não retorna mantém a reserva, impede reconexão concorrente e não gera cobertura suficiente para faltas automáticas.
- A automação usa granularidade de execução de aproximadamente um segundo, sujeita ao escalonamento do sistema. A marca temporal da identificação vem da tarefa nativa.
- Mudanças de relógio, lacunas e evidência insuficiente encaminham para conferência. Esta entrega prioriza manter a aula aberta em situações não comprovadas.
- Não há reabertura ou correção de aulas concluídas. Conferir tudo antes do fechamento definitivo.
- Os testes gráficos restantes, não afetados diretamente, não foram ativados nesta entrega: perfil, turmas, autocomplete e máscaras. Seus testes de serviço compõem a suíte geral quando aplicáveis.

## 11. Validação com leitor físico

Pendente de execução assistida. Seguir o roteiro completo em [fase 4.4](phase4-4-automation-and-terminal.md#roteiro-físico-assistido--pendente), com `wadahouse.data-dir` isolado, dados fictícios autorizados e preservação do template 900001. Confirmar identificação, sondagens ociosas, cancelamento/reconexão, desconexões durante a coleta, reinício, limites temporais e encerramento antes de declarar aprovação física.

## 12. Operação cotidiana

Gerar/cadastrar as sessões antecipadamente e deixar o app aberto antes da coleta. Conferir o estado do leitor no Dashboard; abrir o terminal quando necessário. Resolver empates e completar presenças manuais justificadas nas aulas notificadas. Usar o acesso da notificação para conferir a sessão, revisar o resumo e encerrar manualmente. Parar o monitor e aguardar liberação antes de cadastrar digitais ou fazer manutenção, retomando depois.

Executável de entrega: `target/wadahouse-0.1.0-SNAPSHOT.jar`. Identidade WadaHouse e nome padrão preservados.

## Artefato verificado

- Executável: `target/wadahouse-0.1.0-SNAPSHOT.jar` (38,156,183 bytes).
- SHA-256: `e216b4159f1d5a10b06683dc6a1753ea63758ce85527baa61fd9cc2ee2bfd364`.
- 230 entradas de classes/recursos do JAR conferidas byte a byte com `target/classes`, incluindo os FXML novos e a identificação temporal. Manifesto aponta para `br.com.wadahouse.Launcher`.
- Detalhes em `verification/phase44/package-check.json`. O aplicativo operacional não foi aberto para validar hardware; o empacotamento não representa aprovação física.
