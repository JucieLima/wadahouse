# Entrega — Dashboard operacional V1

Atualização da interface: 27/11/2026. Entrega inicial: 17/11/2026. O Dashboard substitui o placeholder por uma visão operacional de
leitura. Preserva a fase 4.2 e a separação da biometria da fase 4.3.

## Referências e escopo

A interface segue prioritariamente `design/dashboard/dashboard.fxml` e a identidade
de `design/dashboard/wada_house.css`, preservados junto aos prints da pasta
`design`. O CSS de produção é `src/main/resources/css/wada_house.css`; as mudanças
explícitas do refinamento prevalecem sobre os elementos experimentais do protótipo.
A referência orienta hierarquia, atalhos, quatro KPIs, gráfico, distribuição por
faixa, agenda lateral e atividades. O aplicativo continua JavaFX/FXML, com tema,
barra lateral e tipografia locais. Não há HTML, WebView, curva SVG ilustrativa,
Tailwind, scripts ou fontes remotas em execução.

O título é **Visão Geral da Academia - nome cadastrado**. O cabeçalho consulta
a identidade por `AcademySettingsService`, com fallback `WadaHouse`, e saúda o
titular pelo nome real. Na mesma linha ficam atualização por ícone e matrícula;
a última atualização acadêmica aparece no Tooltip do primeiro botão. A atualização
dos indicadores é manual, sem polling. Os filtros de 7/30/90 dias afetam presenças e gráfico; alunos, turmas e
agenda continuam sendo indicadores atuais.

Atalhos abrem os módulos existentes: Alunos, Turmas e Horários, Aulas e Frequência
e Configurações, conforme permissões. Na agenda, **Abrir calendário** abre Aulas e
Frequência: a navegação atual não recebe uma aula individual como destino. A
página contextual de gestão continua acessível pelo Gerenciar da linha da aula.
Não foi criado um fluxo paralelo.

Não foram copiados matriz/filial, códigos de unidade, semestre fictício, check-in,
servidor online, memória JVM, financeiro, matrículas líquidas, evasão, crescimento,
promoção de faixas ou geração de convocações.


## Interface principal integrada em 27/11/2026

Menu lateral de 225 px, seleção azul-escuro/borda verde, ações de sistema na base,
barra superior com usuário e papel traduzido e breadcrumb funcional reutilizável.
Os contextos vêm dos controllers, sem histórico nem páginas intermediárias.
O botão Matricular aluno reutiliza o cadastro e respeita WRITE_STUDENTS; rascunhos
de alunos oferecem permanecer, descartar ou salvar antes de navegar/sair.

Status inferior: SELECT 1 no SQLite em segundo plano, snapshot passivo do monitor
(a cada 5 s), acesso biométrico restrito pelas permissões e versão do build-info.
Não faz diagnóstico ativo nem interfere na reserva ou captura nativa.

Os indicadores preservam as fontes e os critérios desta documentação. O layout
usa AreaChart, faixas visuais e barras horizontais, agenda lateral e cartões
compactos. O tema importa wada_house.css; componentes, eventos e layouts continuam
em FXML/JavaFX 21 com recursos relativos para edição no Scene Builder.

Checkpoint anterior: commit `113dec2`, tag
`checkpoint/pre-dashboard-refactor-20261127`. Nenhum banco ou log foi versionado.

### Refinamento visual — 27/11/2026

A estrutura FXML foi ajustada ao print manual: cabeçalho de 70 px, botões de
atualização (somente ícone) e matrícula lado a lado, atalhos de 66 px com caixas
coloridas de 40 px, indicadores de 132 px com ícones no topo direito e setas na
base. Os detalhes dos indicadores continuam disponíveis em Tooltips. Cartões
usam padding 12, borda #ededed e raio 5. As regras novas se limitam ao Dashboard;
menu, cabeçalho compartilhado, navegação, status, serviços e biometria não mudaram.

O Tooltip da atualização inclui o horário da última leitura válida. Durante a
consulta o botão exibe progresso e bloqueia solicitações simultâneas. Os períodos
7/30/90 são ToggleButtons segmentados, com seleção inicial de 30 e sempre uma
opção ativa. O X do aviso altera somente visible; managed está vinculado a visible.
A próxima ocorrência nova ou alterada pode reapresentar o aviso sem resolver dados.

Validação aprovada: `DashboardUiTest` com `-Dwadahouse.dashboardUiTest=true` e,
em processo separado, `OperationalDashboardUiTest` com
`-Dwadahouse.operationsUiTest=true`. Usados SQLite temporário e leitor mockado.
As capturas da aplicação executada foram comparadas com o print do Scene Builder
em 1366×768, 1680×900 e 1920×1080. Conferidos compactação, cores/ícones, posições,
rolagem, Tab/Shift+Tab/Space, filtros, permissões, navegação, fechamento/reexibição
sem alterar as pendências e progresso da atualização. A primeira inspeção visual
revelou altura excessiva dos atalhos; o dimensionamento foi corrigido e a rodada
final passou. O editor Scene Builder e o hardware real não foram operados.

Build aprovada: `.\mvnw.cmd -B -DskipTests package`. Logs:
`target/dashboard-refinement-ui.log`, `target/dashboard-refinement-operations-ui.log`
e `target/dashboard-refinement-package.log`. Prints em `target/dashboard/` e
`target/phase44/dashboard-refinement-warning.png` (dados exclusivos de teste).
Todos os arquivos de `design` foram preservados e comparados por SHA-256 antes/depois.
Checkpoint Git: `checkpoint/pre-dashboard-refinement-20261127`.

### Verificação da refatoração anterior

107 testes direcionados aprovados, com SQLite temporário e leitores/SDK mockados:

- `ApplicationStatusServiceTest`: 3 testes; `AttendanceAutomationTest`: 31 testes.
- `DashboardServiceTest`: 8; `TrainingAttendanceServiceTest`: 25;
  `ControlIdBiometricReaderTest`: 34.
- JavaFX em processos separados: `DashboardUiTest`, `NavigationUiTest`,
  `OperationalDashboardUiTest`, `TrainingClassUiTest`, `TrainingSessionUiTest`
  e `StudentBiometricUiTest`, com as respectivas propriedades opt-in.
- Empacotamento aprovado: `.\mvnw.cmd -B -DskipTests package`.

Os processos usam `MAVEN_OPTS=-Xms64m -Xmx256m -XX:ActiveProcessorCount=2` e
`-DargLine=-Xmx512m -XX:ActiveProcessorCount=2`. O teste do Dashboard cobre
períodos, estados vazio/erro/pessoal, permissões, atalhos, matrícula e descarte/
permanência no rascunho. Navegação verifica também status, breadcrumbs de horários,
conta/usuários, troca obrigatória de senha, logout e janela do terminal existente.

Foram conferidos limites horizontais, rolagem externa e da agenda, Tab/Shift+Tab
nas resoluções 1366×768, 1680×900 e 1920×1080. Capturas estão em
`target/dashboard/` e `target/phase44/`; incluem o painel de pendências e a gestão
contextual de aula. Os eventos de teclado são enviados ao JavaFX pelos testes;
o editor Scene Builder não foi operado. Os recursos usam FXML/CSS JavaFX 21.

**Limitação:** `BiometricAttendanceMonitorTest` não concluiu: a JVM encerrou com
código `-1073740791` (`0xC0000409`), sem resultado consolidado da classe. A falha
repetiu com limites de memória/processadores e com `-XX:TieredStopAtLevel=1`.
A causa não foi determinada; a suíte não é declarada aprovada. A integração real
não foi alterada, mas a homologação física permanece pendente e assistida.
Nenhum banco operacional ou template real foi usado. A suíte geral não foi rodada.

Logs da rodada: `target/dashboard-services.log`, `dashboard-data-regressions.log`,
`dashboard-monitor-regression.log`, `dashboard-ui.log`, `dashboard-navigation-ui.log`,
`dashboard-operations-ui.log`, `dashboard-classes-ui.log`, `dashboard-sessions-ui.log`,
`dashboard-student-biometric-ui.log` e `dashboard-package.log`.

## Indicadores: fonte, fórmula e população

| Elemento | Origem e critério |
| --- | --- |
| Alunos ativos | `student.active=1`; conta cadastros, sem juntar usuários ou matrículas |
| Turmas ativas | `training_class.active=1`; professor limitado às turmas com atuação atual em `class_teacher` |
| Horários recorrentes | `class_schedule.active=1`, de turmas ativas no mesmo contexto; informação separada de turmas |
| Aulas de hoje | `training_session.session_date` igual à data acadêmica atual; regulares, extraordinárias, reposições e canceladas persistidas |
| Situações de hoje | Contagem dos estados persistidos SCHEDULED, IN_PROGRESS, COMPLETED e CANCELLED |
| Presenças no período | Contagem de registros PRESENT em aulas IN_PROGRESS/COMPLETED já iniciadas, no intervalo inclusivo escolhido |
| Distribuição por faixa | Alunos ativos por `student.belt`; percentual = quantidade da faixa / total ativo no contexto × 100 |
| Agenda | Aulas concretas de hoje ordenadas por início, término e ID; turma, professor da própria aula, estado, tipo e presenças registradas |
| Atividades recentes | Seis eventos mais recentes de `training_session_event` e `attendance_event`, no contexto autorizado |

Alunos são contados uma vez por cadastro, mesmo com várias turmas ou contas
vinculadas. Todas as faixas do enum `Belt` são respeitadas, incluindo as infantis,
Coral, Vermelha e **Não informada** quando existirem. O arredondamento visual de
uma casa decimal pode fazer os percentuais exibidos não somarem exatamente 100%.

A agenda consulta somente aulas concretas. Não projeta aulas de horários nem
chama geração. Reagendamentos usam a data concreta, preservando a origem. Horário
transcorrido não transforma uma aula em encerrada. Aulas de turmas hoje inativas
continuam consultáveis segundo a regra acadêmica existente, embora essas turmas
não entrem no KPI de turmas ativas.

### Frequência absoluta

Cada presença é um par aluno/aula, cuja unicidade já é garantida pelo banco.
O mesmo aluno em duas aulas gera duas presenças, não duas pessoas distintas.
Ausências, aulas canceladas, ainda programadas ou futuras não entram no agregado.
O estado atual do cadastro não apaga uma presença histórica.

Não há denominador universal completo que torne esse indicador equivalente à
frequência de todos os elegíveis: existem registros pendentes, exceções e
encerramentos com decisões explícitas. A proporção entre presenças e ausências
já lançadas não mede automaticamente esse universo. Por isso, o painel usa
**Presenças no período**, sem porcentagem geral, comparação com a meta da academia
ou linha ilustrativa de meta numérica.

### Gráfico, zero e lacunas

O `AreaChart` agrupa por data da aula, não pelo instante da digitação. Um
lançamento tardio fica na data da aula correspondente. O intervalo inclui hoje
e os seis, 29 ou 89 dias anteriores.

`academic_calendar_epoch.known_since` é usado conservadoramente para evitar zeros
inventados antes do histórico de programação conhecido. Dias anteriores sem
registro são lacunas (`count=null`); a linha não as atravessa. Presenças históricas
explicitamente persistidas antes do marco aparecem como pontos reais. A partir
do marco, dias sem presença registrada recebem zero. O dia do marco pode ter
cobertura parcial; o marco não certifica completude de frequência nem cria um
denominador de elegíveis.

Zero significa **sem presença registrada**, não ausência de aluno, falta de aula
ou frequência percentual zero. Sem presenças no período, o cartão apresenta
estado vazio. Falha SQL não vira zero: o painel mostra indisponibilidade e permite
atualizar novamente.

## Autorização e sessão

O serviço exige VIEW_DASHBOARD, sessão válida e troca obrigatória de senha
concluída. A matriz existente não foi ampliada. `AuthorizationService.permissions()`
lê várias permissões com uma consulta do titular, reutilizando a matriz central.

- ADMIN/DEVELOPER: visão da academia e atalho para Configurações.
- TEACHER: alunos seguem a permissão atual de StudentService (consulta geral);
  turmas, agenda, presenças e eventos ficam limitados às turmas em que atua hoje,
  inclusive atuação auxiliar vigente. O contexto aparece no cabeçalho.
- STUDENT: somente seu cadastro vinculado, quando ativo, e sua faixa. Sem vínculo
  ou com cadastro inativo, o total pessoal é zero. Seções acadêmicas e de terceiros
  ficam ocultas com visible/managed=false; suas consultas não são executadas.
  Não se exibem zeros em lugar de indicadores restritos.

O serviço revalida sessão, papel e vínculo ao terminar. O controller verifica o
marcador antes dos callbacks. Trocar de tela, sair ou fechar descarta o controller
anterior; resultados antigos não preenchem outra sessão nem uma tela substituída.

## Pendências e atividades

As auditorias já existentes alimentam a lista de atividades reais, com ação,
turma, referência da aula e data/horário. Não são consultados nem expostos nomes
de alunos, justificativas ou valores anteriores da frequência. Não foi criado
um sistema de auditoria.

Não existem estado formal de homologação, obrigação universal de repor toda aula
cancelada ou prazo obrigatório de completar lançamentos. Sem frequência não
equivale a ausência ou falha administrativa. Avisos e identificações pendentes
vêm de `OperationalDashboardService`, com a autorização acadêmica existente.
O cartão e o aviso superior ficam ocultos quando não há pendências; falhas de
consulta exibem indisponibilidade e permitem tentar novamente. A atribuição
preserva a justificativa em edição e a proteção de saída do fluxo existente.

## Arquivos e arquitetura

| Arquivo | Responsabilidade |
| --- | --- |
| `model/DashboardData.java` | Snapshot imutável e projeções de dia/faixa/aula/atividade |
| `repository/DashboardRepository.java` | SELECTs agregados e projeções em lote, sem migração ou escrita |
| `service/DashboardService.java` | Autorização, contexto, período, fuso e transação de leitura |
| `controller/DashboardController.java` | Estados, eventos, gráfico, permissões recebidas e reflow |
| `controller/DashboardBeltController.java` | Linhas de graduação |
| `controller/DashboardAgendaController.java` | Linhas de aula e atalho ao calendário |
| `controller/DashboardActivityController.java` | Eventos reais traduzidos para apresentação |
| `view/DashboardView.java` | Nova árvore/controller por abertura |
| `resources/fxml/dashboard.fxml` | Layout, filtros, indicadores, gráfico e placeholders |
| `resources/fxml/components/dashboard-*-row.fxml` | Três layouts de linhas dinâmicas |
| `resources/css/theme.css` | Estilos locais `.dashboard-*` |
| `controller/MainController.java` | Rotas existentes, troca de conteúdo e descarte do painel |
| `view/NavigationPage.java` | Título/subtítulo funcionais |
| `service/AuthorizationService.java` | Consulta conjunta de permissões sem alterar papéis |
| `test/.../DashboardFixture.java` | Dados sintéticos somente em SQLite temporário |
| `test/.../DashboardServiceTest.java` | Contagens, período, estados, acesso, falhas e ausência de escrita |
| `test/.../DashboardUiTest.java` | FXML, filtros, atalhos, papéis, estados, teclado e resoluções |
| `test/.../AuthorizationTest.java` | Regressão da consulta conjunta de permissões |
| README, design-system e fxml-views | Uso, metodologia, estilo e edição |

Java parte de `src/main/java/br/com/wadahouse`, recursos de `src/main` e testes
de `src/test/java/br/com/wadahouse`.

O painel não altera o esquema SQLite. Usa até sete leituras de dados em lote
(instituição, alunos/faixas, turmas/horários, agenda, marco, presenças e eventos),
além da autorização. Não há consultas por linha, aluno ou ponto do gráfico.
Todas ocorrem fora da thread JavaFX, em transação de leitura. Bloqueios e escritas
de AcademicOperations permanecem nas ações acadêmicas existentes.

## Estados, responsividade e Scene Builder

Carregamento oculta indicadores até confirmar a leitura. Falha usa mensagem
contextual e UserFeedback, sem apresentar dados como atualizados. Banco vazio
possui contagens reais zero e placeholders. A agenda tem rolagem própria e o
painel tem rolagem vertical externa. Atalhos/KPIs passam de quatro para duas/uma
coluna; cabeçalho e área principal também se reorganizam.

Os FXMLs usam JavaFX e Ikonli já disponíveis, sem dependências novas. Para editar,
importe os JARs Ikonli descritos em fxml-views.md e abra dashboard.fxml e as três
linhas. Não há novo componente a instalar no JAR de componentes compartilhados.
O Scene Builder não foi operado; o carregamento real pelo FXMLLoader e os recursos
empacotados são verificados separadamente, sem declarar uso do editor.

## Validação da entrega inicial (histórico)

1. Abra o executável padrão como ADMIN/DEVELOPER; confira nome, saudação, data e
   contagens contra os módulos existentes.
2. Use os quatro atalhos e links dos KPIs; retorne ao Dashboard. Na agenda,
   Abrir calendário abre Aulas e Frequência para usar Gerenciar na linha da aula.
3. Escolha 7/30/90 dias; confira total, datas, lacunas e lançamentos tardios. Aulas
   canceladas não contam presença.
4. Confira faixas e Não informada. Compare alunos ativos, sem multiplicar cadastros
   com várias matrículas.
5. Verifique banco novo e dia sem aulas usando ambiente temporário. Não gere
   demonstrações nem frequência para preencher o painel operacional real.
6. Entre como professor e aluno; confira seus respectivos contextos de acesso.
7. Confira Tab/Shift+Tab, Space, rolagem externa e da agenda nas três resoluções.
8. Edite Minha conta ou Configurações e tente voltar ao Dashboard: a proteção de
   alterações deve oferecer salvar, descartar e permanecer.

## Limites

Percentual geral e meta dependem de elegibilidade/cobertura completas. Pendências
formais, financeiro, evasão, promoção de faixas, dispositivos, identificação
contínua, multiacademia e sincronização não foram acrescentados. O painel não
modifica regras, programação, dados acadêmicos ou integração biométrica.

## Verificações executadas

| Verificação | Resultado |
| --- | --- |
| DashboardServiceTest | Oito testes aprovados; inclui os quatro papéis, dados vazios, datas/fuso, contagens, lacunas, consultas em lote, sessão substituída e erro sem retorno de zeros |
| DashboardUiTest | Aprovado; filtros, atalhos e agenda, contextos de professor/aluno, falha e recuperação, sessão encerrada e descarte de tela antiga |
| NavigationUiTest | Aprovado em invocação separada |
| AccountProfileUiTest | Aprovado em invocação separada, preservando a proteção ao voltar ao Dashboard |
| AcademySettingsUiTest | Aprovado em invocação separada, preservando salvamento/descarte/navegação |
| verify | BUILD SUCCESS: 168 descobertos, 159 aprovados, nove gráficos opt-in ignorados; zero falhas/erros |
| Empacotamento final | BUILD SUCCESS; JAR executável padrão e JAR de componentes gerados |

Quatro dos nove gráficos opt-in foram executados separadamente: 163 testes
distintos aprovados no conjunto. Os cinco gráficos de módulos não alterados
(turmas, aulas, biometria, autocomplete e máscaras) não foram reexecutados como
opt-in. A suíte geral inclui AccountProfileServiceTest, AcademySettingsServiceTest,
TrainingAttendanceServiceTest e a matriz de autorização.

Comandos principais, sempre com processos separados para os gráficos:

```powershell
.\mvnw.cmd -B '-Dtest=DashboardServiceTest' test
.\mvnw.cmd -B '-Dtest=DashboardUiTest' '-Dwadahouse.dashboardUiTest=true' test
.\mvnw.cmd -B '-Dtest=NavigationUiTest' '-Dwadahouse.uiTest=true' test
.\mvnw.cmd -B '-Dtest=AccountProfileUiTest' '-Dwadahouse.accountUiTest=true' test
.\mvnw.cmd -B '-Dtest=AcademySettingsUiTest' '-Dwadahouse.settingsUiTest=true' test
.\mvnw.cmd -B verify
.\mvnw.cmd -B -DskipTests package
```

Os processos desta verificação usaram `MAVEN_OPTS=-Xms64m -Xmx256m
-XX:ActiveProcessorCount=2` e o argumento de teste
`-DargLine=-Xmx512m -XX:ActiveProcessorCount=2`, sem mudar a configuração da
aplicação distribuída. A última invocação gráfica confirma também o estado de
erro sem manter o título Carregando e as referências de tema dos três FXMLs de
linhas. Depois dela, o empacotamento recompõe o executável atualizado.

Foram conferidos limites horizontais, Tab/Shift+Tab, Space para atualizar,
rolagem externa e agenda nas três resoluções. Capturas do topo, gráfico e fim
do painel foram inspecionadas, além dos estados pessoal e de erro, em
`target/dashboard/`. Os eventos de teclado são enviados ao JavaFX pelo teste;
o editor Scene Builder não foi operado. Nenhum teste usa banco operacional,
leitor real ou imagens/dados pessoais reais.

Logs em `target/dashboard-service-tests.log`, `dashboard-ui-tests.log`,
`dashboard-ui-final.log`, `dashboard-navigation-tests.log`,
`dashboard-profile-tests.log`, `dashboard-settings-tests.log`,
`dashboard-verify.log` e `dashboard-package.log`. As falhas SQL sintéticas
registradas nos logs verificam a recuperação e são esperadas nos respectivos
cenários; não representam erro na rodada final. Avisos já existentes do JavaFX
sobre classpath e namespace de telas anteriores não impediram a validação.

O executável contém o DTO, serviço, repositório, controllers, dashboard.fxml,
os três FXMLs de linhas e o tema conferidos contra a compilação/fontes atuais.
O JAR de componentes compartilhados continua contendo as máscaras, telefone,
senha e seus recursos anteriores; o Dashboard usa controles JavaFX padrão e
Ikonli, sem nova biblioteca de componentes.

## Refinamento da AppBar — 28/11/2026

A região de identificação inteira abre um ContextMenu com Minha Conta e Sair,
reutilizando os handlers laterais e suas proteções de edição. O menu branco tem
ícones, hover, borda, sombra e saída em vermelho discreto; alinha à direita abaixo
do perfil, respeitando também o ajuste nativo aos limites do monitor.

A foto existente vem de `AccountProfileService.loadPhoto`, restrito ao titular
da sessão. Consulta e decodificação ocorrem em segundo plano; resultados antigos
são descartados após logout ou atualização mais recente. O recorte central
circular tem 34 px e preserva proporções. Ausência, arquivo inválido ou falha
de consulta mantêm o ícone anterior. O sucesso da troca de foto em Minha Conta
aciona a notificação já utilizada para atualizar a identidade do cabeçalho.
FXML, tema, atalhos laterais e referências de `design` foram preservados.

Verificação direcionada: 9 testes de `AccountProfileServiceTest`,
`AccountProfileUiTest` e `NavigationUiTest` (cada gráfico em processo separado),
todos aprovados. Cobertura: leitura de foto com validação de sessão, ausência e
imagem inválida, atualização no cabeçalho pela notificação do perfil, recorte,
navegação pelo menu, breadcrumb, seleção lateral, logout, foco, Esc e rolagem.
Layouts e capturas de Minha Conta conferidos em 1366×768, 1680×900 e 1920×1080;
quando a janela excede a tela física, o popup permanece limitado pelo JavaFX.

```powershell
.\mvnw.cmd -B test '-Dtest=AccountProfileServiceTest'
.\mvnw.cmd -B test '-Dtest=AccountProfileUiTest' '-Dwadahouse.accountUiTest=true'
.\mvnw.cmd -B test '-Dtest=NavigationUiTest' '-Dwadahouse.uiTest=true'
.\mvnw.cmd -B package -DskipTests
```

Logs: `target/appbar-service-tests.log`, `target/appbar-profile-ui-tests.log`,
`target/appbar-navigation-ui-tests.log` e `target/appbar-package.log`.
Os testes usam SQLite temporário, imagens sintéticas e eventos JavaFX. O seletor
nativo de arquivos, clique externo ao popup e Scene Builder não foram operados
manualmente nesta rodada. Nenhum banco operacional ou leitor real foi utilizado;
a suíte completa não foi executada. Persistência de foto é coberta no serviço;
o callback após a escolha do arquivo foi conferido no código.
