# Fase 4.2 — Gestão de aulas e frequência

> Refinamento de 29/11/2026: a interface atual tem somente **Calendário de aulas**
> e **Histórico e auditoria**. A frequência fica na página contextual da aula,
> aberta pela coluna **Gestão**. As descrições antigas de abas e controles abaixo
> são históricas e foram substituídas pelo fluxo a seguir.

## Gestão contextual atual

1. Localize a aula e clique no ícone de lista da coluna **Gestão**.
2. Confira turma, data, intervalo, ministrante e situação. Aulas em andamento
   após seu término previsto são identificadas como pendentes de encerramento.
3. Marque **Presente** ou **Ausente** para cada aluno. As duas opções desmarcadas
   representam ausência de decisão; abrir a página não grava faltas.
4. Use **Justificar** na linha do aluno para incluir ou editar o texto. Justificar
   um aluno sem registro cria uma ausência justificada ao salvar. Justificar um
   registro existente mantém seu estado e sua origem; corrigir presença/ausência
   existente exige a permissão administrativa já prevista.
5. Ajuste ministrante, observações e alterações. A responsabilidade pela turma
   não restringe a escolha de um professor ativo nem muda com a substituição.
6. **Salvar alterações** grava o conjunto numa transação; **Encerrar aula** salva
   e consolida faltas dos matriculados elegíveis ainda sem registro, após confirmação.
   Identificações biométricas pendentes continuam impedindo o encerramento.
7. **Voltar ao calendário**, navegação, logout e fechamento controlado oferecem
   permanecer, descartar ou salvar antes de sair quando houver um rascunho.

O ministrante designado pode consultar e operar a própria aula mesmo sem vínculo
organizacional com a turma. Isso não concede acesso às demais aulas dessa turma,
à gestão cadastral da turma, à biometria ou à correção administrativa de frequência.
As permissões existentes continuam sendo verificadas nos serviços.

Na 0.9.3/Etapa 1, a lista mantém os matriculados no início concreto e participantes
já registrados, incluindo também matrículas vigentes durante a aula em andamento.
Somente o grupo elegível no início compõe as faltas automáticas. Usa o ID existente do aluno, sem inventar número de matrícula.
Um identificador de matrícula permanente e exclusivo pode ser implementado depois.
A origem biométrica permanece na edição de justificativa; correções administrativas
mantêm os valores anteriores na auditoria. A revisão da aula e as revisões dos
registros impedem sobrescrita concorrente. Um conflito mantém o rascunho e exige
conferência explícita dos dados atualizados. Aulas concluídas não são reabertas.

A reposição possui formulário próprio com resumo da aula cancelada de origem,
data, horário, ministrante e motivo. O ícone `mdi2r-reload` atua sobre sua própria
linha. A criação extraordinária tem formulário independente e não exige origem.
A geração explícita de aulas regulares permanece inalterada.

Migração: adição de `training_session.changes TEXT NOT NULL DEFAULT ''`, sem
reescrever aulas existentes. `notes` guarda as observações; a auditoria registra
`DETAILS_UPDATED` e `JUSTIFIED`, além dos eventos acadêmicos já existentes.
A tabela `biometric_notification` contém apenas a caixa de notificações, com
exclusão lógica para não reapresentar a mesma pendência após a limpeza. Os eventos
operacionais originais permanecem intactos; uma nova notificação posterior à
confirmação não é apagada pela limpeza anterior.

As consultas disparadas pela seleção nas tabelas de turmas e aulas não desativam
mais a página. Isso preserva o foco e o comportamento nativo das setas; resultados
atrasados de seleções anteriores são descartados. O CSS compartilhado mantém o
texto branco das linhas selecionadas também quando a tabela perde foco.


### Validação desta entrega — 29/11/2026

147 testes direcionados aprovados, sem falhas ou testes ignorados nas classes
executadas: 143 testes de serviços e quatro testes gráficos em invocações separadas.

| Classe | Testes aprovados |
| --- | ---: |
| TrainingAttendanceServiceTest | 30 |
| AttendanceAutomationTest | 31 |
| BiometricAttendanceMonitorTest | 34 |
| ControlIdBiometricReaderTest | 34 |
| StudentServiceTest | 5 |
| AuthorizationTest | 6 |
| UserManagementTest | 2 |
| BiometricNotificationServiceTest | 1 |
| TrainingSessionUiTest | 1 |
| TrainingClassUiTest | 1 |
| StudentBiometricUiTest | 1 |
| NavigationUiTest | 1 |

Comandos utilizados nas baterias direcionadas e nas repetições necessárias:

```powershell
.\mvnw.cmd -B '-Dtest=TrainingAttendanceServiceTest,BiometricNotificationServiceTest,StudentServiceTest,UserManagementTest,ControlIdBiometricReaderTest' test
.\mvnw.cmd -B '-Dtest=TrainingAttendanceServiceTest,BiometricAttendanceMonitorTest' '-DreuseForks=false' test
.\mvnw.cmd -B '-Dtest=TrainingSessionUiTest' '-Dwadahouse.sessionsUiTest=true' test
.\mvnw.cmd -B '-Dtest=TrainingClassUiTest' '-Dwadahouse.classesUiTest=true' test
.\mvnw.cmd -B '-Dtest=StudentBiometricUiTest' '-Dwadahouse.biometricUiTest=true' test
.\mvnw.cmd -B '-Dtest=NavigationUiTest' '-Dwadahouse.uiTest=true' test
.\mvnw.cmd -B -DskipTests package
```

`AttendanceAutomationTest` e `AuthorizationTest` também foram aprovados nas
baterias iniciais. Uma interrupção nativa da JVM no teste concorrente do monitor
foi eliminada ao substituir o feedback de áudio do segundo contexto por mock,
assim como já ocorria no primeiro. A classe completa passou depois dessa correção.
Não houve alteração no adaptador de áudio de produção ou na comunicação do leitor.

A gestão e as notificações foram verificadas nas áreas úteis correspondentes a
1366×768, 1680×900 e 1920×1080, descontando o espaço do shell nos testes isolados.
O teste de navegação verificou a janela principal nas três resoluções. Foram
verificados dimensionamento das tabelas, ausência de rolagem horizontal nas novas
tabelas, acesso aos botões finais pela rolagem, setas e preservação de foco em
Turmas e Aulas, e texto branco de seleção após perda de foco. Capturas da gestão
foram revisadas visualmente. A verificação não cobre todos os fatores de escala
DPI, temas de alto contraste nem todas as combinações de conteúdo longo.

Todos os testes usaram SQLite temporário e leitor/SDK simulados por mocks.
Bancos operacionais, digitais e materiais de referência não foram alterados.
A validação física do equipamento permanece separada e não foi executada nesta
entrega. O executável é `target/wadahouse-0.1.0-SNAPSHOT.jar`; o empacotamento
usa `-DskipTests`. Os logs finais ficam em `target/refinement-*.log` e os resultados
individuais em `target/surefire-reports`. A suíte geral `verify` não foi executada.


> Evolução na [fase 4.4](phase4-4-automation-and-terminal.md): coleta antecipada,
> automação de sessões, pendências persistentes e terminal independente substituem
> as restrições operacionais anteriores. Aulas concluídas não aceitam novas
> inclusões ou correções nesta fase. O texto abaixo preserva o histórico da entrega.


> Atualização de 18/11/2026: a integração contínua descrita como futura neste
> relatório histórico está implementada em [fase 4.3](phase4-3-biometric-attendance.md),
> com validação física assistida registrada separadamente. As regras manuais abaixo permanecem.

Entrega de 16/11/2026. Esta fase implementa aulas concretas e frequência manual,
com histórico e auditoria, e prepara a integração biométrica da fase 4.3.
A fase 4.1 permanece disponível. A fase 4 inteira ainda depende da fase 4.3.

## 1. Resumo da implementação

O menu **Aulas e Frequência** tem três abas e uma página contextual de gestão
em FXML (navegação atualizada em 17/11/2026):

| Área | Funções |
| --- | --- |
| Calendário de aulas | Agenda tabular ordenada por data/hora; filtros de período, turma, professor e situação; geração por período; nova aula e preparação de reposição |
| Página Gestão da aula, aberta pelo botão Gerenciar na linha | Criação extraordinária/reposição, reagendamento, cancelamento, início, revisão e encerramento |
| Frequência | Matrículas válidas no início da aula, presença/ausência manual, participantes excepcionais, correção e inclusão histórica administrativa |
| Histórico e auditoria | Consulta por aluno e filtros acadêmicos, origem, justificativa, operador, indicadores e eventos da aula selecionada |

A agenda pode ser consultada por semana ou mês escolhendo o período. Não foi
introduzida uma grade mensal gráfica. Seleções são preservadas quando continuam
nos filtros. Operações exibem resultado, orientação ou erro em português; ações
sensíveis têm confirmação com turma, data, horário e participantes afetados.
O menu lateral permite rolagem para continuar acessível em janelas menores.

A integração real com o Control iD foi preservada. Abertura, consulta e operações
deste módulo não acessam o SDK nem exigem leitor conectado. Nesta entrega,
identificar uma digital continua sem lançar frequência ou liberar acesso físico.

## 2. Modelo de dados e migração

| Estrutura | Conteúdo e integridade |
| --- | --- |
| `training_session` | Identidade própria; turma; versão e linhagem opcionais do horário; data de origem; data/hora concretas; professor; tipo; estado; aula original da reposição; observações; operador; instantes e revisão |
| `class_attendance` | Aula/aluno; PRESENT/ABSENT; MANUAL/BIOMETRIC; operador; justificativa; participação excepcional; instantes e revisão |
| `training_session_event` | Criação, geração, reagendamento e transições; operador, valores anteriores/novos e motivo |
| `attendance_event` | Lançamento, correção e inclusão histórica; aula/aluno, operador, anterior/novo, justificativa e instante |
| `academic_calendar_epoch` | Marco real da migração a partir do qual a vigência passa a ser conhecida |
| `academic_program_event` | Histórico de ativação de turmas e versões de horários, iniciado com um retrato real no marco da migração |

Há FKs para turma, horário, professor, aluno, aula original e operador, com restrição
de exclusão. Não há exclusão física de aula ou frequência na aplicação. Índices
atendem calendário, aluno e auditoria. Unicidade `(session_id, student_id)` impede
frequências duplicadas no banco; a regra também é conferida no serviço.

A origem regular é protegida por `UNIQUE(lineage_id, origin_date)`. A linhagem é o
primeiro horário da cadeia de versões. Um índice adicional impede dois registros
não cancelados no mesmo intervalo exato da mesma turma. Sobreposições mais amplas
são verificadas pelo serviço dentro do bloqueio acadêmico.

A migração é idempotente e acrescenta estruturas; não recria tabelas anteriores,
não apaga alunos, matrículas, horários ou digitais e não converte eventos legados
do simulador. O marco e o histórico de vigência são preservados nas reinicializações.
Triggers registram as ativações/desativações e a criação de novas versões na mesma
transação da operação original, sem alterar as APIs da fase 4.1.

Instantes são persistidos em UTC. Datas e horas das aulas usam o fuso da academia,
configurado em `wadahouse.academy-zone` / `WADAHOUSE_ACADEMY_ZONE`, padrão
`America/Fortaleza`. O horário não depende do fuso do computador. Defina o fuso
correto antes de operar; sua troca posterior exige avaliar o histórico.

## 3. Geração de aulas e vigência dos horários

A geração é explícita, por período de até 367 dias, para uma turma ou todas as
ativas. Não há geração automática ilimitada.

1. Validar período, autorização e marco de vigência.
2. Examinar os dias da semana de cada versão do horário.
3. Conferir a ativação conhecida da turma e da versão no instante da ocorrência.
4. Resolver um professor com atuação válida na ocorrência, priorizando responsável,
   e conta TEACHER ainda ativa. Sem professor elegível, informar conflito.
5. Consultar a origem imutável e os intervalos já existentes.
6. Criar a aula independente e registrar o evento de geração.

A repetição preserva aulas existentes, canceladas, concluídas e reagendadas. Aulas
reagendadas mantêm sua data de origem e linhagem; gerar o período original outra
vez não cria outra ocorrência. Um intervalo já cadastrado, inclusive cancelado,
é ignorado. A geração informa criadas, ignoradas e conflitos. Ignoradas incluem
candidatos por versão sem vigência ou já existentes; os contadores não representam
uma taxa de realização de aulas. Sobreposição concreta ou professor indisponível
é contada como conflito e a ocorrência é omitida para revisão. Falhas de SQL ou
de autorização revertem a geração inteira.

### Histórico anterior à migração

O modelo anterior tinha versões e eventos, mas não fornecia uma linha temporal
completa e confiável de todas as ativações de turmas/horários. Não foram inventadas
datas de vigência. A migração estabelece o marco no instante em que é executada.
Períodos iniciados antes da data local desse marco são recusados com orientação.
Ocorrências anteriores ao instante exato do marco, no próprio dia, são ignoradas
com explicação. Aulas históricas comprovadas podem ser cadastradas explicitamente
pela administração, com justificativa, em vez de supor uma programação passada.

A partir do marco, a geração consulta o histórico de ativação por ocorrência,
inclusive versões antigas que eram válidas naquela data, em vez de aplicar a
última versão a todo o passado. Nas consultas de matrícula, são usados os instantes
originais `enrolled_at` e `ended_at`, sem preenchimento retroativo inventado.

### Alterações posteriores da programação

Uma aula gerada é um compromisso independente. Editar, desativar ou excluir
logicamente o horário não altera a aula nem sua frequência. A coluna **Origem /
revisão da programação** sinaliza aulas futuras programadas cujo horário de origem
foi substituído/desativado ou cuja turma foi desativada.

O gestor pode selecionar a aula sinalizada, conferir e reagendá-la ou cancelá-la
explicitamente. Sincronização automática em lote não foi introduzida nesta fase.
Aulas em andamento/concluídas e seus registros não são reescritos por mudanças
semanais. A coluna é uma orientação de revisão, não uma autorização para mudar
compromissos automaticamente.

## 4. Tipos, reposições e máquina de estados

Tipos: `REGULAR` (gerada), `EXTRAORDINARY` (cadastro avulso) e `REPLACEMENT`
(reposição). Cadastro avulso exige turma ativa, data, intervalo no mesmo dia,
professor TEACHER ativo com atuação vigente e justificativa/observação.

Reposição tem outra identidade e pode referenciar uma aula cancelada da mesma
turma. Não muda o original nem copia sua frequência. Havendo reposição não
cancelada já vinculada ao original, outra exige confirmação administrativa
explícita. Também é possível cadastrar reposição sem original vinculado quando
não existir uma aula original cadastrada; nesse caso não há equivalência a deduzir.

| Estado | Operações permitidas |
| --- | --- |
| SCHEDULED / Programada | Reagendar, cancelar ou iniciar |
| IN_PROGRESS / Em andamento | Lançar frequência comum; revisar e encerrar |
| COMPLETED / Encerrada | Consultar; corrigir ou incluir registro histórico apenas administrativamente, com auditoria |
| CANCELLED / Cancelada | Consultar e preparar reposição; não recebe frequência |

Não há retorno automático de encerrada para programada. Reagendar preserva ID,
origem e histórico. Aula futura não pode ser iniciada antes da data/hora inicial.
Professor inicia somente aulas de hoje das suas turmas vigentes; regularização de
aula histórica exige a administração. Uma turma inativa não pode iniciar aula.
Aulas já em andamento podem ser encerradas preservando seus compromissos.

Sobreposição de aulas da mesma turma é bloqueada. Entre turmas diferentes, o
cadastro/reagendamento exige confirmação identificando as aulas e seus professores.
Somente os IDs apresentados são aprovados; novos conflitos exigem outra confirmação.
A geração em lote relata conflitos, sem aprová-los silenciosamente.

## 5. Frequência manual e participantes excepcionais

`ClassAttendanceService` aplica a regra de um registro vigente por aluno/aula.
O aluno pode participar de várias aulas no mesmo dia: cada uma tem seu próprio ID.
Todos os lançamentos desta fase têm origem **MANUAL**. `BIOMETRIC` está reservado
no modelo e nos filtros, sem API de lançamento biométrico fictício.

Fluxo: selecionar aula em andamento, escolher aluno, selecionar Presente/Ausente,
informar justificativa e confirmar. O serviço valida estado, seleção, aluno ativo,
matrícula histórica, permissão e duplicidade. Justificativa é obrigatória em todos
os lançamentos manuais, correções e inclusões históricas.

Na 0.9.3/Etapa 1, a matrícula de presença é válida se começou até o instante
efetivo da identificação e não terminou antes ou nesse instante. O lançamento
manual usa a vigência no instante da operação enquanto a aula estiver em andamento,
inclusive após a coleta. Somente faltas automáticas usam a matrícula no início
programado, inclusive após reagendamento. Aulas concluídas não recebem novos
alunos por matrículas posteriores. Consulte o contrato atual de automação em
`phase4-4-automation-and-terminal.md`.

Sem matrícula válida, somente administrador/desenvolvedor pode confirmar a
participação excepcional e justificar. O registro recebe `exceptional=true` e
não cria matrícula permanente. Professor não autoriza exceções de outras turmas.
A tabela distingue matriculados, visitantes já registrados e alunos inativos.

Alunos inativos não recebem lançamento comum. Registros anteriores permanecem.
Administração pode corrigir frequência ou incluir um registro histórico que faltou
em aula encerrada, inclusive para aluno atualmente inativo, com justificativa e
confirmação excepcional quando não havia matrícula válida. A inserção histórica
é uma operação separada de registrar frequência comum.

Correção atualiza o mesmo registro, preserva seu ID, incrementa a revisão e grava
anterior/novo, motivo e operador na auditoria. Uma correção manual passa a exibir
origem MANUAL; a origem anterior permanece no evento. Não é criada outra frequência.
`recorded_at` mantém o instante original, `updated_at` o da correção e o operador
vigente do registro é o responsável pelo último lançamento/correção; os anteriores
permanecem identificados nos eventos.

## 6. Encerramento e ausência explícita

Antes de encerrar, a tela consulta presenças, ausências e alunos elegíveis sem
registro e os apresenta na confirmação. A opção **marcar como ausentes** começa
desmarcada. Ao selecioná-la, o fechamento cria ausências manuais somente para
alunos ativos, matriculados no início da aula e ainda sem registro. Não sobrescreve
presenças ou ausências já lançadas. Os demais permanecem sem registro, passíveis
de conferência administrativa.

O encerramento, os lançamentos de ausência e seus eventos são uma única transação.
A revisão da aula também muda quando sua frequência é alterada. Se alguém registrar
presença após a prévia e antes da confirmação, a revisão fica obsoleta, o fechamento
é recusado e o operador deve atualizar e conferir novamente. Nenhuma transação
fica aberta enquanto a confirmação JavaFX é exibida.

Sem marcar a opção, encerrar mantém pendências sem transformá-las em ausência.
Criar uma aula também não gera ausências. Falha em qualquer lançamento do lote
reverte o lote inteiro e mantém a aula em andamento.

## 7. Histórico, indicadores e auditoria

Filtros: período, turma, professor, aluno, situação da aula, presença/ausência e
origem. O histórico mostra data, turma, intervalo, professor, aluno, situação,
origem, justificativa e operador. A auditoria da aula mostra ações, instantes UTC,
IDs de aluno/operador, valores anteriores e novos e motivo. Professores consultam
somente as turmas em que têm atuação vigente; alunos não acessam o módulo.

Os indicadores consideram somente aulas `COMPLETED` cujo início não é futuro:

- **Aulas concluídas:** aulas no recorte, com elegibilidade ou registro quando
  há filtro individual de aluno.
- **Presenças e ausências:** decisões explícitas no recorte de registros.
- **Pendentes:** alunos com matrícula válida no início de aula concluída, sem
  decisão registrada; inclui casos que dependem de correção administrativa.
- **Percentual:** `presenças / (presenças + ausências) × 100`.

Sem decisões explícitas, mostrar **Sem dados**. O denominador é exibido na tela.
Não é uma taxa calculada sobre todas as aulas da turma. Filtros de origem e
presença/ausência também recortam os registros que formam o percentual. Canceladas,
aulas futuras e alunos ainda não matriculados não viram ausência. Participações
excepcionais com decisão explícita entram no recorte correspondente. O histórico
pode exibir lançamentos de aula em andamento, mas eles não entram nos indicadores
de aulas concluídas.

## 8. Autorização, consistência e concorrência

| Perfil | Permissões e limites |
| --- | --- |
| ADMIN / DEVELOPER | VIEW_SESSIONS, MANAGE_SESSIONS, RUN_SESSIONS, RECORD_ATTENDANCE, CORRECT_ATTENDANCE e VIEW_ATTENDANCE_HISTORY; inclui exceções administrativas |
| TEACHER | Consulta, início/encerramento, frequência manual e histórico somente de turmas com atuação vigente; sem geração, cadastro, reagendamento, cancelamento ou correção administrativa |
| STUDENT | Sem acesso à administração ou portal individual nesta fase |

`RUN_SESSIONS` foi separado de `MANAGE_SESSIONS` para permitir ao professor iniciar
e encerrar sem conceder administração do calendário. Autorizações são conferidas
na interface e nos serviços, consultando sessão, papel, conta ativa e vínculo
atual. O encerramento da atuação retira o acesso mesmo a aulas que ainda contenham
o ID desse professor. Ser responsável pela captura biométrica não concede, por si,
permissão acadêmica.

`AcademicOperations` reutiliza `TrainingClassRepository.lockWrites()` e o bloqueio
`academic_write_lock`. A primeira operação SQL da transação de escrita adquire
esse bloqueio, antes de ler duplicidade, estado e elegibilidade. Sessão/permissão
são revalidadas antes da operação e antes do commit. Revisões impedem confirmações
obsoletas; as constraints do banco são a última proteção contra duplicidade.

Duas instâncias/contextos sobre o mesmo SQLite não podem gravar duas frequências
para o mesmo aluno/aula. Falhas em escrita, auditoria, geração ou fechamento
revertem a operação composta. Nenhum serviço acadêmico depende de JavaFX ou do SDK.
Controllers capturam os valores antes da tarefa, usam AsyncAction/UserFeedback e
descartam respostas após remoção da página ou troca de sessão.

## 9. Como a frequência será realizada pela biometria real — fase 4.3

**O registro automático ainda não está implementado.** Nesta fase, apresentar uma
digital apenas identifica o aluno pelo fluxo real existente; não comprova presença
para o módulo acadêmico. A arquitetura foi preparada para uma integração posterior
com as regras de frequência já testadas.

### Separação de responsabilidades

| Camada | Responsabilidade |
| --- | --- |
| `BiometricReader` / adaptador Control iD existente | Conversar com o iDBio Pro, capturar identificação 1:N, tratar comunicação, timeout e cancelamento |
| `StudentBiometricService` existente | Resolver leitor/ID para o aluno local e distinguir reconhecido, inativo, sem vínculo ou não reconhecido |
| Coordenador de identificação contínua, futuro | Gerir o ciclo de captura, sessão do monitor, escolha da aula, ambiguidade e apresentação do resultado |
| `TrainingSessionService` existente nesta entrega | Consultar aulas concretas e seus estados; manter o compromisso acadêmico independente da programação semanal |
| `ClassAttendanceService` existente nesta entrega | Validar frequência, matrícula no início da aula, aluno/operador, exceção, duplicidade e auditoria |
| Repositório / SQLite | Gravar frequência e evento atomicamente, com unicidade por aluno/aula |

```mermaid
flowchart TD
    A["iDBio Pro: identificação real"] --> B["Resolver vínculo com o aluno"]
    B --> C["Coordenador 4.3: resolver a aula aberta"]
    C --> D["Serviço acadêmico: validar a frequência"]
    D --> E["SQLite: frequência única e auditoria"]
```

### Fluxo proposto, sem reescrever as regras acadêmicas

1. Operador autorizado inicia o monitor. O coordenador de captura trabalha fora
   da thread gráfica, sem manter transação de banco durante espera pelo dedo.
2. O leitor identifica um template realmente presente no aparelho. O serviço
   biométrico resolve o vínculo e devolve o aluno. Digital não reconhecida, sem
   vínculo ou vinculada a aluno inativo gera uma orientação, sem frequência.
3. O coordenador consulta aulas concretas em andamento e aplica a política de
   janela de chegada que será definida na 4.3. A política atual exige aula iniciada;
   qualquer ampliação dessa janela deverá ser explícita e testada.
4. Havendo uma aula elegível, determina seu ID. Se nenhuma for elegível, informa o
   motivo; se houver mais de uma, exige escolha explícita ou outra política
   autorizada. Não assume que toda digital pertence à próxima aula da lista.
5. Uma nova entrada confiável, a acrescentar ao serviço na 4.3, recebe aluno/aula
   e evidência de identificação real e usa origem BIOMETRIC. Ela reutiliza o caminho
   `registerInside` já usado pelo lançamento manual e pelo fechamento. Não chama
   `recordManual` para fingir uma origem biométrica e não permite ao formulário
   escolher livremente essa origem.
6. Dentro do mesmo mecanismo transacional, o serviço revalida estado, sessão,
   aluno ativo, matrícula temporal e exceção. Professor/gestor e captura não
   repetem essas regras em seus controllers. Exceções continuam exigindo autorização
   administrativa; a leitura não cria matrícula nem corrige ausências silenciosamente.
7. A origem BIOMETRIC e o evento são gravados juntos. Releituras da mesma digital
   para a mesma aula deverão retornar **presença já registrada**, sem outra linha
   ou outra presença. Um registro de ausência já existente exigirá uma política
   explícita de correção, preservando auditoria; não será sobrescrito silenciosamente.
8. O resultado é mostrado ao aluno/operador e o coordenador prepara a próxima
   captura. A presença em outra aula no mesmo dia usa outro ID de aula e pode
   gerar outro registro válido.

A entrada biométrica, resolução de aula e ciclo contínuo citados acima são a
implementação da **próxima fase**, não stubs ou integrações falsas entregues agora.
A mudança necessária no serviço será acrescentar a entrada de origem confiável e
sua resposta idempotente, preservando a política e a persistência comuns.
O cadastro de digitais, inventário e identificação manual atuais continuam separados.

### Evidência, operador e ciclo de vida

O módulo acadêmico recebe identidade do aluno e da aula, não imagens, amostras,
SDK ou templates. Metadados técnicos necessários à evidência (leitor, ID retornado,
instante e referência de tentativa) poderão ficar no adaptador/diário de identificação
da 4.3, referenciando o lançamento; não precisam contaminar o domínio acadêmico.
`recorded_by` exige um operador autenticado responsável. O monitor deverá conservar
a identidade e a geração da sessão que o iniciou e cancelar ao sair/trocar de
usuário. Nenhuma captura atrasada poderá gravar com a sessão de outro operador.
Um eventual monitor sem operador exigiria outra política explícita de autenticação,
fora desta entrega.

A 4.3 também deverá arbitrar o uso exclusivo do leitor entre identificação e
cadastro, tratar desconexão/timeouts/cancelamento e evitar ciclos paralelos. Essas
são responsabilidades do coordenador de hardware, sem reescrever aulas, matrículas,
fechamento, unicidade ou auditoria. Identificação e frequência continuarão independentes
de comandos para catracas, fechaduras ou mensalidades.

## 10. Arquivos criados e modificados

Caminhos Java relativos a `src/main/java/br/com/wadahouse`:

- Novos modelos: `model/TrainingSession.java`, `ClassAttendance.java`, `AcademicEvent.java`.
- Novos repositórios: `repository/AcademicProgramRepository.java`, `TrainingSessionRepository.java`.
- Novos serviços: `service/AcademicTime.java`, `AcademicOperations.java`,
  `TrainingSessionService.java`, `ClassAttendanceService.java`.
- Interface: `controller/TrainingSessionController.java`, `view/TrainingSessionView.java`
  e `src/main/resources/fxml/training-sessions.fxml`.
- Navegação/autorização: `controller/MainController.java`, `view/NavigationPage.java`,
  `model/Permission.java`, `service/AuthorizationService.java`, `fxml/main-window.fxml`.
- Configuração: `src/main/resources/application.properties` (fuso da academia).
- Testes: `TrainingAttendanceServiceTest`, `TrainingSessionUiTest` e atualização
  da matriz em `AuthorizationTest`.
- Documentação: este relatório, README, AGENTS e guia FXML.

## 11. Testes e resultados

Validação final concluída em 16/11/2026, com BUILD SUCCESS.

| Verificação | Resultado |
| --- | --- |
| `verify` | 141 testes encontrados: 135 aprovados; 6 gráficos opt-in ignorados nesta invocação e aprovados separadamente |
| `TrainingAttendanceServiceTest` | 25 testes aprovados: geração, vigência, versões, identidade após reagendamento/cancelamento, reposições, frequência, exceções, matrícula temporal, fechamento, indicadores, correções, rollback, concorrência entre contextos, revogação, troca de sessão e migração |
| `TrainingClassServiceTest` | 23 testes aprovados, incluindo a simulação de migração de um banco anterior à coluna de exclusão lógica |
| `AuthorizationTest` | Matriz ampliada e verificações de autorização aprovadas na suíte geral |
| `TrainingSessionUiTest` | Aprovado: carga FXML, filtros, geração, criação extraordinária, início, validação de justificativa, frequência manual, correção, confirmação do fechamento, histórico, auditoria e restrições do professor |
| Demais gráficos | NavigationUiTest, TrainingClassUiTest, StudentBiometricUiTest, AutoCompleteComboBoxUiTest e MaskedTextFieldUiTest aprovados em processos separados |
| Inspeção visual | Tela de histórico e auditoria conferida; datas e ações em português; tema mantido |
| Inspeção do pacote | Dez FXML idênticos aos fontes, novos serviços/modelos presentes e serviços acadêmicos sem dependência JavaFX/SDK; simulador operacional ausente |
| Artefatos | Executável padrão e JAR de componentes do Scene Builder gerados e conferidos |

O teste legado de migração revelou a necessidade de o trigger de vigência de
horários depender apenas de `active`, sem referência a `deleted_at`. A definição
foi ajustada; a exclusão lógica já desativa o horário e mantém seu histórico.
O teste antigo permanece inalterado e passou, assim como a suíte final completa.
Não foi necessário remover triggers para contornar a migração.

Os 135 testes gerais e os seis gráficos foram aprovados, sem falhas finais. A
inicialização Spring/JavaFX e a navegação foram exercitadas em ambiente gráfico,
com SQLite temporário e sem hardware. Os avisos de JavaFX no classpath, do
namespace 23.0.1 do FXML de turmas editado no Scene Builder (runtime 21) e de
instrumentação do Mockito não impediram os testes.

Executável: `target/wadahouse-0.1.0-SNAPSHOT.jar`.
Componente: `target/wadahouse-0.1.0-SNAPSHOT-scene-builder-components.jar`.
O nome da aplicação foi mantido.

Comandos usados em PowerShell, cada teste gráfico em uma invocação separada:

```powershell
$testRepo = Join-Path $env:TEMP 'wadahouse-maven-repository'
.\mvnw.cmd -B "-Dmaven.repo.local=$testRepo" "-Dtest=TrainingAttendanceServiceTest,AuthorizationTest" test
.\mvnw.cmd -B "-Dmaven.repo.local=$testRepo" "-Dtest=TrainingSessionUiTest" "-Dwadahouse.sessionsUiTest=true" test
.\mvnw.cmd -B "-Dmaven.repo.local=$testRepo" "-Dtest=NavigationUiTest" "-Dwadahouse.uiTest=true" test
.\mvnw.cmd -B "-Dmaven.repo.local=$testRepo" "-Dtest=TrainingClassUiTest" "-Dwadahouse.classesUiTest=true" test
.\mvnw.cmd -B "-Dmaven.repo.local=$testRepo" "-Dtest=StudentBiometricUiTest" "-Dwadahouse.biometricUiTest=true" test
.\mvnw.cmd -B "-Dmaven.repo.local=$testRepo" "-Dtest=AutoCompleteComboBoxUiTest" "-Dwadahouse.autocompleteUiTest=true" test
.\mvnw.cmd -B "-Dmaven.repo.local=$testRepo" "-Dtest=MaskedTextFieldUiTest" "-Dwadahouse.masksUiTest=true" test
.\mvnw.cmd -B "-Dmaven.repo.local=$testRepo" verify
```

O cache temporário é opcional na máquina do operador. Testes usam SQLite temporário
e leitor desabilitado/mocks, sem tocar no banco operacional ou nas digitais físicas.

## 12. Roteiro de aceitação manual

1. Entre como ADMIN/DEVELOPER sem leitor. Abra Aulas e Frequência e consulte por
   período, turma, professor e situação. Confirme que funciona desconectado.
2. Com uma turma ativa e professor vigente, gere uma semana/mês e repita a geração.
   Confira contadores e ausência de duplicidade. Tente período anterior ao marco
   de vigência e confira a orientação.
3. Use **Gerenciar**, na coluna **Gestão** da linha desejada, para abrir a página
   da aula; use **Voltar ao calendário** para retornar. A aba de gestão não aparece
   mais entre as abas de navegação. Altere um horário recorrente e confira que
   as aulas concretas permanecem iguais;
   veja o aviso de origem alterada e revise uma aula futura manualmente.
4. Crie aula extraordinária; tente dados incompletos, hora inválida e professor sem
   vínculo. Confira alertas. Teste sobreposição na mesma turma e entre turmas.
5. Reagende, cancele e prepare reposição de uma aula. Verifique IDs independentes,
   histórico e confirmação de reposição adicional. Repita a geração original.
6. Inicie uma aula de hoje cujo horário já começou. Tente iniciar uma futura e
   confira a recusa. Selecione aluno matriculado antes do começo, informe motivo e
   registre presença. Tente repetir e confira a orientação.
7. Como gestor, registre um participante sem matrícula, confirmando explicitamente
   a exceção. Confira que não surgiu matrícula permanente. Teste aluno inativo.
8. Corrija frequência com justificativa e consulte anterior/novo na auditoria.
   Confirme que existe uma única linha vigente.
9. Revise o encerramento com pendências. Primeiro cancele; depois encerre sem
   marcar ausências. Em outra aula, marque explicitamente a opção e confira que
   somente os elegíveis sem registro viraram ausentes. Matrícula posterior ao início
   deve ficar de fora.
10. Consulte histórico e indicadores. Verifique canceladas, futuras, pendentes e
    denominador. Como gestor, faça inclusão histórica em aula encerrada e confira
    que o evento se distingue de um lançamento comum.
11. Como TEACHER, consulte/inicie/encerre e registre apenas em suas turmas vigentes;
    confira a ausência de ações administrativas. Encerre a atuação em uma conta de
    teste e confira perda de acesso. STUDENT não deve ter acesso ao módulo.
12. Feche e reabra a aplicação para conferir persistência. Valide a identificação
    real pelo roteiro da fase 3 somente com dados autorizados: ela ainda não deve
    criar frequência nesta versão.

## 13. Limitações e continuidade

A agenda é tabular; sincronização em lote de aulas futuras, feriados e automação
permanente não foram implementadas. Períodos são limitados a 367 dias por consulta/
geração. Histórico de ativação anterior ao marco não é reconstruído. O estado atual
do aluno não revela sua atividade histórica; casos de aluno hoje inativo são
tratados por correção administrativa explícita, sem inferir datas de desativação.

A implementação não inclui identificação contínua, frequência automática por
leitor, abertura de fechaduras/catracas, controle físico, financeiro, gamificação
ou reintrodução do simulador. A aceitação manual com hardware não foi realizada
pelos testes automatizados. A **fase 4.2** prepara a frequência independente do
hardware; a integração real de frequência e o monitor contínuo ficam para a **4.3**.

## 14. Gestão pelo botão da linha — atualização de 17/11/2026

A coluna **Gestão** fica no início do calendário para estar visível mesmo com
rolagem horizontal. Cada aula tem um botão **Gerenciar**, que seleciona a própria
linha e abre a página de gestão correspondente. Não é necessário selecionar a
aula antes de clicar. A identificação de turma, data, horário e situação continua
visível. **Voltar ao calendário** retorna sem perder a seleção e os filtros.

A antiga aba **Gestão da aula** foi retirada da navegação. As abas visíveis são
Calendário de aulas, Frequência e Histórico e auditoria. **Nova aula / Limpar
seleção** e **Preparar reposição da selecionada** também abrem a página de gestão.
Essa navegação não grava nem muda o estado da aula por si só.

Para cancelar, como ADMIN/DEVELOPER: clique em **Gerenciar** na aula programada,
informe a justificativa, clique em **Cancelar aula selecionada** e confirme.
Professores continuam limitados às ações autorizadas de suas turmas. A página
pode ser consultada para aulas encerradas/canceladas, com ações incompatíveis
desativadas. Ao abrir outra aula, a opção de ausência no fechamento e a referência
de reposição são reiniciadas para evitar reaproveitamento involuntário.

O botão reutilizável é declarado em
`fxml/components/session-management-cell.fxml`, carregado por
`view/TrainingSessionManagementCell.java`. A fábrica de células fica no controller;
a célula usa seu item atual, garantindo que a ação acompanhe a linha após
atualização ou reutilização da tabela. O layout da página permanece no próprio
`training-sessions.fxml`, editável no Scene Builder, com `visible`/`managed`
alternados pelo controller. Nenhum serviço, regra de frequência ou migração mudou.

Validação em 17/11/2026:

- `TrainingSessionUiTest`: aprovado, cobrindo clique em linha diferente da seleção,
  gestão sem aba, retorno, nova aula, cancelamento pela página, reposição,
  frequência, fechamento, histórico e permissões do professor.
- `NavigationUiTest`: aprovado separadamente.
- `verify`: BUILD SUCCESS; 141 testes encontrados, 135 aprovados e 6 gráficos
  opt-in ignorados na execução padrão. Os dois gráficos acima foram executados
  separadamente nesta atualização.
- Coluna e página de gestão inspecionadas visualmente; JAR padrão atualizado.

Comandos, com o mesmo argumento de cache temporário descrito anteriormente:

```powershell
.\mvnw.cmd -B "-Dtest=TrainingSessionUiTest" "-Dwadahouse.sessionsUiTest=true" test
.\mvnw.cmd -B "-Dtest=NavigationUiTest" "-Dwadahouse.uiTest=true" test
.\mvnw.cmd -B verify
```

Dados operacionais e digitais reais não foram utilizados na validação.


### Contrato vigente de apuração automática — 0.9.3, 12/12/2026

Faltas do grupo matriculado no início são apuradas após o fechamento da coleta e o processamento tempestivo, somente com comprovação operacional integral. A aula permanece em andamento até o término programado; uma falta pode ser corrigida com autorização, revisão e justificativa nesse intervalo. Matrículas durante a aula permitem presença e não geram faltas automáticas. Após conclusão, o histórico permanece protegido. Critérios operacionais e validação: `phase4-4-automation-and-terminal.md`, seção de refinamento de 12/12.
