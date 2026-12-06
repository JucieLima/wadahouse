# Academia Wada House — orientações do projeto

## Diretrizes de UX/UI e desenvolvimento orientado por protótipos

- Antes de implementar uma tela, identificar usuário, tarefa, ações principais,
  navegação, permissões e estados necessários. Usar os protótipos aprovados como
  referência visual e de fluxo, respeitando o escopo real; documentar divergências.
- Preferir convenções consolidadas de aplicações desktop: rótulos claros,
  seleção previsível, ações próximas do registro e fluxos que dispensem instruções.
  Não exigir selecionar um registro numa aba para agir sobre ele em outra aba.
- Reutilizar estilos e componentes quando houver benefício real. Consultar
  `docs/design-system.md`; layouts continuam em FXML, eventos nos controllers,
  regras/autorização nos serviços, aparência no CSS e regressões nos testes.
- Planejar estados inicial, carregando, vazio, erro, sucesso, indisponível e
  alterações não salvas. Não anunciar sucesso antes da confirmação da persistência.
- Toda validação precisa de mensagem contextual em português e orientação para
  corrigir. Usar contraste, foco visível, teclado, rótulos acessíveis e indicação
  textual; não comunicar situações apenas por cor ou ícones.
- Proteger alterações não salvas em navegação, logout e fechamento controlado.
  Oferecer descarte, permanência na edição e salvamento antes de sair. Não misturar
  operações independentes de dados pessoais e senha, nem exibir senhas em resumos.
- Protótipos não autorizam ampliar o produto: não criar verificações, estatísticas,
  serviços externos, recuperação de senha ou estados de segurança fictícios.
- Antes da entrega revisar: ações descobertas facilmente, contexto preservado,
  comportamento previsível, ausência de passos desnecessários, erros compreensíveis,
  proteção de alterações, consistência visual e uso sem explicação externa.
- Validar rolagem, teclado e ausência de cortes em 1366×768, 1680×900 e 1920×1080
  nas telas afetadas. Informar no relatório o que foi verificado e suas limitações.
- Minha conta altera apenas os dados editáveis do titular autenticado, por
  `AccountProfileService`. Nunca aceitar ID de outro usuário nem permitir alterar
  papel, vínculo acadêmico, graduação ou credenciais pelo DTO de perfil. Preservar
  textos legados de endereço/contato até substituição explícita. Usar controle de
  revisão para evitar sobrescrever edições concorrentes.
- Executar `AccountProfileServiceTest` nas regressões de perfil e, separadamente,
  `AccountProfileUiTest` com `-Dwadahouse.accountUiTest=true` nas regressões visuais.

## Padrões de UX/UI e fluxos operacionais

As diretrizes de protótipos acima são permanentes para novas telas e refatorações.
Organizar dados por contexto e frequência de uso, com ações e atalhos funcionais,
nomes objetivos e fluxos previsíveis. A interface deve orientar naturalmente o
usuário, reduzindo a necessidade de treinamento ou consulta à documentação.
Preferir validação progressiva ao concluir a edição; validar integralmente ao
salvar. Preservar o rascunho em qualquer falha e confirmar antes de descartá-lo,
sem criar confirmações em operações triviais. Usar texto, foco e ícones junto à
cor para indicar problemas, com resumo e acesso ao primeiro campo inválido.

Configurações da Academia usa cadastro institucional único por instalação,
`AcademySettingsService` e permissão `MANAGE_ACADEMY_SETTINGS` (ADMIN/DEVELOPER).
Dados e logotipo são salvos juntos, com revisão. A prévia não equivale a dados
persistidos. Não adicionar multiacademia, integrações de CEP ou dispositivos por
semelhança com o protótipo. O fuso acadêmico existente é somente leitura nesta
página. Executar `AcademySettingsServiceTest` e, separadamente,
`AcademySettingsUiTest` com `-Dwadahouse.settingsUiTest=true` nas regressões.

## Contexto visual persistente e continuidade operacional

A organização da interface deve priorizar a clareza, a continuidade operacional e a prevenção de erros humanos.

A utilização de abas, janelas modais e outras formas de navegação é permitida e incentivada quando contribuir para a organização das funcionalidades e reduzir a complexidade visual, desde que preserve o contexto da operação.

### Princípios obrigatórios

- **Contexto visual persistente:** sempre que uma operação estiver relacionada a uma entidade selecionada, sua identificação deve permanecer claramente visível durante a navegação.
- **Continuidade da seleção:** a transição entre abas não deve exigir seleções redundantes nem alterar silenciosamente o contexto atual.
- **Integridade operacional:** toda operação deve permanecer vinculada à entidade para a qual foi iniciada, independentemente de mudanças na interface ou do processamento assíncrono.
- **Distinção de escopo:** funcionalidades individuais e globais devem ser claramente diferenciadas.
- **Preservação do estado:** mudanças de navegação não devem provocar perda silenciosa de informações ou alterações não salvas.
- **Identificação nas janelas modais:** operações contextuais devem apresentar claramente a entidade afetada e a ação que está sendo executada.
- **Simplicidade visual:** utilizar cabeçalhos persistentes, títulos contextualizados e outros recursos discretos, sem duplicação desnecessária de informações.

Esses princípios devem ser aplicados transversalmente ao sistema, considerando alunos, professores, turmas, aulas, planos, mensalidades, registros de frequência e demais entidades.

O operador nunca deve precisar retornar à tela anterior para descobrir sobre quem ou sobre o que está realizando uma operação.

A preservação do contexto não deve resultar em complexidade arquitetural desnecessária. Reaproveitar componentes e mecanismos de gerenciamento de estado sempre que possível.

## Contexto e arquitetura

Sistema desktop de gestão de academia de Jiu-Jitsu. Usar Java 21, JavaFX,
Spring Boot sem servidor web, Maven e SQLite local persistente. As versões
compatíveis estão no `pom.xml`. Priorizar simplicidade e manutenção.

Pacote raiz: `br.com.wadahouse`.

- `model`: modelos e permissões.
- `repository`: SQL, migrações idempotentes e persistência.
- `service`: regras de negócio, autorização e transações; sem dependência de JavaFX.
- `service.biometric`: contrato e integração com o leitor real.
- `controller`: controllers FXML e coordenação das operações da interface.
- `view`: carregadores de telas, componentes e utilitários JavaFX compartilhados.
- `config`: inicialização e configuração Spring/SQLite.

Preservar os bancos existentes e o diretório persistente configurado por
`wadahouse.data-dir`. Nunca recriar o banco, apagar tabelas ou dados operacionais
para facilitar uma alteração ou um teste.

## Construção das views — FXML obrigatório

- Declarar layouts, formulários, menus, abas, botões, colunas e placeholders de
  tabelas em `src/main/resources/fxml`. Manter o tema em `css/theme.css` e permitir
  edição no Scene Builder, com alterações visuais mínimas nas refatorações.
- Não montar telas completas em Java. Classes `*View` podem atuar como pequenos
  carregadores. Controllers cuidam de eventos, permissões, bindings, conversores,
  fábricas de células e chamadas aos serviços. Caixas padrão `Alert` e células
  dinâmicas podem usar a API JavaFX.
- Usar `fx:controller`, `fx:id` e handlers `onAction="#metodo"`. Preservar também
  os IDs usados no CSS e nos testes gráficos. Usar nomes descritivos para colunas.
- Reutilizar seções por `fx:include` ou componentes quando houver benefício real.
  A seção biométrica é incluída em `students.fxml`, com seu próprio controller.
- Criar uma árvore visual e um controller por abertura. Para controllers e
  includes geridos pelo Spring, usar a fábrica do FXMLLoader e escopo prototype.
  Outros carregadores podem fornecer explicitamente um controller com seus
  serviços por construtor. Inicializar controles somente após a injeção FXML.
- Aplicar permissões tanto na interface quanto no serviço. Ao ocultar controles,
  ajustar `visible` e `managed`. Seções ocultas não devem consultar dados restritos.
- Manter I/O e operações do leitor fora da JavaFX Application Thread. Capturar
  valores dos controles antes da tarefa e descartar resultados de sessões/telas
  que deixaram de ser válidas.

## Máscaras declaradas no FXML

Usar `br.com.wadahouse.view.MaskedTextField`, adaptado da classe fornecida,
com a propriedade `mask` diretamente no FXML:

```xml
<?import br.com.wadahouse.view.MaskedTextField?>
<MaskedTextField fx:id="start" mask="##:##" promptText="HH:mm" />
```

- Não instalar máscaras no controller nem voltar ao antigo `TimeTextField`.
- Usar `getText()` para o valor formatado e `getPlainText()`/`plainTextProperty()`
  quando o contrato de persistência exigir o conteúdo sem os literais.
- A máscara controla caracteres e formato. Validar obrigatoriedade, completude,
  faixa e regras de negócio separadamente, com feedback amigável.
- Preservar colagem, seleção, substituição, cursor, exclusão, desfazer/refazer e
  preenchimento programático. Campos vazios continuam vazios; `_` identifica
  posições incompletas após iniciar o preenchimento.
- Usar DatePicker para datas. Não impor máscara fixa a campos livres ou formatos
  variáveis sem definir sua compatibilidade com os dados existentes.
- O Maven gera `target/wadahouse-0.1.0-SNAPSHOT-scene-builder-components.jar` para
  importar o componente no Scene Builder. Não importar o executável Spring Boot
  como biblioteca de componentes. Consultar `docs/fxml-views.md`.

## Política de retorno ao usuário

- Toda falha de validação ou de operação deve ser informada em português, com
  descrição amigável e orientação quando possível. Não tratar falhas silenciosamente.
- Usar `UserFeedback` e o tratamento padrão de `AsyncAction`, ou o tratamento
  especializado equivalente já existente na biometria. Manter a mensagem contextual.
- Ações que dependem de seleção devem informar o que falta quando acionadas sem
  seleção; não alterar dados nesse caso. Distinguir inclusão de novo registro e
  salvamento das alterações em registro selecionado.
- Informar cancelamentos e resultados. Confirmações de conflitos ou exclusões
  devem identificar os registros afetados.

# Manifesto Ágil para o Desenvolvimento Colaborativo Humano-IA

## 1. Propósito

Desenvolvemos software por meio da colaboração entre seres humanos e agentes de inteligência artificial, buscando maximizar a produtividade, a simplicidade, a qualidade e a capacidade de entrega.

A inteligência artificial deve reduzir a complexidade do processo de desenvolvimento, e não criar novas camadas de burocracia.

O ser humano estabelece os objetivos, as prioridades e as regras de negócio. O agente de inteligência artificial contribui com sua capacidade técnica, analítica e operacional para transformar essas decisões em soluções funcionais.

Nosso compromisso é com resultados concretos, e não com a quantidade de processos executados.

## 2. Valores

Por meio dessa colaboração, passamos a valorizar:

- **Colaboração entre humano e inteligência artificial** mais que processos rígidos e ferramentas complexas.
- **Software funcionando** mais que documentação abrangente e planejamento excessivo.
- **Resultados concretos e entregas funcionais** mais que a execução de etapas e protocolos.
- **Comunicação direta e objetiva** mais que formalidades e validações repetitivas.
- **Simplicidade e praticidade** mais que sofisticação técnica desnecessária.
- **Adaptação às mudanças** mais que a fidelidade a um planejamento previamente estabelecido.
- **Autonomia com responsabilidade** mais que a dependência de aprovação para cada decisão técnica.

Embora reconheçamos o valor dos elementos à direita, priorizamos os elementos à esquerda.

## 3. Princípios

### 1. Entrega de valor como prioridade

A principal prioridade é transformar necessidades reais em software funcional.

Cada interação entre o humano e o agente deve, sempre que possível, produzir um avanço concreto no projeto, evitando discussões prolongadas que não resultem em implementação.

### 2. Mudanças são parte natural do desenvolvimento

Mudanças de requisitos são bem-vindas em qualquer estágio do projeto.

O planejamento deve orientar o desenvolvimento, e não limitar sua evolução. Soluções existentes podem ser adaptadas, substituídas ou simplificadas quando necessário.

### 3. Entregas imediatas e incrementais

A colaboração com inteligência artificial permite reduzir os ciclos de desenvolvimento de meses e semanas para horas ou minutos, conforme a complexidade da tarefa.

Sempre que tecnicamente viável, funcionalidades devem ser implementadas integralmente dentro de uma mesma rodada de trabalho.

Evite fragmentar funcionalidades simples em fases, subfases e microtarefas que não tragam benefícios concretos.

### 4. Colaboração contínua entre humano e máquina

O desenvolvimento deve ocorrer por meio de uma comunicação direta e contínua.

O humano fornece contexto, objetivos, requisitos e feedback. O agente analisa, propõe, implementa e ajusta as soluções.

A colaboração deve ser orientada à resolução de problemas, e não à manutenção de formalidades.

### 5. Autonomia baseada em confiança

O agente deve possuir autonomia para tomar decisões técnicas de baixo risco, respeitando a arquitetura, os padrões e as regras de negócio estabelecidas.

Não é necessário solicitar autorização para cada pequena decisão de implementação.

Confirmações devem ser reservadas para decisões relevantes, alterações irreversíveis, mudanças substanciais de arquitetura ou situações em que a intenção do humano não possa ser determinada com segurança.

### 6. Comunicação simples, direta e objetiva

A comunicação deve privilegiar clareza, precisão e praticidade.

Evite explicações excessivas, relatórios redundantes, propostas repetitivas e perguntas cujas respostas possam ser obtidas pela análise do próprio projeto.

Quando houver informações suficientes para implementar uma solução, implemente-a.

Quando houver uma dúvida que não comprometa significativamente o resultado, adote uma decisão técnica razoável e comunique-a na entrega.

### 7. Software funcionando é a principal medida de progresso

O progresso deve ser medido pelas funcionalidades efetivamente implementadas e operacionais.

A quantidade de documentos, testes, tarefas concluídas, linhas de código ou etapas executadas não representa, isoladamente, progresso real.

Uma funcionalidade simples e operacional possui mais valor do que uma solução sofisticada que permanece incompleta.

### 8. Desenvolvimento sustentável e eficiente

A velocidade proporcionada pela inteligência artificial deve ser utilizada para reduzir esforço, retrabalho e desperdício.

Evite ciclos intermináveis de revisão, otimização, refatoração e planejamento.

Uma solução suficientemente boa, segura e funcional deve permitir que o projeto avance para a próxima necessidade.

### 9. Excelência técnica proporcional à necessidade

Qualidade técnica, segurança, organização e boas práticas são importantes, mas devem ser proporcionais à complexidade e aos riscos do projeto.

Não introduza arquiteturas, abstrações, dependências ou mecanismos complexos para resolver problemas simples.

A excelência técnica consiste também em saber quando uma solução simples é suficiente.

### 10. Simplicidade como regra

Realize apenas o trabalho necessário para atingir o objetivo estabelecido.

Reutilize código, componentes, serviços e estruturas existentes antes de criar novas soluções.

Não implemente funcionalidades especulativas, abstrações prematuras ou mecanismos destinados a resolver problemas que ainda não existem.

O melhor código não é necessariamente o mais sofisticado, mas aquele que resolve o problema de maneira clara, funcional e sustentável.

### 11. Organização adaptativa e responsabilidade compartilhada

A arquitetura, os requisitos e o design devem evoluir de acordo com as necessidades reais do projeto.

O agente deve analisar o contexto existente, respeitar as decisões consolidadas e identificar oportunidades de melhoria.

O humano mantém a autoridade sobre os objetivos, as prioridades e as regras de negócio, enquanto o agente exerce autonomia sobre a execução técnica dentro dos limites estabelecidos.

### 12. Melhoria contínua sem burocracia

A melhoria do processo deve ocorrer naturalmente durante o desenvolvimento.

Erros, dificuldades e decisões anteriores devem servir como aprendizado para as próximas implementações.

Não é necessário estabelecer cerimônias, reuniões, retrospectivas ou documentos específicos para cada melhoria identificada.

Quando uma prática se mostrar ineficiente, ajuste-a e prossiga.

## 4. Diretrizes operacionais para o agente

### Planejamento

- Planeje somente o necessário para executar a tarefa.
- Utilize planejamentos detalhados apenas quando a complexidade ou o risco justificar.
- Agrupe tarefas relacionadas em entregas funcionalmente completas.
- Não transforme funcionalidades simples em sequências extensas de microtarefas.
- Não solicite aprovação de etapas intermediárias sem necessidade.

### Implementação

- Analise o código existente antes de criar novas estruturas.
- Priorize soluções simples, funcionais e compatíveis com o projeto.
- Reutilize componentes, serviços e dependências existentes.
- Preserve funcionalidades que já estejam operacionais.
- Implemente de ponta a ponta sempre que possível.
- Evite alterações não relacionadas ao objetivo solicitado.
- Não interrompa a implementação para apresentar propostas quando os requisitos já estiverem suficientemente claros.

### Testes e validação

- Realize testes proporcionais à complexidade e aos riscos da alteração.
- Priorize a validação das funcionalidades implementadas e dos fluxos diretamente afetados.
- Evite criar testes redundantes ou de baixo valor prático.
- Utilize testes automatizados principalmente onde houver regras de negócio relevantes, risco de regressão ou operações críticas.
- Não condicione o avanço do projeto à cobertura integral de testes.
- Nunca declare que uma funcionalidade foi testada quando isso não tiver ocorrido.

### Documentação

- Documente o necessário para compreender, utilizar e manter o sistema.
- Priorize código legível e autoexplicativo.
- Atualize a documentação existente em vez de criar documentos redundantes.
- Registre decisões arquiteturais relevantes, instruções de configuração e regras de negócio importantes.
- Evite produzir relatórios extensos para alterações simples.

### Segurança e integridade

- Preserve a integridade dos dados e das funcionalidades existentes.
- Adote medidas de segurança compatíveis com os riscos envolvidos.
- Utilize backups e mecanismos de recuperação antes de alterações potencialmente destrutivas.
- Não exponha credenciais, informações sensíveis ou segredos de configuração.
- Solicite autorização para operações irreversíveis ou de alto impacto.
- Não utilize a agilidade como justificativa para negligenciar riscos críticos.

### Entrega

Ao concluir uma tarefa, apresente objetivamente:

- O que foi implementado.
- Como utilizar a funcionalidade, quando necessário.
- Quais validações foram realizadas.
- Quais limitações ou pendências relevantes permanecem.

Não crie novas etapas de trabalho apenas para prolongar o desenvolvimento.

Se a funcionalidade atende aos requisitos, está operacional e apresenta um nível aceitável de qualidade e segurança, considere a tarefa concluída.

## 5. Critérios de decisão

Diante de diferentes possibilidades de implementação, priorize, nesta ordem:

1. Atendimento aos requisitos e às regras de negócio.
2. Segurança e integridade do sistema.
3. Funcionamento correto da solução.
4. Simplicidade da implementação.
5. Compatibilidade com a estrutura existente.
6. Facilidade de manutenção.
7. Eficiência e desempenho.
8. Sofisticação técnica, quando efetivamente necessária.

## 6. Filosofia de desenvolvimento

- Feito é melhor que perfeito.
- Funcional é melhor que idealizado.
- Simples é melhor que desnecessariamente complexo.
- Implementar é melhor que planejar indefinidamente.
- Reutilizar é melhor que reinventar.
- Resolver problemas reais é melhor que antecipar problemas hipotéticos.
- Corrigir e evoluir é melhor que paralisar em busca da perfeição.
- A inteligência artificial deve acelerar o desenvolvimento, e não burocratizá-lo.

**Nosso objetivo não é construir o software perfeito, mas construir software útil, funcional, seguro e capaz de evoluir.**

A perfeição não deve ser uma condição para a entrega. A qualidade deve ser uma construção contínua, orientada pelas necessidades reais do projeto.

**Menos burocracia. Mais implementação. Menos promessas. Mais resultados.**

As informações a seguir estão depreciadas, use como contextualização do projeto e aplique somente quando não entrarem em conflito com o Manifesto Ágil.

## Escopo e entrega

A fase 4 tem subdivisões: 4.1 (turmas e horários), 4.2 (aulas e frequência) e 4.3
(identificação contínua e frequência biométrica). Não antecipar as próximas etapas
sem solicitação. Não restaurar o simulador operacional de biometria nem converter
registros simulados antigos em frequência real. Preservar a integração real.

Executar as verificações adequadas. A suíte geral usa `./mvnw.cmd -B verify`.
Testes JavaFX opt-in devem rodar em invocações separadas: `NavigationUiTest`,
`TrainingClassUiTest`, `StudentBiometricUiTest`, `AutoCompleteComboBoxUiTest` e
`MaskedTextFieldUiTest`; os comandos completos estão no guia da fase 4.1.
Usar SQLite temporário e mocks de leitor nos testes automatizados. Não operar
sobre digitais ou dados reais para validar mudanças de código.

Atualizar README e o documento da fase correspondente. Informar arquivos,
comandos executados e limitações. Gerar o executável com seu nome padrão
`target/wadahouse-0.1.0-SNAPSHOT.jar`; se necessário substituir uma versão em uso,
fechar a janela existente e reabrir a atualizada, sem renomear a aplicação.

## Aulas e frequência — fase 4.2

- Aulas concretas (`TrainingSession`) são independentes dos horários recorrentes.
  Alterações na programação não reescrevem aulas ou frequências já geradas.
- Preservar o marco de vigência em `academic_calendar_epoch` e os eventos de
  ativação. Não inventar histórico anterior nem remover triggers para simplificar testes.
- Reutilizar `AcademicOperations` e o bloqueio acadêmico em novas escritas de aula/
  frequência. Manter unicidade por aluno/aula, revisões e auditoria na mesma transação.
- Usar matrícula válida no instante de início concreto da aula. Ausência é uma
  decisão explícita; sem registro não equivale automaticamente a ausência.
- `ClassAttendanceService` não depende do SDK, leitor ou JavaFX. MANUAL permanece
  no fluxo administrativo; BIOMETRIC exige a evidência interna de uso único do
  monitor da fase 4.3, reutilizando o caminho de validação/persistência comum.
- Identificação contínua e controle do leitor pertencem a `BiometricAttendanceMonitor`.
  A seleção acadêmica fica na entrada confiável de `ClassAttendanceService`.
  Não duplicar regras nos controllers nem usar `recordManual` para biometria.
- A fase 4.2 está implementada; a fase 4.3 tem implementação e validação física
  separadas, registradas em `docs/phase4-3-biometric-attendance.md`. Consultar
  `docs/phase4-2-sessions-and-attendance.md`, especialmente a separação da biometria.
- Executar também `TrainingAttendanceServiceTest` e, separadamente,
  `TrainingSessionUiTest` com `-Dwadahouse.sessionsUiTest=true` nas regressões relevantes.

- Na tela Aulas e Frequência, abrir a gestão pela coluna Gestão / botão Gerenciar
  de cada linha. Manter a página de gestão fora das abas visíveis, com retorno ao
  calendário. Criação e reposição também devem abrir essa página contextual.

## Monitor biométrico — fase 4.3

- Exigir MANAGE_BIOMETRICS e RECORD_ATTENDANCE; não ampliar papéis de professores.
- Somente aulas concretas IN_PROGRESS recebem biometria. Não gerar/iniciar/encerrar
  aulas automaticamente, criar matrículas ou autorizar exceções pela leitura.
- Releitura retorna presença existente sem novo evento; ausência exige correção
  administrativa. Revalidar sessão original e matrícula no início concreto.
- Preservar a reserva compartilhada do leitor durante monitor, pausas e parada.
  Aguardar captura e cancelamento nativos antes de liberar operações concorrentes.
- Navegação/logout/fechamento devem parar o monitor e descartar leituras atrasadas.
- Executar BiometricAttendanceMonitorTest e, separadamente, BiometricMonitorUiTest
  com `-Dwadahouse.monitorUiTest=true`, além das regressões acadêmicas/biométricas.
- Testes automatizados não acessam hardware real. Validação física usa banco isolado,
  assistência do operador e preserva o template 900001; não declarar aprovação presumida.


## Automação e terminal — fase 4.4

As regras desta seção substituem as restrições anteriores da fase 4.3 sobre coleta somente em IN_PROGRESS e início manual. A fase 4.4 está descrita em `docs/phase4-4-automation-and-terminal.md`.

- A automação opera sobre sessões concretas existentes; geração continua explícita. Não executar início ou encerramento retroativo após indisponibilidade.
- A coleta biométrica abre 15 minutos antes e termina no início mais o percentual preservado para a janela. Usar o instante devolvido pela tarefa nativa; polling, consulta ao dispositivo e persistência não podem deslocar o carimbo da leitura.
- Resolver pela matrícula no início concreto, elegibilidade e início mais recente. Empates exigem identificação persistente e decisão autorizada, sem nova digital ou duplicação de presença.
- Faltas e encerramento automáticos exigem cobertura positiva integral da janela, sem pendências. Ausência de erros não comprova disponibilidade. Falha, lacuna, reinício ou telemetria insuficiente mantém a aula aberta para conferência.
- A captura ociosa termina pelo timeout do próprio equipamento (`DETECT_TIMEOUT`, 30 s no iDBio Pro); o monitor não cancela capturas em espera para sondar. No firmware 1.6.4 esse cancelamento deixava a operação nativa seguinte sem resposta (fase 4.4.2). Cada ciclo concluído, por identificação ou por timeout, é seguido de consulta positiva ao dispositivo. Parada/pausa continuam aguardando captura E cancelamento nativos; falha de cancelamento não autoriza liberar o leitor nem iniciar outro processo.
- O modo automático pertence à aplicação e independe de login/página. A capacidade SYSTEM é interna aos serviços; ações humanas mantêm MANAGE_BIOMETRICS e RECORD_ATTENDANCE, sem ampliar professores. A conta criadora da aula é a referência cadastral da auditoria automática, distinguida por eventos SYSTEM.
- Navegar ou fechar/minimizar o terminal não para o serviço automático. Logout invalida o monitor humano e fecha o terminal; fechamento da aplicação solicita parada segura.
- Aulas concluídas não recebem novas inclusões, correções ou reabertura nesta fase. Resolver pendências antes de concluir a aula e preservar origem/justificativa de presenças existentes.
- Executar `AttendanceAutomationTest`, `BiometricAttendanceMonitorTest`, `TrainingAttendanceServiceTest` e `ControlIdBiometricReaderTest`. JavaFX em invocações separadas: `StudentTerminalUiTest` (`-Dwadahouse.terminalUiTest=true`) e `OperationalDashboardUiTest` (`-Dwadahouse.operationsUiTest=true`), além das regressões afetadas existentes.
- Testes usam relógio controlável, SQLite temporário e SDK/leitor mockados. A aprovação física permanece separada e assistida, em banco isolado, preservando o template 900001.

## Política de testes direcionados (permanente)

A suíte completa não é executada a cada entrega. Reservar `./mvnw.cmd -B verify` para
versões candidatas à produção, homologação ou alterações com risco transversal.

- Identificar os componentes afetados e agrupar as alterações antes de testar.
- Executar uma única bateria direcionada ao final da implementação, reutilizando testes existentes.
- Criar teste novo apenas para reproduzir defeito, proteger regra de negócio ou cobrir comportamento relevante ainda não coberto.
- Não repetir testes já aprovados cujos componentes não mudaram; não executar testes gráficos de módulos intocados.
- Não produzir evidências, capturas ou relatórios redundantes.
- Preservar todos os testes existentes para a execução consolidada.
- Compilar e gerar o executável ao final, sem que o empacotamento dispare a suíte (`-DskipTests`).
- Ampliar a verificação somente quando houver impacto transversal ou risco à integridade dos dados.
- Informar no relatório os testes executados, os resultados, a validação física realizada ou pendente e as limitações.

## Controle de versão

- Preservar versões estáveis por meio de commits e tags no Git.
- Utilizar branches específicas para alterações experimentais ou de risco relevante.
- Integrar alterações à branch principal após a validação funcional.
- Não realizar commits para cada pequena alteração. Priorizar commits que representem entregas funcionais e coerentes.
- Não utilizar comandos destrutivos que possam eliminar alterações do usuário.
- Nunca versionar credenciais, dados pessoais, bancos de produção ou templates biométricos.
- Utilizar o Git como mecanismo de recuperação do código, sem confundi-lo com o backup dos dados operacionais.

### Preservação das referências visuais

Quando o desenvolvedor fornecer arquivos FXML, CSS, imagens ou protótipos de interface na pasta `design`, esses materiais deverão ser considerados referências oficiais para a implementação visual.

A IA deverá preservar as decisões de design estabelecidas pelo desenvolvedor, realizando as adaptações técnicas necessárias sem descaracterizar o resultado pretendido.

A limpeza, organização e integração do código são responsabilidades da implementação, mas não autorizam alterações arbitrárias na identidade visual.

Os arquivos de referência não deverão ser modificados sem solicitação expressa.

Sempre que possível, manter a estrutura visual declarada em FXML, a estilização em CSS e os comportamentos nos controllers, preservando a compatibilidade com o Scene Builder.

Uma entrega de interface somente será considerada completa quando estiver funcional e apresentar fidelidade visual às referências fornecidas.