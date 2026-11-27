# Fase 4.3 — Identificação contínua e frequência biométrica

> Evolução na [fase 4.4](phase4-4-automation-and-terminal.md): coleta antecipada,
> automação de sessões, pendências persistentes e terminal independente substituem
> as restrições operacionais anteriores. Aulas concluídas não aceitam novas
> inclusões ou correções nesta fase. O texto abaixo preserva o histórico da entrega.


Infraestrutura e interface implementadas em 18/11/2026. A validação automatizada e a validação
física são etapas distintas. A aceitação com o iDBio Pro depende da execução
assistida do roteiro abaixo; não é comprovada por mocks ou pelo empacotamento.

## Operador e fluxo

ADMIN/DEVELOPER abre **Aulas e Frequência → Monitor biométrico**, conecta o
leitor, confere seus detalhes administrativos, seleciona uma aula em andamento
e inicia. A opção **Resolução automática pela matrícula do aluno** permite
resolver a aula a cada leitura. Pausar cancela a captura e mantém a reserva;
Retomar inicia outra captura depois da pausa completa. Parar aguarda a liberação
efetiva antes de liberar cadastro, inventário, identificação manual e exclusão.
Navegação, retorno ao calendário, logout e fechamento solicitam parada.
O retorno mantém a abertura do calendário, seus filtros, seleção e rascunhos;
a página fica coberta durante o monitoramento e é descartada ao navegar para
outro módulo. Atualizar no calendário consulta novamente os dados persistidos.

A tela é operacional, para identificação e acompanhamento pelo administrador;
não é um visor público independente. O resultado grande apresenta nome, faixa,
situação, aula e orientação. Série/firmware ficam no painel administrativo
recolhido. IDs de templates e amostras não aparecem no resultado. Não havia
protótipo aprovado específico do monitor: cartões, cores e tipografia seguem o
design system existente, com fluxo FXML próprio e rolagem vertical.
A configuração da aula fica em painel expansível e é recolhida ao iniciar;
o cartão de identificação permanece na área visível durante o monitoramento,
inclusive em 1366×768. Ao parar, o operador pode expandir a configuração novamente.
Datas usam o formato brasileiro e ocorrências respeitam o fuso acadêmico configurado.

## Arquitetura e fronteira confiável

`BiometricAttendanceMonitor` é o coordenador único da aplicação. Seu worker
executa identificações sucessivas pelo `BiometricReader` existente, fora da
thread gráfica. A captura continua no executor nativo do adaptador. Um intervalo
de um segundo entre resultados e 800 ms após timeout/cancelamento evita ciclos
agressivos. Durante a espera, sessão, permissão, página e aula fixa são
reavaliadas aproximadamente a cada 100 ms (mais a latência das consultas).

`StudentBiometricService.MonitorLease` reserva a mesma porta de exclusão usada
pelas operações administrativas, incluindo os períodos de pausa e cancelamento.
O adaptador mantém ainda sua exclusividade nativa global por JVM. O monitor
confere a identidade do dispositivo antes/depois das capturas. O leitor não
é aberto automaticamente ao iniciar a aplicação.

Uma leitura bem-sucedida emite `BiometricIdentification`, evidência interna de
uso único e construção restrita ao pacote de serviços. Ela transporta apenas
referências e um validador da sessão/contexto, sem tipos do SDK. Controllers
não recebem a evidência e não podem escolher a origem BIOMETRIC. A identificação
manual em Alunos continua sem registrar frequência.

`ClassAttendanceService.recordBiometric`, também interno ao pacote, consome
a evidência. Dentro de `AcademicOperations.write(RECORD_ATTENDANCE)`, adquire
`academic_write_lock`, resolve o vínculo local atualizado, revalida o operador,
seleciona a aula, valida matrícula e chama o caminho comum `registerInside`.
Frequência PRESENT/BIOMETRIC, auditoria e revisão da aula são persistidas na
mesma transação. Sucesso só é publicado após o retorno do commit.

Não há transação durante espera USB, geração de aulas, criação de matrícula,
exceção acadêmica automática, correção de ausências ou comando de acesso físico.
Nenhuma migração destrutiva ou nova tabela é necessária. Bancos e eventos
anteriores, inclusive o marco de vigência, são preservados.

## Seleção e elegibilidade

Somente `IN_PROGRESS` recebe biometria. SCHEDULED, COMPLETED e CANCELLED são
recusadas, sem iniciar ou encerrar aulas automaticamente. A consulta inclui as
aulas concretas ainda em andamento, sem deduzir estado pelo relógio.

- **Aula fixa:** valida exclusivamente a escolhida e sua matrícula. Se deixar de
  estar em andamento, cancela a captura e pausa; é necessário parar e selecionar
  outra aula. Não há troca silenciosa para outra aula.
- **Automático:** filtra aulas autorizadas em andamento pela matrícula no início
  concreto. Zero candidatas informa falta de aula ou matrícula; uma registra;
  várias informam ambiguidade e exigem parar/escolher aula fixa/repetir a leitura.
- Aluno deve estar ativo e possuir matrícula válida no instante de início
  concreto, com os mesmos critérios históricos da frequência manual.
- Sem matrícula, orientar o fluxo administrativo de participação excepcional.
  A biometria não confirma exceções, mesmo para administrador.
- Vínculo ausente e digital desconhecida têm resultados próprios, sem escrita.

Uma presença existente retorna **Presença já registrada**, sem atualizar origem,
revisão ou auditoria. Ausência existente permanece intacta e exige correção
administrativa justificada. Outra aula, com outro ID, pode receber presença do
mesmo aluno. Unicidade `(session_id, student_id)` e bloqueio acadêmico continuam
protegendo operações concorrentes.

## Permissões, falhas e cancelamento

Exige simultaneamente MANAGE_BIOMETRICS e RECORD_ATTENDANCE, com a matriz vigente:
ADMIN/DEVELOPER. Professores continuam com frequência manual nas turmas permitidas,
sem nova permissão administrativa. Troca de usuário, novo login da mesma conta,
logout, conta desativada ou revogação invalidam a captura original.

Estados explícitos: parado, iniciando, ativo/aguardando, pausando, pausado,
parando, desconectado, sessão revogada e erro. Resultados distinguem digital
desconhecida/sem vínculo, inativo, aula inválida, nenhuma aula, ambiguidade,
matrícula ausente, duplicidade, ausência existente e sucesso persistido.

Timeout e cancelamento recuperáveis retornam à espera com intervalo. Falha de
comunicação/SDK para o monitor e exige conferência e reconexão explícita. Use
**Desconectar leitor** e depois **Conectar leitor** para recriar a sessão nativa;
o adaptador permite desconectar sem destruir seus executores. Falha de conexão
ou de banco é informada em português. Em falha transacional, o monitor para,
não repete automaticamente a gravação e orienta conferir a frequência persistida
antes de reiniciar. Releitura posterior consulta o registro sob bloqueio.

A reserva só termina após a future da captura e a future do cancelamento nativo.
A página conserva a Task retornada por `AsyncAction` e a cancela ao ser descartada,
sem forçar interrupção da chamada nativa. O descarte é idempotente, interrompe o
timer de apresentação e solicita parada ao coordenador; callbacks antigos não
atualizam outra página ou sessão. Cancelar a Task não libera a reserva do leitor.
Se o SDK não retornar, permanece em parada, sem disponibilizar outra operação.
No encerramento do bean, há espera limitada de cinco segundos, com aviso no log
e preservação da reserva quando o dispositivo ainda não retornou; não se força
liberação sobre uma captura nativa. Um SDK travado pode exigir fechar o processo
e restabelecer o serviço/dispositivo com acompanhamento do operador.

Não foi criado diário de tentativas. Resultados não persistidos permanecem apenas
na memória do monitor, substituídos pela próxima ocorrência; não existe retenção
de imagens, templates, scores ou amostras em SQLite/logs/serviços externos.
Eventos acadêmicos seguem a retenção já existente, incluindo origem e operador.

## Arquivos

Criados (Java em `src/main/java/br/com/wadahouse`):

- `service/BiometricIdentification.java`, `service/BiometricAttendanceMonitor.java`.
- `controller/BiometricMonitorController.java`, `view/BiometricMonitorView.java`.
- `src/main/resources/fxml/biometric-monitor.fxml`.
- Testes `BiometricAttendanceMonitorTest` e `BiometricMonitorUiTest`.
- Este documento.

Modificados: `ClassAttendanceService`, `StudentBiometricService`,
`TrainingSessionRepository`, `BiometricReader`, `ControlIdBiometricReader`,
`MainController`, `TrainingSessionController`, `TrainingSessionView`,
`NavigationPage`, `training-sessions.fxml`, `main-window.fxml`, `theme.css`,
`view/AsyncAction`, testes de frequência, adaptador, biometria e navegação,
README, AGENTS, design system, guia FXML e
nota de continuidade da fase 4.2. Não foram adicionadas dependências.

## Verificação automatizada

Usar somente SQLite temporário e leitor mock. Cada JavaFX opt-in roda em um
processo separado. Principais comandos executados na raiz:

```powershell
$env:MAVEN_OPTS='-Xms64m -Xmx256m -XX:ActiveProcessorCount=2'
$phase43Jvm='-DargLine=-Xmx512m -XX:ActiveProcessorCount=2'
.\mvnw.cmd -B $phase43Jvm '-Dtest=BiometricAttendanceMonitorTest,TrainingAttendanceServiceTest' test
.\mvnw.cmd -B $phase43Jvm '-Dtest=BiometricAttendanceMonitorTest' test
.\mvnw.cmd -B $phase43Jvm '-Dtest=BiometricMonitorUiTest' '-Dwadahouse.monitorUiTest=true' test
.\mvnw.cmd -B $phase43Jvm '-Dtest=TrainingSessionUiTest' '-Dwadahouse.sessionsUiTest=true' test
.\mvnw.cmd -B $phase43Jvm '-Dtest=StudentBiometricUiTest' '-Dwadahouse.biometricUiTest=true' test
.\mvnw.cmd -B $phase43Jvm '-Dtest=NavigationUiTest' '-Dwadahouse.uiTest=true' test
.\mvnw.cmd -B $phase43Jvm clean verify
```

Resultados finais, em 18/11/2026:

| Verificação | Resultado |
| --- | --- |
| `clean verify` | BUILD SUCCESS; 200 testes encontrados, 190 aprovados e dez gráficos opt-in ignorados; nenhuma falha ou erro |
| `BiometricAttendanceMonitorTest` | 30 cenários aprovados na suíte final |
| Regressões de serviço incluídas | TrainingAttendanceServiceTest (25), StudentBiometricServiceTest (33), ControlIdBiometricReaderTest (25), além dos demais serviços existentes |
| `BiometricMonitorUiTest` | Aprovado separadamente: identificação, presença, pausa/retomada, saída, reabertura, filtros preservados, permissões e três resoluções |
| `TrainingSessionUiTest` | Aprovado separadamente: fluxo acadêmico manual, correção, encerramento e histórico |
| `StudentBiometricUiTest` | Aprovado separadamente: vínculo, identificação, cadastro, inventário, exclusão e cancelamento com leitor mock |
| `NavigationUiTest` | Aprovado separadamente: login/senha, rotas, permissões e calendário nas três resoluções |
| Empacotamento | Executável padrão e JAR de componentes gerados; 17 recursos/classes conferidos por SHA-256 contra fontes/compilação; SDK e JNA preservados |
| Hardware e Scene Builder | Não executados; validação assistida pendente |

São 194 casos distintos aprovados no conjunto da suíte geral e dos quatro
gráficos. Os outros seis gráficos não foram reexecutados como opt-in. Os testes
gráficos antigos de biometria e navegação usam espera máxima de 30 segundos por
ação JavaFX, mantendo suas verificações funcionais. Falhas SQL sintéticas nos
logs exercitam rollback/recuperação; os avisos preexistentes do JavaFX e Mockito
não impediram os resultados finais acima.

Evidências finais na raiz do projeto:

- [Suíte e executável](../logs/phase43-delivery-verify.log).
- [Monitor gráfico](../logs/phase43-current-monitor-ui.log),
  [aulas e frequência](../logs/phase43-current-sessions-ui.log),
  [biometria em Alunos](../logs/phase43-current-biometric-ui.log) e
  [navegação](../logs/phase43-current-navigation-ui.log).
- [Teste específico do cancelamento nativo](../logs/phase43-cancel-test.log).
- [Falhas de conexão/desconexão com orientação em português](../logs/phase43-reader-feedback-test.log).
- [Conferência do pacote](../verification/phase43/package-check.txt).
- Capturas em `verification/phase43/`: `monitor-<resolução>-top/bottom/recorded.png`
  e `calendar-<resolução>-top/bottom.png`. Exemplo:
  [presença em janela de 1366×768](../verification/phase43/monitor-1366x768-recorded.png).

Artefatos: `target/wadahouse-0.1.0-SNAPSHOT.jar` e
`target/wadahouse-0.1.0-SNAPSHOT-scene-builder-components.jar`.

O teste do monitor cobre registro/auditoria, repetição, matrícula temporal,
inativo, desconhecido, sem vínculo, estados de aula, ambiguidade, seleção fixa,
ausência anterior, rollback, revogação, logout, troca de sessão, comunicação,
timeout, cancelamento, pausa/retomada, parada/reinício, exclusão mútua com
cadastro/inventário, concorrência de frequência entre contextos SQLite,
troca de leitor, conclusão do cancelamento nativo, pausa durante transação e
remoção da página. Snapshots de outro login não apresentam resultados antigos.
O teste FXML cobre navegação, permissões, controles, resultado e as resoluções
1366×768, 1680×900 e 1920×1080, com teclado, rolagem e capturas de tela.
As medidas são das janelas; a área útil desconta suas decorações. O cartão de
identificação no estado Presença registrada foi conferido inteiro nos viewports
da página e da janela principal. Tab, Shift+Tab e Space usam eventos JavaFX
sintéticos. O calendário vazio também foi conferido nas três resoluções, com
acesso ao botão do monitor e ao fim da página. O fluxo manual preenchido foi
exercitado separadamente por TrainingSessionUiTest. Colunas da tabela conservam
o comportamento existente de redimensionamento/rolagem; outros DPIs, todas as
combinações de textos longos e o editor Scene Builder exigem revisão manual.

## Inicialização isolada e validação física assistida

**Pendente: nenhum teste físico desta fase foi declarado aprovado.** COM5,
firmware 1.6.4 e SDK 1.7.0 são referências anteriores, não observações atuais.
O template `900001` nunca deve ser excluído, sobrescrito ou desvinculado
automaticamente. Os testes automatizados não inicializam o leitor real.

1. Feche outras aplicações/exemplos que usem o SDK e a instância antiga do
   WadaHouse. Confira BioUSB e a porta no Gerenciador de Dispositivos.
2. Provisione uma conta de teste conforme o README, usando um diretório de dados
   exclusivo. Não reutilize o banco operacional nem suas credenciais de alunos.
3. Execute o JAR padrão, substituindo `<PORTA_CONFIRMADA>` e o caminho isolado:

   ```powershell
   java -jar .\target\wadahouse-0.1.0-SNAPSHOT.jar --wadahouse.data-dir=C:\WadaHouse-validacao-43 --wadahouse.biometric.enabled=true --wadahouse.biometric.serial-port=<PORTA_CONFIRMADA>
   ```

4. Em Alunos, conecte e anote modelo, firmware, série e inventário realmente
   retornados. Não altere templates para preparar o teste. Confira o ID 900001
   somente se estiver presente; sua presença não prova a identidade do titular.
5. Execute identificação 1:N e apresente a digital de teste quando solicitado.
   Registre o resultado observado. Teste Cancelar captura sem apresentar dedo,
   timeout e desconexão/recuperação. Esses passos iniciais são somente leitura.
6. Crie aluno fictício ativo. Se a digital de teste for dele neste contexto,
   use **Vincular ID existente**, conferindo série, titular e dedo e confirmando
   explicitamente. Nunca cadastre por cima de 900001.
7. Crie professor/turma de teste e matricule o aluno **antes** do início concreto
   da aula. Crie aula de teste com horário futuro próximo, aguarde o horário
   real e inicie explicitamente. Não altere relógio, datas históricas ou aulas reais.
8. Abra Monitor biométrico, conecte, confira série, selecione a aula e inicie.
   Apresente a digital. Confira **Presença registrada**, aluno e aula corretos.
9. Pare e confira a frequência/auditoria em Aulas e Frequência e, em consulta
   somente leitura ao banco isolado, `class_attendance` e `attendance_event`:

   ```sql
   SELECT session_id, student_id, status, source, recorded_by, revision
   FROM class_attendance;
   SELECT session_id, student_id, actor_id, action, new_value, justification
   FROM attendance_event ORDER BY id;
   ```

10. Reinicie e releia: **Presença já registrada**, uma frequência e um evento de
    lançamento. Teste outra turma/aula de teste sem matrícula válida: deve orientar
    a administração, sem frequência ou matrícula automática.
11. Teste Pausar (aguardar liberação), Retomar, Parar durante captura, nova
    inicialização e tentativa administrativa concorrente. Não deve haver duas
    capturas nem liberação antecipada.
12. Encerre a aula fixa por outro fluxo autorizado: o monitor deve pausar e
    recusar retomada para a mesma aula. Teste navegação, logout e troca de usuário
    com captura pendente: nenhuma leitura atrasada deve ser persistida.
13. Desconecte o cabo durante espera e confira falha explícita, parada, ausência
    de frequência e reconexão manual. Confira timeout sem loop rápido.
14. Pare, aguarde leitor liberado, desconecte e feche. Preserve 900001 e os
    demais templates. Registre evidências, série, porta, horários, resultados e
    pendências separadamente da validação automatizada.

Não existem catraca, fechadura, visor externo, ESP32, financeiro, reconhecimento
facial, janela antecipada ou automação de início/encerramento. Scene Builder e
hardware exigem aceitação manual; o FXMLLoader não comprova essas etapas.
