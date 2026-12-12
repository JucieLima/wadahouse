# WadaHouse — Diretrizes de desenvolvimento

## 1. Colaboração Humano-IA

O objetivo é entregar software útil, funcional, seguro e sustentável, com simplicidade e uso racional de tempo e tokens.

- Valorizar software funcionando, entregas completas, comunicação direta, colaboração, adaptação e autonomia responsável acima de processos rígidos, documentação excessiva e planejamento interminável.
- O humano define objetivos, prioridades e regras de negócio; o agente tem autonomia sobre decisões técnicas de baixo risco. Solicitar autorização para operações irreversíveis, de alto impacto, mudanças arquiteturais substanciais ou decisões de negócio materialmente ambíguas.
- Analisar o código e a documentação relevante antes de implementar. Reutilizar estruturas existentes, preservar funcionalidades operacionais e evitar dependências, abstrações e refatorações desnecessárias.
- Agrupar tarefas relacionadas em entregas funcionais; dividir etapas quando complexidade, risco ou facilidade de homologação justificar. Não exigir aprovações intermediárias sem necessidade nem antecipar funcionalidades fora do escopo.
- Investigar e reproduzir defeitos antes de corrigir; distinguir evidências, hipóteses e limitações. Quando houver contexto suficiente, implementar diretamente e comunicar decisões técnicas relevantes.
- Priorizar requisitos, segurança, integridade, funcionamento correto, simplicidade, compatibilidade, manutenção e desempenho. Agilidade não justifica negligenciar riscos críticos.

### Vigência das instruções

Este arquivo reúne orientações permanentes e contratos vigentes. Documentos de fases anteriores são referências históricas: consultar somente os trechos pertinentes e não reintroduzir comportamentos superados. Alterações de regras de negócio expressamente solicitadas pelo humano substituem a regra correspondente após implementação e validação; atualizar a documentação afetada. Em conflitos materiais não resolvidos, preservar segurança e integridade e solicitar definição. O planejamento de versões não pertence a este arquivo.

## 2. Arquitetura e integridade

Aplicação desktop de gestão de academia de Jiu-Jitsu: Java 21, JavaFX, Spring Boot sem servidor web, Maven e SQLite persistente local. Consultar `pom.xml` para versões compatíveis. Pacote raiz: `br.com.wadahouse`.

| Pacote | Responsabilidade |
| --- | --- |
| `model` | Modelos e permissões |
| `repository` | SQL, migrações idempotentes e persistência |
| `service` | Regras de negócio, autorização e transações, sem JavaFX |
| `service.biometric` | Contrato e integração com o leitor real |
| `controller` | Eventos FXML e coordenação da interface |
| `view` | Carregadores, componentes e utilitários JavaFX |
| `config` | Inicialização e configuração Spring/SQLite |

- Preservar bancos existentes e o diretório `wadahouse.data-dir`. Nunca recriar banco, apagar tabelas/dados operacionais ou remover triggers para facilitar alterações ou testes. Usar migrações compatíveis, backups e mecanismos de recuperação proporcionais ao risco.
- Aplicar autorização nos serviços e na interface; ocultar controles não autorizados com `visible` e `managed`, sem consultar dados restritos.
- Preservar as proteções existentes de armazenamento, criptografia, chaves, templates, integridade e recuperação. Não expor credenciais ou dados sensíveis em logs, relatórios ou Git.
- Não restaurar simulador operacional de biometria nem converter registros simulados em frequência real. Preservar a integração física e os contratos do fabricante; testes automatizados usam mocks e dados isolados.

## 3. UX/UI e construção de telas

Consultar `docs/design-system.md` e `docs/fxml-views.md` quando pertinente. Os arquivos FXML, CSS, imagens e protótipos fornecidos em `design` são referências oficiais; não modificá-los sem solicitação nem descaracterizar a identidade visual. Protótipos não autorizam expansão de escopo, estados fictícios ou integrações não solicitadas.

### Experiência operacional

- Identificar usuário, tarefa, ações, navegação, permissões e estados necessários. Usar convenções desktop, rótulos claros, ações próximas dos registros e fluxos que dispensem instruções externas.
- Manter a entidade selecionada claramente identificada em abas e modais. Preservar seleção, rascunho e contexto durante navegação e tarefas assíncronas; distinguir ações globais e individuais. Não exigir seleção redundante em outra aba.
- Planejar estados inicial, carregando, vazio, erro, sucesso, indisponível e edição não salva. Não anunciar sucesso antes da persistência confirmada.
- Validar progressivamente ao concluir a edição e integralmente ao salvar. Preservar rascunhos em falhas; proteger alterações não salvas em navegação, logout e fechamento, oferecendo permanecer, salvar ou descartar. Não criar confirmações triviais; identificar registros e consequências em conflitos e exclusões.
- Usar mensagens contextuais em português, com orientação de correção. Utilizar `UserFeedback` e `AsyncAction` ou tratamento especializado equivalente da biometria. Informar cancelamentos e resultados; sem seleção, orientar e não alterar dados. Distinguir inclusão de salvamento de registro existente.
- Garantir contraste, teclado, foco visível, rótulos acessíveis e informação textual além de cor/ícones. Apontar o primeiro campo inválido quando aplicável. Preservar temas existentes, formatos brasileiros e consistência visual.
- Nas telas afetadas, verificar rolagem, teclado e ausência de cortes em 1366×768, 1680×900 e 1920×1080. Informar o que foi efetivamente verificado e limitações; não presumir homologação visual.

### FXML obrigatório

- Declarar layouts, formulários, menus, abas, botões, colunas e placeholders em `src/main/resources/fxml`; aparência em CSS, incluindo `css/theme.css`. Preservar edição no Scene Builder, `fx:controller`, `fx:id`, handlers `onAction="#metodo"` e IDs usados em CSS/testes.
- Não montar telas completas em Java. `*View` pode carregar telas; controllers tratam eventos, bindings, conversores, fábricas de células, permissões e chamadas a serviços. `Alert` e células dinâmicas podem usar a API JavaFX.
- Reutilizar `fx:include` e componentes quando útil. Preservar a inclusão da seção biométrica em `students.fxml` com controller próprio.
- Uma árvore visual e um controller por abertura; controllers/includes geridos pelo Spring usam controller factory e escopo prototype. Outros carregadores podem fornecer controller por construtor. Inicializar controles após injeção FXML.
- Manter I/O e operações do leitor fora da JavaFX Application Thread. Capturar valores antes da tarefa, manter a operação vinculada à entidade original e descartar resultados de sessões/telas invalidadas.
- Usar `br.com.wadahouse.view.MaskedTextField` com `mask` no FXML (ex.: `mask="##:##" promptText="HH:mm"`); não instalar máscaras no controller nem retornar a `TimeTextField`. `getText()` fornece valor formatado; `getPlainText()`/`plainTextProperty()` fornece conteúdo sem literais quando requerido. Validar completude, faixa e regras separadamente. Preservar colagem, seleção, cursor, exclusão, desfazer/refazer, preenchimento programático e comportamento vazio/`_` incompleto. Usar DatePicker para datas; não impor máscaras incompatíveis a campos livres/legados.
- Para Scene Builder, usar `target/wadahouse-0.1.0-SNAPSHOT-scene-builder-components.jar`, não o executável Spring Boot.

## 4. Contratos funcionais vigentes

### Perfil e configurações

- Minha conta: `AccountProfileService`, somente dados editáveis do titular autenticado. Não aceitar ID de outro usuário nem alterar papel, vínculo acadêmico, graduação ou credenciais pelo DTO de perfil. Separar dados pessoais de senha; nunca exibir senhas em resumos. Preservar textos legados de endereço/contato até substituição explícita; usar revisão contra edições concorrentes.
- Configurações da Academia: cadastro institucional único por instalação, `AcademySettingsService`, `MANAGE_ACADEMY_SETTINGS` (ADMIN/DEVELOPER). Dados e logotipo são salvos juntos com revisão; prévia não equivale à persistência. Fuso acadêmico somente leitura nesta página. Não acrescentar multiacademia, CEP externo ou dispositivos por semelhança com protótipos.

### Aulas, frequência e automação

Referências: `docs/phase4-2-sessions-and-attendance.md`, `docs/phase4-3-biometric-attendance.md`, `docs/phase4-4-automation-and-terminal.md`. A fase 4.4 substitui as antigas restrições de início manual, coleta apenas em IN_PROGRESS e parada automática por navegação.

- `TrainingSession` é independente dos horários recorrentes. A geração permanece explícita; alterações na programação não reescrevem aulas/frequências existentes. Preservar `academic_calendar_epoch` e eventos de ativação, sem inventar histórico.
- Usar `AcademicOperations` e bloqueio acadêmico em novas escritas; manter unicidade aluno/aula, revisões e auditoria na mesma transação. Sem registro não equivale automaticamente a ausência.
- `ClassAttendanceService` não depende de SDK, leitor ou JavaFX. MANUAL é o fluxo administrativo; BIOMETRIC exige evidência interna de uso único do monitor, com validação/persistência compartilhadas. Não chamar `recordManual` para biometria nem duplicar regras acadêmicas nos controllers.
- A automação inicia e encerra sessões concretas existentes conforme seus horários e condições de segurança. Não iniciar/encerrar retroativamente após indisponibilidade. Coleta de início menos 15 minutos até início mais duração multiplicada pelo percentual preservado para a janela; usar instante devolvido pela tarefa nativa, sem deslocá-lo por polling, consulta ou persistência.
- Presença biométrica exige matrícula vigente no instante efetivo da identificação; revalidar esse mesmo instante na atribuição de pendências. Matrícula durante a aula permite presença dentro da coleta e lançamento manual autorizado enquanto a aula estiver em andamento, inclusive após a coleta. Preservar aluno/turma ativos, precedência do início mais recente, candidatas persistidas e decisão autorizada de empates sem nova digital. Releituras não duplicam frequência/eventos; ausência existente exige correção administrativa. Não criar matrícula ou autorizar exceção pela leitura.
- Falta automática considera somente alunos ativos com matrícula vigente no início programado da aula. A lista operacional inclui também matrículas vigentes durante a aula; esses alunos não recebem falta automática nem impedem o encerramento apenas por estarem sem frequência. Após o fechamento inclusivo da coleta e o processamento das identificações tempestivas, apurar faltas obrigatórias indefinidas somente com cobertura operacional positiva integral, preservando presenças e permitindo correção manual autorizada e justificada enquanto a aula estiver em andamento. No término previsto, encerrar quando as frequências obrigatórias estiverem definidas. Digital desconhecida, timeout normal e rejeições acadêmicas não invalidam a operação quando o ciclo nativo e as consultas positivas forem válidos; ambiguidade reconhecida continua pendente. Uma coleta já apurada é registrada atomicamente; interrupção isolada do leitor ou lacuna do agendador inteiramente posterior não invalida essa apuração, sem dispensar as demais verificações de integridade. Turma inativa e identificações pendentes impedem o encerramento e são reavaliadas; reinício tardio, lacuna do agendador que alcance coleta ainda não apurada, inconsistência temporal ou falha de operação acadêmica exigem conferência manual. Nenhum aluno elegível confirmado permite encerrar sem fabricar faltas; erros de composição não equivalem a lista vazia. Ausência de erros não comprova disponibilidade. Preservar frequência, origem, justificativa, revisão e auditoria.
- Aulas concluídas não recebem inclusões, correções ou reabertura no escopo atual. Ações humanas exigem `MANAGE_BIOMETRICS` e `RECORD_ATTENDANCE` para monitor, sem ampliar permissões de professores. SYSTEM é capacidade interna; a conta criadora da aula é referência cadastral, com eventos SYSTEM distintos.
- Em Aulas e Frequência, abrir gestão pela coluna Gestão/Gerenciar; página contextual fora das abas visíveis, com retorno ao calendário. Criação e reposição também abrem a gestão contextual.

### Monitor e equipamento biométrico

- O serviço automático pertence à aplicação, independe de login/página e permanece ativo ao navegar ou fechar/minimizar o terminal. Logout invalida o monitor humano, descarta resultados da sessão invalidada e fecha o terminal; fechamento da aplicação solicita parada segura.
- Preservar a gestão centralizada e a exclusividade do leitor (`BiometricDeviceManager`, `BiometricAttendanceMonitor`); não criar concorrência nativa. Pausa/parada aguardam conclusão da captura e do cancelamento nativos; falha de cancelamento não autoriza liberar a reserva ou iniciar outro processo.
- Captura ociosa termina por `DETECT_TIMEOUT` (30 s no iDBio Pro). Não cancelar periodicamente para sondar: no firmware 1.6.4 isso travava a operação seguinte. Cada ciclo concluído, por identificação ou timeout, exige consulta positiva ao dispositivo.
- Preservar os fluxos de cadastro, conferência, integridade e recuperação existentes; não alterar parâmetros, apagar digitais ou regravar templates para contornar falhas sem evidência técnica e autorização aplicável.

## 5. Política única de testes e homologação

Executar verificações proporcionais ao impacto. O objetivo é evitar repetição e desperdício, não reduzir a segurança ou a qualidade dos testes.

**Agente:** criar/manter testes relevantes, reproduzir defeitos e executar testes direcionados às alterações; incluir integração/regressão quando houver impacto em persistência, segurança, concorrência ou componentes compartilhados. Agrupar alterações e testes quando possível; repetir os casos afetados por correções, não baterias aprovadas sobre código inalterado. Não enfraquecer, desabilitar ou excluir testes para obter aprovação. Informar comandos, resultados, falhas e verificações pendentes.

**Humano:** executar preferencialmente a suíte completa nos pontos de controle acordados, fornecer logs associados ao estado do código, realizar testes físicos e homologar instalação, atualização, recuperação, funcionalidade e usabilidade. O agente analisa os resultados fornecidos e evita repetir testes válidos sobre o mesmo estado do código.

- Suíte geral: `./mvnw.cmd -B verify` no Windows. Reservar para homologação, candidatas à produção e risco transversal. O agente só a executa por solicitação expressa ou necessidade técnica justificada que não possa ser atendida por testes direcionados.
- Testes automatizados usam SQLite temporário, relógio controlável quando pertinente e SDK/leitor mockados. Não acessar dados operacionais ou hardware real para validar código. Teste físico é assistido pelo humano, em ambiente isolado, preservando digitais existentes, inclusive o template de teste 900001 quando presente.
- Executar testes JavaFX opt-in em invocações separadas, somente para fluxos afetados. Não pressupor que `verify` inclui os testes opt-in. Consultar configuração e documentação para parâmetros exatos.
- Compilar e disponibilizar executável quando pertinente, usando `-DskipTests` no empacotamento após as verificações direcionadas. Preservar `target/wadahouse-0.1.0-SNAPSHOT.jar`; fechar instância anterior antes de substituir/reabrir quando necessário. Não confundir empacotamento com validação.
- Não condicionar toda entrega à cobertura integral; nenhuma versão é homologada para produção sem as verificações aplicáveis concluídas satisfatoriamente. Distinguir implementação, testes automatizados, testes físicos e homologação humana.

### Referência de regressões por domínio

Selecionar somente classes pertinentes ao impacto; confirmar nomes/flags no código e no `pom.xml`. Os testes abaixo são referências existentes, não uma bateria obrigatória universal.

| Domínio | Testes de serviço/integração | Testes JavaFX opt-in |
| --- | --- | --- |
| Perfil | `AccountProfileServiceTest` | `AccountProfileUiTest` (`-Dwadahouse.accountUiTest=true`) |
| Configurações | `AcademySettingsServiceTest` | `AcademySettingsUiTest` (`-Dwadahouse.settingsUiTest=true`) |
| Aulas/frequência | `TrainingAttendanceServiceTest` | `TrainingSessionUiTest` (`-Dwadahouse.sessionsUiTest=true`) |
| Automação/biometria | `AttendanceAutomationTest`, `BiometricAttendanceMonitorTest`, `TrainingAttendanceServiceTest`, `ControlIdBiometricReaderTest` | `BiometricMonitorUiTest` (`-Dwadahouse.monitorUiTest=true`), `StudentTerminalUiTest` (`-Dwadahouse.terminalUiTest=true`), `OperationalDashboardUiTest` (`-Dwadahouse.operationsUiTest=true`) |
| Navegação/turmas/componentes/cadastro | Selecionar testes existentes afetados | `NavigationUiTest`, `TrainingClassUiTest`, `StudentBiometricUiTest`, `AutoCompleteComboBoxUiTest`, `MaskedTextFieldUiTest` (comandos no guia da fase 4.1) |

## 6. Controle de versão, documentação e entrega

- Preservar versões estáveis por commits/tags; usar branches específicas para experimentos ou risco relevante. Integrar à principal após validação funcional conforme estratégia acordada. Commits representam entregas coerentes, não pequenas edições. Não usar comandos destrutivos que eliminem alterações do usuário. Git protege código, não substitui backup de dados.
- Atualizar README e documentação pertinente quando comportamento, configuração ou contrato mudar. Reutilizar documentos existentes; registrar decisões relevantes e divergências de protótipos. Evitar relatórios, capturas e evidências redundantes.
- Na entrega, informar sucintamente o que mudou, como utilizar quando necessário, arquivos/componentes relevantes, testes/comandos e resultados, decisões, limitações e pendências. Não declarar validação inexistente.
- Considerar a tarefa concluída quando atender ao escopo com qualidade e segurança adequadas, identificando explicitamente eventuais verificações reservadas ao humano. Não confundir conclusão técnica da tarefa com liberação de produção.
