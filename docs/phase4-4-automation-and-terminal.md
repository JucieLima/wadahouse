# Fase 4.4 — Automação de aulas e terminal biométrico

Implementação de 21/11/2026. A validação automatizada e a validação física são etapas distintas. Nenhum teste desta entrega utiliza digitais, frequência operacional ou equipamento real.

## Resumo e escopo

Aulas concretas existentes iniciam pelo agendador. A geração continua explícita, como na fase 4.2. A coleta abre 15 minutos antes e encerra no início mais a tolerância percentual da duração (50% inicialmente). Os dois limites são inclusivos, com precisão de nanossegundos. O adaptador Control iD carimba a identificação na própria tarefa nativa antes de completar o future; atrasos do polling ou do banco não deslocam uma leitura concluída no limite. A coleta antecipada registra presença sem iniciar academicamente a aula.

A seleção usa matrícula válida no início concreto, aluno ativo e turma ativa. Entre candidatas, vence o início mais recente, mesmo futuro. Empates geram uma identificação persistente com aluno, série/ID de referência, instante e candidatas; não são armazenadas amostras ou imagens biométricas. Uma presença existente nas candidatas evita nova atribuição em releituras. Unicidade aluno/aula e bloqueio acadêmico continuam vigentes.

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

O agendador Spring executa a cada segundo, fora da JavaFX Application Thread. Aulas futuras fora da coleta e conferências já notificadas não adquirem o bloqueio de escrita continuamente. Usa dois executores para que uma conexão nativa lenta não retenha o ciclo acadêmico. A conexão/reconexão tem tentativa a cada 10 segundos e só existe quando `wadahouse.biometric.enabled=true` (padrão desde a fase 4.4.2) e a integração real está configurada. `wadahouse.automation.enabled=false` desativa o agendador, inclusive nos testes que controlam o relógio. O diagnóstico da identificação física da fase 4.4.2 está em `docs/phase4-4-2-delivery-report.md`.

Na inicialização, aulas abertas com início ou fim já ultrapassados geram conferência. Não há início ou encerramento retroativo. Uma lacuna de execução do agendador acima de cinco segundos também encaminha a aula afetada para conferência. Falha de uma operação automática preserva a transação e bloqueia nova conclusão automática dessa aula até revisão manual.

Ao fim da aula, sob o mesmo bloqueio das escritas manuais e biométricas, o serviço verifica disponibilidade integral e ausência de pendências. Só então registra as ausências dos alunos ativos com matrícula no início concreto e sem registro, preserva presenças, encerra e audita tudo na mesma transação. Repetição e concorrência reconsultam o estado persistido. Se faltar comprovação, a aula permanece aberta, sem novas faltas, com notificação para encerramento manual.

## Comprovação de disponibilidade

Não se deduz disponibilidade pela ausência de erros. O monitor registra ciclos nativos concluídos e consultas positivas à identidade do dispositivo. Um timeout de captura só é considerado ciclo operacional após consulta bem-sucedida ao leitor. Durante espera sem leituras, a própria captura termina pelo timeout do equipamento (`DETECT_TIMEOUT`, 30 s no iDBio Pro); o monitor consulta a identidade do dispositivo e retoma a identificação. A fase 4.4.2 removeu a sondagem por cancelamento a cada 20 segundos: no firmware 1.6.4, cancelar uma captura em espera deixava a operação nativa seguinte sem resposta (ver `docs/phase4-4-2-delivery-report.md`). O ciclo por timeout não publica digital desconhecida nem libera a reserva, e a consulta positiva continua obrigatória.

O protocolo tem intervalos entre ciclos de até dois segundos e prazo máximo de 35 segundos para confirmação do ciclo nativo. Ultrapassar esses limites rompe a continuidade; capturas travadas não produzem cobertura. Pausa, parada, falha do leitor, mudança de dispositivo e erro de persistência invalidam a continuidade. Pausa/parada invalidam em memória imediatamente, antes de aguardar retorno USB; o worker persiste a interrupção. O banco recebe períodos confirmados, agrupados por início de continuidade, e falhas com motivo.

Uma falha dentro da janela veta o encerramento mesmo que existam intervalos positivos sobrepostos. Não se reutiliza cobertura de outro processo ou reinicialização. Retrocesso do relógio ou falha de gravação de telemetria bloqueia a comprovação de disponibilidade durante toda a execução atual; reiniciar exige reconciliação e não recompõe o período perdido. O protocolo comprova a operação observada do software/SDK, dentro desses limites temporais; não constitui certificação física de conectividade entre observações. O roteiro físico deve confirmar os tempos e retornos reais do SDK instalado.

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
