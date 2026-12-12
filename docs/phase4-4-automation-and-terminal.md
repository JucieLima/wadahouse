# Fase 4.4 — Automação de aulas e terminal biométrico

Implementação de 21/11/2026. A validação automatizada e a validação física são etapas distintas. Nenhum teste desta entrega utiliza digitais, frequência operacional ou equipamento real.

## Resumo e escopo

Aulas concretas existentes iniciam pelo agendador. A geração continua explícita, como na fase 4.2. A coleta abre 15 minutos antes e encerra no início mais a tolerância percentual da duração (50% inicialmente). Os dois limites são inclusivos, com precisão de nanossegundos. O adaptador Control iD carimba a identificação na própria tarefa nativa antes de completar o future; atrasos do polling ou do banco não deslocam uma leitura concluída no limite. A coleta antecipada registra presença sem iniciar academicamente a aula.

Na 0.9.3/Etapa 1, a seleção de presença usa matrícula vigente no instante efetivo da identificação, aluno ativo e turma ativa. O mesmo instante original é revalidado ao resolver um empate, mesmo após terminar a matrícula ou fechar a coleta; a aula deve continuar aberta. Entre candidatas, vence o início mais recente, mesmo futuro. Empates geram uma identificação persistente com aluno, série/ID de referência, instante e candidatas; não são armazenadas amostras ou imagens biométricas. Uma presença existente nas candidatas evita nova atribuição em releituras. Unicidade aluno/aula e bloqueio acadêmico continuam vigentes.

Aulas concluídas não aceitam inclusões históricas, correções ou reabertura nesta fase. A API antiga de inclusão histórica responde com orientação; o botão foi ocultado. A correção justificada permanece disponível enquanto a aula está em andamento. Esta decisão substitui a permissão de alteração histórica da fase 4.2. Reagendamento e cancelamento de aula com presença antecipada ou identificação pendente são bloqueados para preservar o contexto da leitura.

## Componentes reutilizados e alterados

- `AcademicOperations`: mesma transação e `academic_write_lock`; capacidade interna de automação, restrita ao pacote de serviços.
- `ClassAttendanceService`: mantém o caminho único de validação, inserção, revisão e auditoria para presença manual, biométrica e resolução de pendência.
- `TrainingSessionRepository` e `TrainingSessionService`: sessões independentes da programação, transições, matrícula histórica e intervenções autorizadas.
- `BiometricAttendanceMonitor` e `StudentBiometricService.MonitorLease`: um único worker e a mesma reserva exclusiva do leitor, inclusive durante pausa, captura e cancelamento nativos.
- `AcademySettingsService`/controller/FXML: tolerância salva na mesma transação e revisão dos dados e logotipo; rascunho e validação contextual preservados.
- Dashboard e gestão contextual de aulas: notificações com acesso direto à aula, atribuição de identificação e acesso ao monitor/terminal.

Novos componentes: `CollectionWindow`, `SessionAutomationService`, `AttendanceAutomationScheduler`, `AutomaticBiometricCoordinator`, `OperationalAvailability`, `AttendanceAutomationRepository`, `OperationalDashboardService`, controllers/FXML do painel operacional e terminal, `StudentTerminalWindow` e `TerminalScreenPlacement`.

## Banco e migrações

Migrações aditivas e idempotentes, sem recriar banco ou remover registros/triggers existentes:

| Tabela | Finalidade |
| --- | --- |
| `attendance_automation_settings` | Configuração única, tolerância inteira entre 1 e 100%. |
| `session_collection_policy` | Percentual preservado para a janela concreta; alterações da configuração não encurtam coleta já aberta. |
| `attendance_notice` | Notificações com chave estável e resolução, sem duplicação por repetição da falha. |
| `biometric_pending` | Identificação e decisão administrativa posterior, justificativa e operador. |
| `biometric_pending_candidate` | Conjunto original de candidatas, com chaves estrangeiras. |
| `biometric_availability` | Períodos positivos e interrupções, separados por identificador de execução do processo. |
| `attendance_automation_event` | Auditoria explícita de execução `SYSTEM`, vinculada à sessão. |

As tabelas antigas exigem `recorded_by`/`actor_id` ligados a uma conta. Para execução automática, essa referência cadastral é a conta que criou a aula; os eventos `SYSTEM_STARTED`, `SYSTEM_BIOMETRIC` e `SYSTEM_COMPLETED` distinguem a execução automática de uma ação humana. Não é criada conta fictícia nem alterado papel de usuário. Ausências automáticas usam a origem existente `MANUAL`, com justificativa explícita de automação e evento SYSTEM; BIOMETRIC continua reservado a presenças originadas de identificação real.

## Agendamento e recuperação

O agendador Spring executa a cada segundo, fora da JavaFX Application Thread. Aulas futuras fora da coleta e revisões permanentes já notificadas não adquirem o bloqueio de escrita continuamente. Impedimentos de encerramento resolvíveis são reavaliados sob o bloqueio acadêmico. Usa dois executores para que uma conexão nativa lenta não retenha o ciclo acadêmico. A conexão/reconexão tem tentativa a cada 10 segundos e só existe quando `wadahouse.biometric.enabled=true` (padrão desde a fase 4.4.2) e a integração real está configurada. `wadahouse.automation.enabled=false` desativa o agendador, inclusive nos testes que controlam o relógio. O diagnóstico da identificação física da fase 4.4.2 está em `docs/phase4-4-2-delivery-report.md`.

Na inicialização, aulas abertas com início ou fim já ultrapassados geram conferência (`RESTART`). Não há início ou encerramento retroativo inseguro. Uma lacuna do agendador acima de cinco segundos exige conferência (`SCHEDULER_GAP`); compara-se também o intervalo civil com `System.nanoTime`, e divergência superior a cinco segundos ou retrocesso gera `CLOCK_DISCONTINUITY`. O aplicativo não ajusta o relógio do Windows. Falha de operação automática preserva a transação e exige conferência (`AUTOMATION_FAILURE`). Essas revisões são persistidas em `review:<id>` e não são liberadas apenas porque as frequências estão completas.

Após o fechamento inclusivo da coleta, sob o mesmo bloqueio das escritas manuais e biométricas, o serviço aguarda capturas iniciadas até o limite e o processamento acadêmico das identificações tempestivas. Verifica integridade temporal, turma ativa e ambiguidades pendentes. Frequências obrigatórias indefinidas recebem faltas somente com cobertura positiva integral; presenças e ausências já definidas são preservadas. A apuração, suas revisões e a auditoria `SYSTEM_ABSENCES_SETTLED`/`SYSTEM_COLLECTION_SETTLED` são atômicas. O último evento identifica a janela preservada, sem alteração de esquema. Sem frequências indefinidas, não há necessidade de cobertura adicional. No término previsto, o serviço reconsulta as condições e conclui automaticamente, sem confirmação humana. Enquanto em andamento, faltas podem ser corrigidas pelas permissões e justificativas existentes.

Apenas alunos ativos matriculados no início programado compõem o grupo obrigatório. Uma consulta íntegra sem alunos elegíveis permite encerrar sem criar faltas e deixa motivo explícito na auditoria; falhas de consulta ou interpretação de vigência não são convertidas em conjunto vazio. Matriculados durante a aula continuam podendo receber presença, sem falta automática. Repetição e concorrência reconsultam o estado e preservam origem/justificativa dos registros existentes.

## Comprovação de disponibilidade

Não se deduz disponibilidade pela ausência de erros. O monitor registra ciclos nativos concluídos e consultas positivas à identidade do dispositivo. Um timeout de captura só é considerado ciclo operacional após consulta bem-sucedida ao leitor. Durante espera sem leituras, a própria captura termina pelo timeout do equipamento (`DETECT_TIMEOUT`, 30 s no iDBio Pro); o monitor consulta a identidade do dispositivo e retoma a identificação. A fase 4.4.2 removeu a sondagem por cancelamento a cada 20 segundos: no firmware 1.6.4, cancelar uma captura em espera deixava a operação nativa seguinte sem resposta (ver `docs/phase4-4-2-delivery-report.md`). O ciclo por timeout não publica digital desconhecida nem libera a reserva, e a consulta positiva continua obrigatória.

O protocolo mantém intervalo ocioso de até dois segundos entre ciclos. O commit da telemetria é medido monotonicamente e separado desse intervalo, com limite de cinco segundos e sem tolerância a falhas; a continuidade só é estendida pelo ciclo positivo seguinte. O prazo de 35 segundos limita a captura nativa, usando seu instante efetivo de conclusão; consultas e processamento acadêmico não são somados a esse prazo. As etapas de verificação anterior e posterior têm limite próprio de cinco segundos cada, alinhado ao limite de continuidade do agendador. O período é comprovado somente após ciclo concluído, processamento concluído e consulta positiva posterior. Consultas lentas dentro desse limite não criam buracos artificiais entre ciclos. Espera normal por timeout e `ERROR_NOT_IDENTIFIED` (retornado como ausência de correspondência) são ciclos operacionais após consulta positiva. Rejeição acadêmica, ausência de vínculo/matrícula, duplicidade ou leitura fora da janela não interrompem a cobertura. Uma identificação reconhecida com candidatas ambíguas continua impedindo apuração até decisão autorizada.

Ultrapassar os limites, captura cancelada/inconclusiva, falha de comunicação, pausa, parada, troca de dispositivo ou falha de persistência rompem a continuidade. Pausa/parada invalidam em memória imediatamente, antes de aguardar retorno USB. O banco recebe períodos confirmados e falhas com motivo. Falha dentro da janela veta novas faltas mesmo com intervalos positivos sobrepostos. Telemetria inconsistente ou não persistida não comprova cobertura. Nenhuma indisponibilidade é inferida apenas de identificação malsucedida; nenhuma disponibilidade é inferida da ausência de erros.

Interrupção do leitor ou lacuna do agendador inteiramente posterior à coleta já apurada não desfaz registros nem exige nova cobertura para a mesma janela. Turma inativa, ambiguidades, falhas acadêmicas e descontinuidades significativas do relógio continuam sendo verificadas. Reinício tardio continua exigindo reconciliação/conferência; não reutiliza cobertura de outro processo nem reconstrói coleta perdida. Inconsistência temporal de captura impede apuração não consolidada, inclusive com lista completa. O protocolo comprova a operação observada do software/SDK dentro desses limites, não certifica fisicamente a conectividade entre observações.

## Monitor e permissões

O modo automático pertence à aplicação e funciona sem login ou página aberta, com capacidade interna limitada ao fluxo biométrico e ao ciclo acadêmico. Não chama cadastro, matrícula, geração, exceções ou correção pela leitura. As ações humanas de conexão, pausa, retomada, configuração e terminal exigem MANAGE_BIOMETRICS e RECORD_ATTENDANCE; papéis de professores não foram ampliados.

Navegar ou fechar o terminal não para o serviço. Logout fecha o terminal público e invalida monitores iniciados sob sessão humana; o modo automático da aplicação permanece independente do login. O fechamento controlado da aplicação solicita parada e aguarda a liberação nativa pelo fluxo existente. Parar ou pausar deliberadamente suprime a reinicialização automática até reconectar/retomar ou reiniciar o aplicativo. A reserva nunca é liberada antes da conclusão da captura e do cancelamento.

## Terminal do aluno

`student-terminal.fxml` apresenta identidade WadaHouse, impressão digital, orientação e estado textual do leitor. O terminal é uma Stage independente, sem modalidade. Mostra sucesso apenas após commit confirmado; também distingue presença existente, matrícula ausente, digital desconhecida, empate, desconexão e falha de registro. Resultados chegam por assinatura do monitor e são apresentados em ordem, por aproximadamente cinco segundos cada, retornando à espera. O terminal não consulta matrícula nem grava frequência.

Com um monitor, a janela pode ser redimensionada e minimizada. Com mais monitores, usa `Screen.getScreens()`/`Screen.getPrimary()`, ocupa o primeiro secundário disponível e maximiza normalmente. Mudanças de monitores reposicionam a janela dentro da área visual existente. Fechar/minimizar não controla a captura. Não havia protótipo específico aprovado: a composição usa o design system e cores existentes; não foi criada uma segunda aplicação.

## Operação cotidiana

1. Gere ou cadastre as aulas concretas no calendário antecipadamente. Deixe o WadaHouse aberto antes do início da coleta.
2. Confira no Dashboard o estado do leitor. A integração configurada inicia automaticamente; abra o terminal pelo item **Monitor biométrico** do menu lateral (ou pelo Dashboard) se desejar exibir os resultados aos alunos.
3. Se houver falha ou uma aula aguardando conferência, selecione a notificação e use **Conferir aula da notificação**. A gestão abre na própria aula, inclusive fora do período padrão do calendário.
4. Complete presenças manuais com justificativa. Participação excepcional exige autorização e confirmação; não cria matrícula automaticamente.
5. Resolva identificações empatadas no Dashboard: escolha a identificação, uma das aulas candidatas e a justificativa. Não é necessária outra digital. A aula deve continuar aberta.
6. Confira o resumo antes de encerrar manualmente. O encerramento é definitivo; não há edição posterior nesta fase.
7. Para cadastrar digitais ou fazer manutenção, pare o monitor e aguarde a liberação do leitor. Depois reconecte/inicie ou retome o modo automático.

## Validação automatizada

Os testes usam SQLite temporário, mocks do leitor e relógio controlado. O resultado final e os comandos estão no relatório de entrega `phase4-4-delivery-report.md`. Testes JavaFX são executados em invocações separadas. A política de escolha de monitor usa áreas simuladas no teste automatizado; conexão/desconexão física de monitores é uma validação distinta.

## Roteiro físico assistido — pendente

Usar uma instalação isolada com `--wadahouse.data-dir=<diretório de validação>`, sem copiar dados operacionais. Preservar o template 900001: não capturar sobre ele, sobrescrever ou excluir. Operador deve acompanhar todos os passos. Não executar este roteiro automaticamente.

1. Conferir versão do SDK, BioUSB, porta e série. Configurar a integração real e abrir o app sem login: verificar conexão/identificação automáticas, mantendo as permissões administrativas.
2. Com alunos e aulas fictícios autorizados, testar coleta antecipada e nos limites, presença duplicada e resolução de empate sem recaptura.
3. Confirmar o prazo real de timeout do SDK e as sondagens durante espera sem digitais, incluindo o retorno efetivo de captura/cancelamento e ausência de falsos avisos de digital desconhecida. Uma captura sem resposta positiva dentro do prazo não pode comprovar continuidade.
4. Desconectar/reconectar USB no começo, meio e limite da janela; pausar/parar monitor; interromper processo e reiniciar antes/depois do término. Conferir persistência, notificações e ausência de faltas automáticas em cada interrupção.
5. Verificar conclusão transacional apenas após uma janela completamente monitorada, mantendo presenças manuais e biométricas existentes.
6. Usar um e dois monitores reais, minimizar/fechar terminal, desconectar/reconectar o secundário e conferir que a janela retorna à área visível sem interromper leituras.
7. Comparar registros e auditoria antes/depois, incluindo origem e indicação SYSTEM. Registrar evidências e resultados antes de declarar aprovação física.

Não inclui catraca, fechadura, ESP32, LCD, financeiro ou gamificação.

## Fase 4.4.3 — sinalização sonora

Os resultados efetivos do monitor produzem eventos sonoros independentes do
terminal visual. `OperationFeedback` isola a emissão e `view.SoundService`
implementa o adaptador JavaFX `AudioClip`, mantendo JavaFX fora dos serviços de
negócio. Timeouts, consultas e renovação da captura permanecem silenciosos.

As preferências institucionais (`sound_settings`, registro único) são salvas na
mesma transação e revisão de Configurações da Academia. O adaptador mantém o
volume/habilitação em memória após confirmação da transação. O botão de teste
usa somente o rascunho e não modifica preferências nem dados acadêmicos.

O buzzer é configurado uma vez por inicialização efetiva. O valor original é
preservado em memória e registrado no log; divergência na confirmação ou falha
operacional de identificação provoca tentativa de restauração confirmada.
Timeout, ausência de dedo e cancelamento não provocam restauração nem nova escrita.
Referência: [SDK Control iD](https://www.controlid.com.br/docs/idbio-pt/2_c_reference/).
Ver [relatório da entrega](phase4-4-3-delivery-report.md) para evidências e limites.

## 0.9.3 — Etapa 1: regularização do ciclo acadêmico (10/12/2026)

**Causa comprovada no código:** os testes reproduziram em aulas regulares geradas, extraordinárias e reposições o veto incondicional por falta de cobertura, mesmo com os dois alunos presentes. Além disso, o aviso genérico `review:<id>` retirava a aula das próximas verificações, impedindo recuperação automática após definir a última frequência. Não há filtro por tipo no ciclo comum; geração, cancelamento/reposição e início foram exercitados pelos fluxos reais dos serviços. Os logs da VM foram recebidos após a entrega técnica e analisados somente para correlação; as evidências e os limites estão registrados abaixo. O motivo persistido específico da aula não consta no log da versão 0.9.2.

**Correção e diagnóstico:** impedimentos resolvíveis usam `closing:<id>` e códigos `MISSING_COVERAGE`, `PENDING_IDENTIFICATION` ou `INACTIVE_CLASS`. O Painel Geral mostra motivo e orientação com contexto da aula; mudanças de motivo são registradas em `AUTOMATION_BLOCKED` e log, sem repetir o mesmo aviso/evento a cada segundo. Revisões de integridade permanecem em `review:<id>`. Encerramento resolve os avisos da aula. A elegibilidade utiliza `Instant`, preservando o limite inclusivo de início e exclusivo de fim da matrícula, sem arredondamento por `julianday`.

A lista operacional inclui matriculados durante a aula. Presença manual desses alunos não é participação excepcional quando a matrícula está vigente, e exige as permissões e auditoria existentes. Matrículas futuras não autorizam presença anterior; matrículas posteriores à conclusão não modificam a lista histórica. A coleta e sua tolerância preservada não foram alteradas.

### Validação desta etapa

Resultado combinado: **116 cenários de serviço/integração e 2 testes gráficos aprovados**, sem suíte geral e sem equipamento real. A reprodução inicial dos dois caminhos falhou como esperado em quatro cenários antes da correção.

| Verificação | Resultado |
| --- | --- |
| `AttendanceAutomationTest` | 49 aprovados: três tipos, cobertura, frequência definida, aluno tardio, empate, precisão, relógio, lacuna, reinício, rollback e concorrência |
| `TrainingAttendanceServiceTest` | 33 aprovados: lista, presença manual por professor após coleta, matrícula futura/encerrada, faltas do grupo inicial e histórico |
| `BiometricAttendanceMonitorTest` | 34 aprovados: exclusividade, captura/tempo original, autorização, cancelamento e duplicidade |
| `TrainingSessionUiTest` (`-Dwadahouse.sessionsUiTest=true`) | Aprovado; lista de quatro alunos, presença tardia, ausência opcional não criada, salvar/rascunho/histórico, calendário por teclado |
| `OperationalDashboardUiTest` (`-Dwadahouse.operationsUiTest=true`) | Aprovado; motivo detalhado, navegação por teclado até a notificação, atribuição e abertura contextual |

Comando de serviços: `.\mvnw.cmd -B "-Dtest=AttendanceAutomationTest,TrainingAttendanceServiceTest,BiometricAttendanceMonitorTest" test`. A primeira bateria teve 115 aprovações e uma falha no novo cenário, pois a data real de criação da matrícula não tinha sido ajustada ao relógio simulado de 2030. Corrigida somente a fixture, o caso passou em execução direcionada (`teacherCanSaveLateStudentPresenceAfterCollectionWithoutExceptionalParticipation`). A revisão preservou também a ausência explícita do grupo inicial após terminar a matrícula; o caso `endedEnrollmentHasAnExclusiveEndBoundaryAndCannotAuthorizeNewPresence` foi reexecutado e aprovado. O teste gráfico aguardou a materialização das células virtualizadas antes de selecionar o recém-matriculado. Nenhuma asserção ou proteção foi removida.

UI em invocações Maven separadas: `.\mvnw.cmd -B "-Dtest=TrainingSessionUiTest" "-Dwadahouse.sessionsUiTest=true" test` e equivalente para `OperationalDashboardUiTest`/`wadahouse.operationsUiTest`. Gestão e Painel Geral verificados nos dois temas, com janelas correspondentes a 1366×768, 1680×900 e 1920×1080, rolagem e controles sem cortes horizontais. Evidências em `target/session-management-<tema>-<largura>.png`, `target/phase1-093-late-roster.png` e `target/phase44/operations-<tema>-<resolução>-*.png`. DPI real do Windows e operação física continuam na homologação humana. Logs: `target/phase1-093-*.log`.

Executável de testes: `target/wadahouse-0.1.0-SNAPSHOT.jar`, SHA-256 `e9693378b092ff854f3596c49861ec660261fd92e788bb9e60600531bb30d75b`. Gerado com `.\mvnw.cmd -B -DskipTests package`, sem repetir testes. O nome habitual é uma cópia do JAR Maven `target/wadahouse-0.9.2.jar`; a versão Maven base foi mantida, e este arquivo deve ser identificado pelo commit da Etapa 1/hash, não confundido com a distribuição 0.9.2 preservada. Nenhum instalador/app-image foi gerado. Para testar, usar diretório isolado configurado por `--wadahouse.data-dir`, sem apontar para dados operacionais. Não há alteração de esquema ou migração de frequência histórica.

Não foram acessados banco operacional, leitor físico ou VM. Os arquivos de log fornecidos foram lidos sem alterações e não foram incorporados ao Git. Novos diagnósticos passam a distinguir motivo, aula, tipo, situação e intervalo; alterações de relógio registram anterior/atual e intervalo monotônico.

### Correlação com os logs da VM recebidos após a entrega

Fontes: `wadahouse.log` (10/12/2026, 08h58–16h34) e `wadahouse.log.2026-12-09.0.gz` (09/12, 13h29–14h30). Horários abaixo são os registrados nos arquivos, fuso −03:00. Não foram copiados nomes de alunos, séries do equipamento ou referências de templates.

- O arquivo de 10/12 registra uma única inicialização às 08h58min27s e mantém o mesmo PID ao longo do intervalo da aula. Não há novo início de aplicação entre 09h25 e 10h23. O leitor foi inicializado na COM3 às 09h12min28s, antes da coleta da aula relatada.
- Entre as linhas 22 e 23, os timestamps passam de 09h00min04,957s para 08h58min44,067s: retrocesso de aproximadamente 80,890 segundos na sequência do arquivo. Há evidência de descontinuidade temporal naquela execução, mas o arquivo não identifica o mecanismo responsável nem demonstra que esse retrocesso anterior tenha bloqueado especificamente a aula das 09h40.
- As linhas 224 e 225 são conclusões de captura consecutivas, às 09h28min19,058s e 09h30min21,378s: intervalo de 122,320 segundos, sem outro evento registrado entre elas. Esse trecho está no período antecipado da coleta da aula das 09h40 (início da janela às 09h25). É forte indício de perda da continuidade exigida para faltas automáticas; não permite distinguir ajuste do relógio, suspensão ou demora de execução. O log não contém o início de cada captura nem medições monotônicas dessa versão.
- As linhas 242 e 246 registram `RECORDED` para dois alunos distintos às 09h36min53,024s e 09h37min00,762s, coerentes com a presença antecipada relatada. Às 09h34 houve `NO_LESSON`; esse retorno indica ausência de aula elegível naquele instante e não falha de reconhecimento. Sem identificação da sessão no evento textual, o vínculo dessas presenças com a aula específica permanece baseado no relato do operador.
- Há capturas antes e depois das 09h50 e até depois das 10h22. Não há WARN/ERROR no intervalo 09h25–10h23, mas ausência de erros não comprova cobertura integral. `ERROR_CAPTURE_TIMEOUT` é o término esperado da espera ociosa no protocolo atual, não comprovação isolada de desconexão.
- A versão 0.9.2 não registrou nesse arquivo a decisão de `SessionAutomationService`, o motivo persistido em `attendance_notice` ou o evento acadêmico de início/encerramento. Assim, os logs corroboram o caminho de cobertura insuficiente/revisão já reproduzido e corrigido, mas não demonstram qual veto foi aplicado à sessão. O texto da notificação ou um relatório autorizado de eventos poderia complementar essa correlação; não é necessário alterar o banco para investigá-la.
- O arquivo de 09/12 contém ocorrências anteriores de `ClassNotFoundException: CIDBio.CIDBio` e bloqueio de instalação em uso. São episódios de outra data/processos, não evidência da causa do encerramento em 10/12. Os itens correspondentes de SDK/instalação continuam reservados à Etapa 2.

Esta análise acrescenta evidência operacional à investigação, sem alterar código, JAR ou resultados dos testes já registrados. A homologação física da correção continua pendente.

### Homologação humana pendente

1. Com ambiente isolado e digitais existentes, gerar aula regular curta e conferir início automático. Registrar presença dos dois alunos e aguardar o término: deve concluir sem fabricar faltas, mesmo sem cobertura integral para faltas adicionais.
2. Matricular um desses alunos após o início, com coleta aberta; conferir reconhecimento, presença persistida e releitura sem duplicidade. Não é necessário cadastrar outra digital.
3. Repetir matrícula após a coleta e lançar presença manual autorizada na gestão enquanto a aula estiver em andamento; conferir que não pede participação excepcional.
4. Em aula com frequência obrigatória indefinida e coleta interrompida, conferir aviso específico e ausência de falta automática. Definir a última frequência manualmente e aguardar reavaliação; não deve exigir reinício.
5. Comparar o encerramento com aula extraordinária/reposição; confirmar que o histórico encerrado permanece somente leitura e que matriculados durante a aula sem frequência não recebem falta automática.
6. Em ensaio isolado de interrupção/reinício ou ajuste manual do relógio da VM, conferir o motivo de revisão e ausência de conclusão retroativa insegura. A aplicação não sincroniza o relógio.
7. Executar a suíte geral sobre o commit da entrega, separadamente dos testes JavaFX opt-in. Instalação/SDK e demais itens da Etapa 2 não fazem parte desta alteração.


## 0.9.3 — Refinamento da autonomia acadêmica (12/12/2026)

**Homologação humana recebida:** regular de 10/12, 17h35–17h45, concluída com três presenças e uma falta automática. Na extraordinária de 12/12, 14h25–14h45, foram aprovados matrícula às 14h27min01s, presença às 14h27min41s e proteção histórica; houve `MISSING_COVERAGE` e falta lançada manualmente. A causa específica dessa execução permanece sem comprovação: foram solicitados somente os logs de 12/12, 14h09–14h46 (coleta 14h10–14h35). Não foi acessado o banco operacional.

**Inconsistências reproduzidas no código:** o limite nativo de 35 s abrangia consulta posterior e processamento; uma captura válida de 32 s com consulta positiva de 4 s era rejeitada. A consulta anterior ficava fora do intervalo comprovado; uma consulta positiva de 3 s podia quebrar artificialmente a continuidade de 2 s. A persistência síncrona da telemetria também era contada como ociosidade entre ciclos; agora recebe medição e limite próprios. A apuração acontecia apenas no término, e uma lacuna posterior ainda exigia conferência mesmo com coleta previamente comprovada. Corrigidos os limites por etapa e os pontos iniciais/finais da prova, separadas apuração e conclusão, e adicionada a espera explícita de capturas tempestivas. O retorno de digital desconhecida já era operacional e foi preservado; não foi identificado como causa do defeito. Cancelamento e captura inconclusiva continuam distintos de digital desconhecida.

`MISSING_COVERAGE` agora informa o primeiro trecho sem comprovação, limite alcançado ou interrupção/telemetria afetada, com horários no fuso acadêmico. `CAPTURE_IN_FLIGHT` indica espera transitória; avisos resolvíveis são reavaliados. O monitor mantém exclusividade e não cancela para sondagem.

**Homologação pendente desta revisão:** em ambiente isolado, repetir aula curta com presença e ausência, conferir falta após fechamento da coleta (aguardando até um ciclo nativo em andamento), corrigir uma falta com justificativa antes do fim e conferir conclusão automática/histórico. Repetir sem comparecimento, com digitais desconhecidas e com matrícula durante a aula. Em ensaio separado, interromper de fato o leitor durante a coleta e conferir ausência de faltas indevidas; interromper após apuração e conferir preservação dos registros. Suíte geral e validação física permanecem com o desenvolvedor. Etapa 2 não iniciada; nenhum instalador.


Para preservar o diagnóstico da próxima homologação pelo JAR, acrescente `--logging.file.name=logs/wadahouse.log` ao comando habitual, mantendo os argumentos de SDK, porta e diretório isolado. Sem essa opção, o perfil padrão `development` escreve apenas no terminal; o arquivo automático em `%ProgramData%/WadaHouse/logs` pertence à configuração padrão de `production`. Não trocar o perfil nem o diretório de dados apenas para obter logs.


**Validação automatizada do refinamento:** 175 cenários direcionados de serviço/integração aprovados no resultado combinado: `AttendanceAutomationTest` 68, `BiometricAttendanceMonitorTest` 34, `TrainingAttendanceServiceTest` 33 e `ControlIdBiometricReaderTest` 40. A execução de automação teve 65 aprovações e dois erros na nova fixture que tentava criar spy sobre proxy Spring; corrigida para usar o repositório real sobre o mesmo SQLite temporário, os dois casos passaram. Acrescentada e aprovada a regressão de falha ao persistir a resolução da telemetria. As novas fixtures de limite inclusivo e formato HH:mm também foram corrigidas; nenhuma proteção ou teste existente foi removido. A regressão de troca de dispositivo preserva a consulta de identidade antes da gravação, além da consulta posterior ao processamento acadêmico. Nenhuma suíte geral foi executada.

Comandos direcionados: `.\mvnw.cmd -B "-Dtest=AttendanceAutomationTest,TrainingAttendanceServiceTest,BiometricAttendanceMonitorTest,ControlIdBiometricReaderTest" test`; após os ajustes, `.\mvnw.cmd -B "-Dtest=AttendanceAutomationTest,BiometricAttendanceMonitorTest#replacingDeviceCannotUseAssociationFromPreviousSerial" test` e `.\mvnw.cmd -B "-Dtest=AttendanceAutomationTest#boundedTelemetryCommitIsNotAnArtificialIdleGap+telemetryNoticePersistenceFailureCannotLeaveUsableCoverage,BiometricAttendanceMonitorTest" test`. Resultados e reproduções em `target/autonomy-*.log`.

Testes gráficos executados separadamente: `TrainingSessionUiTest` (`-Dwadahouse.sessionsUiTest=true`) e `OperationalDashboardUiTest` (`-Dwadahouse.operationsUiTest=true`), um cenário aprovado em cada invocação. Ambos percorreram os dois temas e janelas configuradas para 1366×768, 1680×900 e 1920×1080. Capturas da gestão e do painel em 1366 foram inspecionadas nos dois temas; o texto da frequência quebra corretamente e há rolagem. As demais resoluções foram exercitadas pelos testes, sem nova inspeção manual individual. Evidências atualizadas em `target/session-management-*.png` e `target/phase44/operations-*.png`. Não constitui homologação física, de DPI ou de produção. Não foram acessados banco operacional ou equipamento real.


**JAR desta revisão:** empacotado com `.\mvnw.cmd -B -DskipTests package`, sem nova execução de testes. Artefato Maven `target/wadahouse-0.9.2.jar`, SHA-256 `d4db9eeb67bc71390d1fab35637e1e3dacaeb98309d33285de2f0e1ea3fbc392`. O nome Maven base segue preservado; identificar esta revisão pelo hash e pelo commit. A cópia habitual é `target/wadahouse-0.1.0-SNAPSHOT.jar` e deve ser substituída somente com a instância anterior fechada. Não foi gerado instalador. A referência 0.9.2 (`9e52b36`) permanece preservada.
