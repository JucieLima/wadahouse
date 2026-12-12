# WadaHouse — Roadmap 0.9.3

**Base:** WadaHouse 0.9.2 · **Planejamento:** 10/12/2026
**Objetivo:** consolidar a operação acadêmica, a confiabilidade da distribuição Windows e a proteção dos dados, incorporar os requisitos de graduação levantados na academia e preparar a primeira entrega de produção.

Este documento é um planejamento temporário da versão. As diretrizes permanentes de desenvolvimento, segurança, arquitetura, UX/UI e testes estão no `AGENTS.md`. As regras de negócio explicitamente revisadas neste roadmap constituem requisitos para implementação, não descrição de funcionalidades já entregues. Atualizar os contratos vigentes e a documentação correspondente após implementação e validação.

## 1. Referência e situação inicial

A versão 0.9.2 deve permanecer preservada como referência, inclusive os checkpoints de homologação em máquinas virtuais. A demonstração na academia foi realizada e originou novas demandas.

| Componente | Situação antes da 0.9.3 |
| --- | --- |
| Geração de aulas regulares, início automático e coleta antecipada | Verificados na VM em 10/12/2026 |
| Identificação biométrica e prevenção de duplicidade | Verificadas no mesmo ensaio |
| Atribuição automática de faltas | Aprovada pelo desenvolvedor em teste anterior (06/12/2026) |
| Aulas extraordinárias | Ciclo automático verificado anteriormente |
| Proteção contra interrupção operacional | Comportamento protetivo observado após sincronização do relógio; causa técnica exata não auditada |
| Encerramento automático de aula regular | Falha reproduzida: aula das 09h40–09h50 de 10/12 continuava em andamento às 10h22, inclusive após atualização da interface |
| Matrícula durante aula em andamento | Regra vigente impede a presença; alteração de requisito necessária |
| Backup, recuperação, instalação e integridade | Funcionalidades implementadas na 0.9.2, com verificações e correções remanescentes detalhadas abaixo |
| Faixas infantis e graus | Novos requisitos levantados na demonstração |

A causa raiz do não encerramento ainda não foi identificada. A recusa de presença de aluno matriculado após o início explica um comportamento observado, mas não comprova a causa de todas as falhas da demonstração. Não atribuir defeitos ao Windows, VirtualBox, SDK ou hardware sem evidência.

## 2. Organização das entregas

| Etapa | Escopo | Prioridade | Suíte geral pelo humano |
| --- | --- | --- | --- |
| 1 | Automação acadêmica e frequência | Crítica | Sim |
| 2 | Instalação, SDK e diagnóstico | Alta | Sob demanda |
| 3 | Backup, recuperação e integridade biométrica | Alta | Sim |
| 4 | Gestão de faixas, graus e promoções | Alta | Sim |
| 5 | Interface e experiência do usuário | Normal | Sob demanda |
| 6 | Homologação integrada e distribuição | Obrigatória | Sim, sobre a candidata final |

As etapas agrupam entregas funcionalmente coerentes. Não representam seis versões distintas nem exigem seis instaladores. Ajustar a ordem se uma dependência técnica justificar, sem ampliar o escopo. Usar uma branch de desenvolvimento da 0.9.3 (sugestão: `codex/windows-0.9.3`, confirmar disponibilidade no Git), com commits por entrega e integração à principal após validação. Preservar alterações do usuário e referências anteriores.

## 3. Etapa 1 — Automação acadêmica e frequência

**Status:** implementação inicial homologada parcialmente; refinamento da apuração e cobertura implementado; 175 cenários de serviço e dois testes gráficos aprovados; suíte geral e nova homologação física pendentes · **Prioridade:** crítica.

### Investigação e implementação

- [x] Reproduzir e identificar a causa do não encerramento automático das aulas regulares. Usar, quando disponíveis, logs, eventos e estado preservado da aula de 10/12; não modificar o banco operacional para investigar.
- [x] Comparar os fluxos de geração, início, coleta e encerramento de aulas regulares, extraordinárias e reposições. Verificar estado persistido, relógio, janela de coleta, cobertura operacional, pendências, agendador e filtros por tipo de aula.
- [x] Corrigir a causa comprovada, preservando os mecanismos de automação já homologados. Não refatorar todo o subsistema sem necessidade demonstrada.
- [x] Alterar a elegibilidade para presença de alunos matriculados durante a aula, conforme a regra abaixo.
- [x] Permitir identificação e registro biométrico dos recém-matriculados dentro da janela de coleta, sem duplicidades nem registros retroativos.
- [x] Atualizar a composição da lista de frequência e permitir lançamento manual autorizado para aluno matriculado durante a aula, inclusive após o fechamento da coleta, enquanto a aula estiver em andamento.
- [x] Preservar a elegibilidade para falta automática baseada na matrícula válida no início da aula, respeitando as demais condições de segurança.
- [x] Permitir encerramento automático após o horário previsto quando todas as frequências obrigatórias estiverem definidas e não houver pendências ou inconsistências impeditivas, sem exigir cobertura biométrica apenas para atribuir faltas inexistentes.
- [x] Preservar a proteção contra interrupções, reinícios, falta de cobertura e pendências. Não encerrar retroativamente de forma insegura, nem confundir ausência de erros com prova de disponibilidade.
- [x] Avaliar a detecção e o registro de descontinuidades significativas do relógio; não sincronizar o relógio do Windows pela aplicação.
- [x] Exibir motivo específico de impedimento do encerramento no Painel Geral e registrar informação diagnóstica útil, sem gerar avisos repetitivos.

### Regras de negócio a implementar

Separar elegibilidade de presença da elegibilidade de falta automática. Usar o instante efetivo da identificação, a vigência da matrícula e o estado da aula. Preservar aluno/turma ativos, janela de coleta, precedência entre aulas e resolução autorizada de empates.

| Situação | Presença | Falta automática |
| --- | --- | --- |
| Matrícula vigente antes ou no início da aula | Biométrica dentro da janela; manual conforme permissões | Possível, observadas as condições existentes |
| Matrícula durante aula em andamento, com coleta aberta | Biométrica após efetivação da matrícula; manual autorizada | Não |
| Matrícula durante aula em andamento, após a coleta | Manual autorizada e auditada | Não |
| Matrícula após o encerramento | Não incluir nesta aula | Não |

A coleta antecipada permanece disponível a partir de 15 minutos antes do início até o limite calculado pelo percentual preservado da duração da aula (padrão 50%). Não criar matrícula pela leitura. Não reabrir ou modificar aulas encerradas no escopo desta versão. Alunos matriculados durante a aula que não participarem não devem receber faltas automáticas nem bloquear o encerramento somente por não possuírem frequência.

**Apuração e encerramento (revisão de 12/12):** após o fechamento inclusivo da coleta e o processamento das identificações tempestivas, atribuir faltas obrigatórias indefinidas somente com cobertura positiva integral. Preservar presenças e excluir da falta automática matrículas posteriores ao início. Permitir correção manual autorizada e justificada enquanto em andamento. No término programado, concluir com frequências obrigatórias definidas e sem impedimentos de integridade. Coleta já apurada não é invalidada por indisponibilidade isolada do leitor ou lacuna do agendador inteiramente posterior. Preservar proteção contra interrupções durante a coleta, relógio inconsistente, ambiguidades e falhas acadêmicas. Digital desconhecida, timeout normal e resultados acadêmicos negativos não invalidam cobertura de ciclos nativos concluídos com consultas positivas. Não usar ausência de erros como comprovação nem mascarar falhas de composição como lista vazia.

### Referências e testes

Consultar `docs/phase4-4-automation-and-terminal.md`, `docs/phase4-2-sessions-and-attendance.md` e os componentes existentes, especialmente `SessionAutomationService`, `AttendanceAutomationScheduler`, `OperationalAvailability`, `CollectionWindow`, `AttendanceAutomationRepository`, `TrainingSessionRepository` e `ClassAttendanceService`. Confirmar nomes e contratos no código.

**Agente:** reproduzir o defeito com teste automatizado quando viável; executar `AttendanceAutomationTest` e `TrainingAttendanceServiceTest` nas regras afetadas e regressões pertinentes de biometria/JavaFX conforme `AGENTS.md`. Usar relógio controlável e SQLite isolado. Cobrir encerramento por tipo de aula, frequência completa, falta com cobertura válida, falta com interrupção, pendência, matrícula antes/durante/depois, limites temporais, ausência de duplicidade e preservação histórica.

**Humano:** executar a suíte geral no checkpoint da etapa e validar fisicamente início, presença do recém-matriculado, encerramento regular e comparação com aula extraordinária. A atribuição de faltas já foi verificada anteriormente; repetir fisicamente apenas se a alteração justificar e houver condições. Não exigir terceiro aluno ou digital adicional para homologar cenários que podem ser exercitados por testes automatizados isolados.

**Aceitação:** causa do defeito explicada com evidências e correção validada; ciclo acadêmico regular, extraordinário e de reposição consistente; nova elegibilidade operacional; proteção contra faltas indevidas preservada. Registrar separadamente resultados automatizados e homologação física.

Implementação: veto de cobertura incondicional e aviso de revisão que impedia reavaliação reproduzidos nos três tipos de aula e corrigidos. Logs da VM recebidos e correlacionados após a entrega: duas presenças antecipadas, mesmo processo no período, retrocesso temporal anterior e lacuna de 122,320 s entre capturas dentro da coleta. Corroboram a investigação, mas o log 0.9.2 não contém o motivo persistido do veto à sessão; não se presume causa de Windows/SDK/hardware. Resultados e roteiro único em `phase4-4-automation-and-terminal.md`, seção 0.9.3/Etapa 1. Nenhum instalador novo; Etapa 2 não iniciada.

### Refinamento de 12/12/2026

- [x] Registrar homologação humana do fechamento regular (10/12, três presenças e uma falta) e da matrícula/presença durante aula extraordinária (12/12).
- [x] Separar apuração no fechamento da coleta e conclusão no término; preservar correção justificada durante a aula e registrar consolidação atomicamente.
- [x] Separar orçamento nativo das verificações positivas; aguardar capturas tempestivas; preservar timeout, digital desconhecida e rejeição acadêmica como resultados operacionais normais.
- [x] Reavaliar impedimentos resolvíveis e considerar o impacto efetivo de interrupção posterior à apuração.
- [x] Concluir testes direcionados: 175 cenários de serviço/integração e dois testes gráficos aprovados.
- [x] Gerar JAR desta revisão com `-DskipTests`; hash e procedimento da cópia habitual registrados no contrato da fase 4.4.
- [ ] Homologar fisicamente o refinamento e executar a suíte geral humana. Correlacionar os logs solicitados de 12/12 quando disponíveis; não presumir a causa específica de `MISSING_COVERAGE`.


## 4. Etapa 2 — Instalação, SDK e diagnóstico operacional

**Status:** pendente · **Prioridade:** alta.

- [ ] Investigar e corrigir o reinício seguro da aplicação, preservando exclusividade da instalação, fechamento normal e persistência.
- [ ] Corrigir a instalação gráfica do SDK.
- [ ] Validar a seleção e instalação por pasta ou ZIP oficial, com as verificações de integridade e arquitetura existentes.
- [ ] Verificar preservação do SDK durante atualização da aplicação.
- [ ] Evitar tentativas repetitivas de conexão se o SDK estiver ausente, inválido ou incompatível; recuperar a operação após configuração válida, conforme o fluxo existente.
- [ ] Distinguir problemas de SDK, arquitetura, driver, porta COM e disponibilidade do leitor quando existirem evidências para o diagnóstico; não presumir causas.
- [ ] Melhorar mensagens e relatórios de diagnóstico, sem expor templates, chaves ou senhas.
- [ ] Confirmar que a gestão administrativa continua disponível sem o leitor biométrico.
- [ ] Avaliar a inclusão de estado de sincronização/alterações do relógio Windows no diagnóstico operacional, aproveitando a Etapa 1. Quando não verificável, informar isso; não alterar o relógio automaticamente.
- [ ] Preservar e revisar scripts PowerShell existentes de instalação e diagnóstico para contingência.

SDK, driver e BioUSB permanecem fora do instalador enquanto não houver autorização de redistribuição. Não presumir obrigatoriedade do BioUSB. Preservar runtime privado, permissões restritas e elevação somente para operações autorizadas que a exijam. Não enfraquecer verificações de segurança para facilitar instalação.

**Agente:** testar bootstrap, configuração, reinício, estados de indisponibilidade, validação de SDK e regressões afetadas; usar mocks quando aplicável. **Humano:** testar instalação/configuração/reinício na VM com SDK legítimo e leitor quando necessário. Suíte geral sob demanda por impacto transversal.

**Aceitação:** instalação e configuração previsíveis no Windows, diagnóstico útil, reinício seguro e operação administrativa independente de biometria; não introduzir regressão na instalação existente.

## 5. Etapa 3 — Backup, recuperação e integridade biométrica

**Status:** pendente · **Prioridade:** alta.

- [ ] Testar rejeição de backups adulterados, corrompidos ou com autenticação inválida.
- [ ] Confirmar que recuperação inválida não altera o ambiente de destino.
- [ ] Homologar backups agendados, considerando que o agendamento atual opera enquanto a aplicação está aberta.
- [ ] Homologar retenção de backups conforme política existente.
- [ ] Confirmar preservação de pelo menos uma cópia válida.
- [ ] Verificar falhas e novas tentativas de backups agendados, incluindo comunicação ao operador.
- [ ] Validar fisicamente o reconhecimento biométrico após restauração/migração do backup, distinguindo integridade criptográfica de reconhecimento físico.
- [ ] Verificar reconhecimento após reinicialização da aplicação e reconexão do leitor no ambiente restaurado.
- [ ] Validar recuperação individual de templates quando necessária, com autorização, compatibilidade, unicidade e prova física aplicável.
- [ ] Verificar preservação/recuperação segura da chave, templates, vínculos e dados acadêmicos.
- [ ] Realizar teste direcionado de estabilidade operacional, incluindo retomada do monitor após operações exclusivas pertinentes.

Manter o banco como fonte de verdade dos templates, a criptografia e proteção de chaves existentes. SHA-256 e autenticação criptográfica verificam conteúdo/integridade, não identidade física; comparação biométrica utiliza o SDK. Não limpar memória do dispositivo, regravar templates em massa, alterar limiares ou acessar digitais reais em testes automatizados. Testes de adulteração e recuperação devem usar cópias isoladas; preservar original e backup válido. Não exigir cadastro de novas digitais quando os casos podem ser validados de outro modo.

**Agente:** executar testes direcionados de autenticação, integridade, restauração, rollback, agendamento, retenção e concorrência afetados. Corrigir somente falhas demonstradas; não reimplementar mecanismos já funcionais. **Humano:** suíte geral, recuperação em ambiente isolado e validação física com equipamento. Fornecer evidências sem segredos ou dados biométricos.

**Aceitação:** restauração segura e verificável, rejeição de pacotes inválidos sem danos, agendamento/retenção consistentes e reconhecimento físico comprovado no ambiente restaurado ou explicitamente registrado como pendência impeditiva da homologação correspondente.

## 6. Etapa 4 — Gestão de faixas, graus e promoções

**Status:** pendente · **Prioridade:** alta.

- [ ] Ampliar o catálogo infantil/infantojuvenil, incluindo faixas cinza, amarela, laranja e verde nas variações branca, lisa e preta, além da faixa branca.
- [ ] Revisar catálogo juvenil/adulto e sistema específico de faixas pretas e superiores com a referência oficial vigente da IBJJF/CBJJ.
- [ ] Implementar orientações de elegibilidade por idade esportiva e regras de transição infantil/adulta, sem promoção automática por aniversário.
- [ ] Permitir informar graduação e graus no cadastro inicial, inclusive para alunos que chegam de outra academia.
- [ ] Implementar concessão de graus de 0 a 4 nas faixas comuns de formação; impedir quinto grau.
- [ ] Tratar separadamente faixas pretas e superiores; não aplicar indiscriminadamente o limite de quatro graus nem o reinício em zero às graduações especiais.
- [ ] Permitir promoção de faixa sem exigir quatro graus; após o quarto grau comum, a próxima promoção será mudança de faixa.
- [ ] Iniciar em zero grau ao promover para nova faixa comum; considerar as regras especiais separadamente.
- [ ] Adicionar gestão de graduação à janela Editar aluno, preservando contexto e design system.
- [ ] Implementar representação visual da faixa e dos graus, com identificação textual acessível.
- [ ] Registrar histórico persistente de graduação inicial, concessão de grau e promoção de faixa, com graduação anterior/nova, data, professor responsável, operador e observações pertinentes.
- [ ] Aplicar permissões nos serviços e na interface, sem conceder acesso administrativo indevido.
- [ ] Atualizar Dashboard, filtros, relatórios e demais interfaces que utilizem faixas, conforme impacto real.
- [ ] Migrar os dados existentes sem perda de graduação nem criação de históricos fictícios; tratar grau desconhecido de forma explícita, sem presumir evolução histórica.
- [ ] Preparar o histórico para eventual correção/reversão futura, sem disponibilizar reversão nesta versão enquanto a decisão permanecer pendente.

### Referência e decisões pendentes

Consultar o [Sistema de Graduação da CBJJ](https://cbjj.com.br/graduation-system) e o documento oficial vigente da IBJJF antes de implementar idades, exceções e transições. A referência indicada na conversa foi a edição de junho de 2026 (`20260611_IBJJF_Graduacao_PT.pdf`); o link temporário não pôde ser validado diretamente. Não tratar detalhes de fontes complementares como norma confirmada. Registrar a versão da referência efetivamente consultada. Regras de graduação esportiva da IBJJF e a política operacional de concessão de graus da academia não são necessariamente idênticas; validar distinções com o responsável quando necessário, especialmente em faixas infantis e superiores.

A possibilidade de reversão de grau/faixa aguarda consulta ao professor. Não presumir autorização para rebaixar graduações, apagar histórico ou automatizar promoções. Os nomes de tabelas, entidades e serviços são decisões técnicas do agente, respeitando a arquitetura existente. Não antecipar pontuação de gamificação ou integração Firebase.

**Agente:** testes direcionados de catálogo, elegibilidade, limites, promoções, migração, permissões e histórico, além de regressões UI afetadas. **Humano:** suíte geral e homologação dos fluxos de cadastro, concessão e promoção; conferir representações e regras com o professor, quando aplicável.

**Aceitação:** graduação atual e histórico consistentes, catálogo adequado às regras verificadas, concessões e promoções autorizadas sem perda de dados, interface integrada e decisões pendentes explicitamente excluídas.

## 7. Etapa 5 — Interface e experiência do usuário

**Status:** pendente · **Prioridade:** normal.

- [ ] Implementar splash screen e feedback real durante inicialização, sem progresso fictício ou atraso artificial.
- [ ] Melhorar feedback de backup e recuperação, com indicação de progresso da recuperação quando tecnicamente observável; caso contrário, usar estado indeterminado.
- [ ] Melhorar feedback de vinculação e recuperação de templates biométricos, sem anunciar sucesso antes de confirmação.
- [ ] Corrigir mensagens de sucesso apresentadas em vermelho e padronizar estados de sucesso, informação, atenção e erro.
- [ ] Revisar rodapé e mensagens operacionais, mantendo textos úteis e sem duplicação desnecessária.
- [ ] Revisar organização de abas das telas de configurações, preservando contexto e permissões.
- [ ] Revisar datas, horários, dimensões, alinhamentos, rolagem e ausência de cortes nas interfaces afetadas.
- [ ] Melhorar mensagens de confirmação, específicas para a operação e entidade, sem confirmações triviais.
- [ ] Validar compatibilidade com os dois temas existentes e aderência ao design system.

Agrupar ajustes com as etapas anteriores quando a mesma tela já estiver sendo modificada. Nesta etapa, consolidar apenas o que ainda estiver pendente; não redesenhar telas homologadas sem motivo. Manter FXML, CSS e Scene Builder conforme `AGENTS.md`. Preservar contexto visual e execução assíncrona segura, acessibilidade, contraste e feedback textual. Verificar resoluções previstas no AGENTS.md nas telas afetadas.

**Agente:** testes JavaFX opt-in separados, somente dos fluxos modificados, e regressões de serviço caso afetado. **Humano:** revisão visual/operacional nos temas e resoluções aplicáveis. Suíte geral sob demanda.

**Aceitação:** interface coerente, legível, previsível e responsiva às operações, sem regressões de navegação, permissões ou persistência.

## 8. Etapa 6 — Homologação integrada e distribuição

**Status:** pendente · **Prioridade:** obrigatória para liberar a versão.

- [ ] Executar suíte geral sobre o estado candidato final (humano); analisar e corrigir falhas relevantes.
- [ ] Executar regressões direcionadas e testes JavaFX opt-in pertinentes que não estejam incluídos em `verify`; não presumir aprovação de testes não executados.
- [ ] Verificar compatibilidade com dados da 0.9.2 e migrações sem perda de registros.
- [ ] Gerar instalador Windows x64 da 0.9.3 usando o processo de distribuição existente, com runtime privado e identidade de atualização preservada.
- [ ] Testar instalação limpa na VM.
- [ ] Testar atualização de instalação 0.9.2 na VM, preservando dados, configurações e componentes externos.
- [ ] Homologar o fluxo acadêmico completo com equipamento real, incluindo os cenários críticos modificados.
- [ ] Validar backup e recuperação no ambiente consolidado e reconhecimento físico pertinente.
- [ ] Homologar gestão de faixas/graus e interfaces modificadas.
- [ ] Atualizar README e instruções de instalação, atualização e recuperação; atualizar contratos alterados no AGENTS.md, sem incorporar o roadmap inteiro.
- [ ] Consolidar relatório sucinto com resultados, evidências, limitações e pendências; registrar commit e tag de referência somente após verificações aplicáveis.

A suíte completa é de responsabilidade preferencial do humano; o agente executa os testes fundamentais e analisa falhas, evitando repetir baterias válidas sobre o mesmo estado de código. Empacotamento não substitui teste. Uma alteração posterior invalida as verificações afetadas; reexecutar o necessário antes da liberação.

**Aceitação:** candidata 0.9.3 instalável, atualizável e recuperável, com fluxos críticos aprovados, ausência de bloqueadores conhecidos e validação humana registrada. A decisão de liberar 1.0.0/produção é posterior e não automática.

## 9. Política de testes e checkpoints

Aplicar integralmente a política única do `AGENTS.md`:

- **Codex:** desenvolver, criar/manter testes relevantes, reproduzir defeitos e executar verificações fundamentais/direcionadas e integrações necessárias ao risco. Não executar a suíte geral sem solicitação ou necessidade técnica justificada. Não enfraquecer testes para obter aprovação.
- **Desenvolvedor humano:** executar a suíte geral nos checkpoints da tabela da seção 2, fornecer logs, homologar fisicamente, validar VMs, instalações, atualização e recuperação. Pode agrupar checkpoints quando não houver alteração de risco que exija validação intermediária.
- Usar `./mvnw.cmd -B verify` como referência da suíte geral no Windows, verificando perfis reais do projeto. Testes JavaFX opt-in exigem invocações separadas, conforme o AGENTS.md e o `pom.xml`. Preparar script reutilizável de execução/logs em tarefa própria; este roadmap não cria o script.
- Associar cada log ao commit, estado do working tree, comando/perfis, código de saída e resultado. Se houver falha, fornecer primeiro resumo e relatórios dos testes afetados (`target/surefire-reports` e/ou `target/failsafe-reports`, quando existentes). Não incluir dados pessoais, credenciais, chaves ou templates.
- Atestar separadamente implementação, aprovação automatizada, homologação física e homologação final. Não marcar etapas como concluídas apenas porque o código foi implementado.

Ao concluir cada etapa: registrar alterações e testes de forma sucinta, disponibilizar executável quando necessário, indicar verificações humanas pendentes e criar commit funcional após validações acordadas. Não gerar instaladores intermediários por padrão. Quando necessário empacotar o JAR padrão após testes direcionados com `-DskipTests`, conforme AGENTS.md.

## 10. Fora do escopo da 0.9.3

| Item | Encaminhamento |
| --- | --- |
| Reversão de graus e faixas | Aguardar definição do professor |
| Módulo financeiro | Desenvolvimento posterior: planos, mensalidades, pagamentos e inadimplência |
| Gamificação | Desenvolvimento posterior: pontuação, conquistas, frequência e evolução |
| Firebase | Integração posterior, com sincronização seletiva, autenticação e proteção dos dados; manter operação local e não enviar templates biométricos à nuvem |
| Aplicativo móvel | Desenvolvimento posterior, associado aos serviços autorizados e à evolução dos alunos |
| Roleta física | Conforme disponibilidade e definição do equipamento |

Antes da entrada em produção, orientar a academia sobre operação, backups e recuperação, proteção dos dados biométricos e responsabilidades de tratamento de dados. Não confundir a conclusão da 0.9.3 com autorização automática para implantação definitiva.

## 11. Acompanhamento

- [x] Etapa 1 — Implementação de automação acadêmica e frequência; testes direcionados aprovados e homologação humana pendente
- [ ] Etapa 2 — Instalação, SDK e diagnóstico
- [ ] Etapa 3 — Backup, recuperação e integridade biométrica
- [ ] Etapa 4 — Gestão de faixas, graus e promoções
- [ ] Etapa 5 — Interface e experiência do usuário
- [ ] Etapa 6 — Homologação integrada e distribuição

Atualizar as caixas de seleção conforme evidências reais. Registrar neste documento somente mudanças de escopo, estado das etapas, referências de commits e pendências relevantes; manter detalhes técnicos e resultados extensos nos documentos pertinentes. Não criar novas microfases ou relatórios redundantes.

### Regularização do SDK no ambiente de desenvolvimento

- [ ] Verificar os termos de licenciamento e redistribuição do SDK da Control iD.
- [ ] Separar os componentes proprietários do versionamento do código-fonte, conforme as condições de licenciamento.
- [ ] Criar o script `Prepare-DevelopmentSdk.ps1` para preparar as dependências locais a partir do SDK oficial.
- [ ] Preservar a resolução das dependências pelo Maven.
- [ ] Validar a compilação e os testes a partir de uma nova cópia do repositório.
- [ ] Preservar a instalação independente do SDK no ambiente de produção.
- [ ] Avaliar a necessidade de regularização do histórico Git, preservando as referências das versões homologadas sempre que possível.
