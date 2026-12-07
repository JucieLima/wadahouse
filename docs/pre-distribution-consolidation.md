# Ajustes finais de homologação pré-distribuição do WadaHouse.

## Entrega e escopo

Ajustes realizados sobre `e117e29`, preservado pela tag
`codex/pre-distribution-release-candidate-20261206`, na branch
`codex/final-homologation-fixes-20261206`. Referência do commit desta entrega:
`codex/final-homologation-20261206`. O hash completo pode ser consultado com
`git rev-parse codex/final-homologation-20261206`.
Este documento incorpora a especificação principal, o complemento, as seis capturas
de defeitos e a solicitação posterior de centralização. As capturas recebidas são
evidências de comportamento, não novos protótipos.

Não foram alterados bancos operacionais, chaves, templates biométricos, leitor,
JasperReports, política de papéis ou recuperação de acesso. SDKs locais continuam
fora do Git. Nenhum instalador/jpackage foi criado. A homologação manual anterior
(35/37 itens, incluindo impressão) foi informada pelo desenvolvedor; não é
apresentada como execução física desta rodada.

## Causas e correções

| Ponto | Causa e resultado |
| --- | --- |
| Usuários | O limite local de 770 px restringia o módulo; foi removido somente dessa página. Tabela e formulário expandem, mantendo os grupos e a reorganização em uma coluna. Raio dos campos voltou a 7 px. `clear()` também limpa a orientação de edição, que antes sobrevivia ao retorno a Nova conta. |
| Período inicial de aulas | A consulta inicial lia o texto dos DatePicker antes da criação da skin. Os valores internos já estavam definidos, mas os editores estavam vazios: chegavam `null` à validação. `BrazilianDates.configure()` agora sincroniza alterações programáticas do valor com o editor, sem aceitar datas inválidas nem ignorar o apagamento manual. |
| Transição de ano | 06/12/2026 a 05/01/2027 é aceito: 30 dias decorridos e 31 datas inclusivas. O limite continua 366 dias decorridos/367 datas inclusivas. Ausência, inversão e excesso têm mensagens próprias. Não houve mudança de ISO/UTC ou persistência. |
| Turma salva | A recarga assíncrona existente foi preservada e testada com seleção automática. Faltava tratar explicitamente o registro oculto pelos filtros: agora os critérios permanecem, a mensagem explica a situação e o contexto da turma salva continua disponível para professores, horários e matrículas. Nenhum sucesso é exibido em falha de persistência. |
| Calendário Kimura | Bordas comuns ficaram neutras; dias adjacentes secundários; cabeçalhos e destaques vermelhos usam branco. Hoje mantém contorno e seleção usa preenchimento. Geometria e calendário pt-BR preservados. |
| Nome vinculado | O nome digitado independente podia divergir do aluno. A seleção agora preenche e torna Nome completo somente leitura, com origem indicada. Outro aluno atualiza o nome; remover o vínculo libera edição sem gravar. Login não muda. |
| Senhas previsíveis | Os casos solicitados foram verificados; faltava reconhecer `Abcdef123456!`. Acrescentada regra estreita para prefixos sequenciais com sufixo numérico, sem rejeitar frases só por conterem palavras comuns. Lista offline, BCrypt e login legado preservados. |

A inspeção pontual confirmou que Alunos já recarrega com o ID persistido. Aulas
mantém recarga após persistência. Planos e Mensalidades permanece o módulo previsto
no produto atual, sem nova implementação por semelhança. Não houve refatoração de
fluxos independentes.

## Diálogos e centralização

Mantida a decoração personalizada: Stage e Scene transparentes, recorte arredondado
coerente com o FXML/CSS, sem fundo quadrado residual. A barra superior usa diferenças
de coordenadas de tela para arrastar, sem converter manualmente o DPI e sem assumir
coordenadas positivas. O botão X permanece funcional e não inicia arraste.

Os botões reais do DialogPane foram reaproveitados em uma FlowPane: largura pelo
texto/padding, alturas consistentes e quebra das ações em áreas estreitas. Não são
réplicas dos botões nem perdem handlers, identificação ou estado desabilitado.
O cenário obrigatório usa **Descartar alterações / Continuar edição / Salvar e sair**,
com a última ação desabilitada. A ação segura CANCEL_CLOSE tem prioridade sobre NO
no padrão e no retorno de X/Esc; NO também é considerado cancelamento pelo JavaFX e
não deve tornar Descartar a ação padrão. O contorno vermelho foi suavizado.

A centralização considera a proprietária, seu monitor e a área útil. A escolha do
monitor usa o centro da proprietária, com fallback quando ele está fora das telas.
Há uma correção única na abertura depois que `Dialog.show()` termina de dimensionar
a janela; o cálculo anterior podia acontecer antes do tamanho final. Arraste do
operador cancela esse ajuste pendente. Mensagens curtas/longas e preservação da
posição após arraste têm regressão. Não há recentralização contínua.

## Consistência acadêmica do nome

O relacionamento `student_id` estável é a fonte de verdade nas leituras de contas e
perfil, inclusive para vínculos legados cuja cópia do nome tenha divergido. Nenhuma
vinculação é inferida por nome. `UserManagementService` resolve o nome acadêmico ao
salvar, sem confiar na interface. `StudentService` sincroniza a cópia em `app_user`
na mesma transação da renomeação; o trigger de revisão do perfil continua operante.
Uma falha provocada na sincronização deve desfazer também a alteração acadêmica.
Não houve migração ou alteração de esquema.

Minha conta mostra o nome acadêmico somente leitura para Aluno vinculado; o serviço
preserva essa fonte mesmo se receber um DTO com outro nome. Os demais dados próprios,
revisões e campos legados seguem seus contratos. Desvincular a conta torna seu nome
independente na confirmação da edição, sem alterar o aluno ou o nome de login.

## Validação desta rodada

Regressões direcionadas: **71 casos aprovados**, zero falhas/erros
(`target/homologation-directed.log`). Foram executados PasswordPolicyTest,
BrazilianDatesTest, UserManagementTest, AccountProfileServiceTest,
TrainingAttendanceServiceTest e TrainingClassServiceTest. As novas verificações de
rollback e do nome no perfil também integram a consolidada final abaixo.

Cada regressão JavaFX rodou em uma JVM separada:

| Teste | Resultado | Tempo Maven |
| --- | --- | ---: |
| PreDistributionUiTest | Aprovado; Usuários, datas antes da skin, calendários, três ações, cantos, arraste e centralização | 34,534 s |
| TrainingClassUiTest | Aprovado; seleção automática, professores/horários/matrículas e registro oculto por filtro | 43,481 s |
| TrainingSessionUiTest | Aprovado integralmente, incluindo foco, gestão contextual e histórico | 1 min 02 s |
| AccountProfileUiTest | Aprovado; perfil e proteção de alterações | 40,884 s |

A falha de foco de Aulas registrada na entrega anterior não reapareceu após corrigir
a leitura inicial das datas. O teste foi preservado; nenhum timeout foi aumentado e
não se desabilitou o cenário.

Senhas: `Senha123456!`, `Password123!`, `WadaHouse123!`, `Abcdef123456!` e variação
trivial de usuário foram rejeitadas com dados fictícios. Frases com palavras comuns,
acentos, espaços e caracteres internacionais permanecem aceitas; login BCrypt
legado continua coberto. Nenhuma credencial real foi utilizada.

Usuários foi exercitado em janelas lógicas 1366×768, 1680×900 e 1920×1080 nos dois
temas, com escala observada de 125%. O diálogo de três ações foi verificado também
com **620 e 440 px de largura real**, todos os textos completos e Salvar desabilitado.
As asserções de posicionamento toleram até 1,5 pixel lógico por arredondamento de
DPI; timeouts e regras de negócio não foram relaxados. As capturas novas de Usuários,
três ações e calendário foram inspecionadas visualmente.

Limitações: não se alterou a resolução física do monitor; outras escalas DPI e
múltiplos monitores físicos não foram homologados. Não foi repetida a impressão
física nem usado leitor real nesta rodada. A aprovação gráfica acima não representa
homologação física desses recursos.

Comandos executados (cada JavaFX em invocação própria):

```powershell
.\mvnw.cmd -B '-Dtest=PasswordPolicyTest,BrazilianDatesTest,UserManagementTest,AccountProfileServiceTest,TrainingAttendanceServiceTest,TrainingClassServiceTest' test
.\mvnw.cmd -B '-Dtest=PreDistributionUiTest' '-Dwadahouse.consolidationUiTest=true' test
.\mvnw.cmd -B '-Dtest=TrainingClassUiTest' '-Dwadahouse.classesUiTest=true' test
.\mvnw.cmd -B '-Dtest=TrainingSessionUiTest' '-Dwadahouse.sessionsUiTest=true' test
.\mvnw.cmd -B '-Dtest=AccountProfileUiTest' '-Dwadahouse.accountUiTest=true' test
.\mvnw.cmd -B verify
.\mvnw.cmd -B -DskipTests package
```

A consolidada final `./mvnw.cmd -B verify` terminou com **BUILD SUCCESS**, em
**9 min 36 s**, às 21:46 de 06/12/2026 (America/Fortaleza): **472 casos, 455 aprovados,
17 gráficos ignorados por opt-in, zero falhas e zero erros**. Os quatro gráficos
relacionados acima passaram separadamente; os ignorados não representam aprovação
visual dos módulos intocados.

Infraestrutura: 266 contextos de serviço abertos/fechados, 29 tentativas Boot
(24 prontas e cinco falhas induzidas esperadas), 26 fechamentos Boot registrados e
zero workers remanescentes conhecidos. O rollback da renomeação acadêmica e a
proteção da fonte do nome em Minha conta foram aprovados nesta execução final.
Log: `target/homologation-verify.log`. Demais logs desta rodada:
`target/homologation-*.log`.

A ausência de instância antiga usando o JAR foi verificada antes da consolidada.
Não foi encerrado nenhum processo do usuário.

Capturas produzidas com dados fictícios (arquivos locais sob `target`, fora do Git):

- [Usuários — Kimura](../target/consolidation-ui/users-top-KIMURA_WADA.png) e [original](../target/consolidation-ui/users-top-ORIGINAL.png).
- [Três ações — Kimura](../target/consolidation-ui/three-actions-KIMURA_WADA-620.png), [largura reduzida](../target/consolidation-ui/three-actions-KIMURA_WADA-440.png) e [original](../target/consolidation-ui/three-actions-ORIGINAL-620.png).
- [Calendário Kimura](../target/consolidation-ui/calendar-KIMURA_WADA.png) e [original](../target/consolidation-ui/calendar-ORIGINAL.png).

## Aplicativo para revalidação

[Executável final](../target/wadahouse-0.1.0-SNAPSHOT.jar):
`C:\Users\jucie\IdeaProjects\WadaHouse\target\wadahouse-0.1.0-SNAPSHOT.jar`
(**64.539.501 bytes**).

SHA-256: `b4508e85b1213878e1413a3f790239d63c94b131477325594f67fa17a8e4fd1f`.

O pacote final `-DskipTests package` terminou com **BUILD SUCCESS** em 16,672 s,
às 21:47 de 06/12/2026, sem reexecutar a suíte. Integridade ZIP/CRC conferida,
manifesto com `br.com.wadahouse.Launcher`, AppDialog atualizado presente e ausência
de TestSupport/logback-test. Log: `target/homologation-package.log`.

Revalidação curta: abrir Aulas e Frequência; consultar 06/12/2026–05/01/2027; cadastrar
uma turma e continuar sua configuração; conferir Usuários em Nova/Editar conta e
vínculo acadêmico; abrir o diálogo de alterações não salvas, verificar centralização,
arraste e os três rótulos nos dois temas. Usar o ambiente de homologação já existente,
sem recriar diretórios ou dados.

<details>
<summary>Referência técnica da consolidação anterior — resultados históricos</summary>

Os resultados e limitações abaixo pertencem à entrega anterior (`e117e29`); a tabela
atual acima prevalece. Preservados aqui os detalhes de segurança, Jasper e licenças.

## Escopo e preservação

Entrega na branch `codex/pre-distribution-consolidation-20261206`, baseada no commit
estável `a6b2e32` / tag `codex/test-suite-validated-20261206`. A prioridade aplicada
foi: diretriz visual final, definição JasperReports, complemento e texto principal.
Os dois anexos do complemento eram idênticos. Não houve alterações no projeto da
armaria, bancos operacionais, ambientes de homologação existentes, chaves ou leitor
real. Os SDKs locais continuam fora do versionamento.

Referência desta entrega: tag `codex/pre-distribution-release-candidate-20261206`.
Ela identifica o código entregue, com a pendência gráfica descrita neste relatório.

## Segurança de acesso

`PasswordPolicy` centraliza a decisão de produto: mínimo de 12 caracteres, maiúscula,
minúscula, algarismo e especial; espaços não contam como especiais. O limite é de
72 bytes UTF-8, sem truncamento ou alteração do segredo. Espaços, frases, acentos,
colagem e gerenciadores são aceitos. BCrypt continua com custo 12. A política está
na camada de serviço e na geração de hashes de novas senhas; login não a aplica
retroativamente. Há regressão explícita autenticando um hash antigo de senha curta.
Não se apresenta essa decisão como adesão integral ao NIST para fator único.

A lista offline contém 10.001 linhas do [SecLists](https://github.com/danielmiessler/SecLists/blob/master/Passwords/Common-Credentials/10k-most-common.txt),
snapshot de 06/12/2026, sob [MIT](https://github.com/danielmiessler/SecLists/blob/master/LICENSE).
A origem, SHA-256 e licença estão em `src/main/resources/security`. A comparação
bloqueia valores completos e variações triviais de usuário/aplicativo/lista,
sequências e repetições previsíveis; não rejeita uma frase só por conter uma palavra
ou uma sequência pequena. A normalização preserva letras internacionais e serve
somente à comparação, nunca ao hash/login. Nenhuma senha é enviada à rede.

`PasswordRequirements` usa a mesma política sem BCrypt a cada tecla. `PasswordInput`
usa olho/olho riscado, descrição acessível e preserva texto, cursor e seleção.
Administrador inicial, novas contas, troca pessoal/obrigatória, recuperação e
redefinição administrativa usam a política única. Tokens aleatórios de recuperação
usam uma operação criptográfica interna separada, sem requisitos de composição.

Código de recuperação: uso único, hash, entropia, limite de tentativas, expiração,
CAS transacional, auditoria e revogação de sessões permanecem. O assistente retém o
mesmo código em memória ao voltar/avançar. Alterar a identidade da conta ou expirar
o código provoca substituição explícita, desmarca a confirmação e avisa que cópias
anteriores serão inválidas. Dados institucionais/tema não o regeneram. Exportações
capturam conta e academia do fluxo atual. Nada persiste código em texto puro para
sustentar navegação. Concluir continua exigindo confirmação também no serviço.

## Interfaces, componentes e design system

- Assistente: cabeçalho institucional, progresso em três etapas, cartão central
  com largura máxima, resumo com rótulos/valores separados, destaque monoespaçado
  do código e navegação junto ao conteúdo. Há redimensionamento e rolagem.
- Recuperação/Minha conta/redefinição: ajuda conforme a etapa, nova senha versus
  senha temporária, checklist e estado final verde com ação apropriada. Botões e
  campos sem utilidade são retirados após persistência confirmada.
- Usuários: Nova conta e Editar conta distintos, rótulos visíveis, pesquisa de
  alunos, desambiguação por nascimento/cadastro, opção de remoção e preservação do
  vínculo legado. A seleção persiste ID, nunca o nome. Texto sem seleção não cria
  vínculo. Alterar papel com impacto pede confirmação. Gravações e rascunhos são
  protegidos; consultas permitem navegar e descartam retornos de telas encerradas.
  Editar conta sem seleção mantém o formulário oculto e Salvar desabilitado;
  orienta selecionar uma conta e nunca inicia uma inclusão nesse estado.
- `AppDialog`: um FXML para informação, sucesso, aviso, erro e confirmação.
  Propriedade/modalidade, quebra, rolagem, limites do monitor e retorno explícito.
  X/Esc cancelam, e a alternativa segura é padrão. Botões acomodam seus textos;
  FileChooser e impressão continuam nativos. Todas as construções internas de
  Alert foram substituídas; tipos AlertType só permanecem como adaptação interna.
- Validações previsíveis de senha/setup/contas ficam no contexto. Perfil e
  Configurações mantêm seus resumos e rascunhos sem repetir a mesma falha em modal.
  Falhas operacionais gerais usam o diálogo compartilhado. Confirmações de
  segurança e mensagens especializadas de biometria foram preservadas.
- `controls.css`: fundos/bordas identificáveis sem hover, regiões internas de
  TextArea, foco, erro, somente leitura, desabilitado, abas sem gradiente nativo,
  ComboBox, CheckBox, DatePicker, Slider e senha nos dois temas. Controles globais
  mantêm 40 px; ações específicas do protótipo do assistente usam 54/60 px.
- Cabeçalhos Capacidade/Selecionar receberam largura mínima útil. A barra permanente
  mostra estado operacional e WadaHouse; a versão vem dos metadados na seção Sobre
  o WadaHouse. Não foram suprimidos diagnósticos administrativos de chave/leitor.
- `WindowPlacement` centraliza diálogos na proprietária e contém as janelas na área
  útil. O login restaura tamanho/estado normal e se centraliza após logout.

Reutilizados: BrandMark, Icons/Ikonli, ThemeManager, PasswordInput, AsyncAction,
UserFeedback, AutoCompleteComboBox, controles/estilos de perfil e configurações,
serviços de acesso, sessão e persistência. Layouts permanecem em FXML, aparência
em CSS e regras nos serviços. Não há screenshot usado como fundo funcional.

## Localização e capacidades docentes

`BrazilianDates` centraliza dd/MM/uuuu estrito, HH:mm e apresentação de instantes no
fuso operacional. DatePickers usam pt-BR, preservam texto inválido e rejeitam datas
inexistentes no salvamento. Comparadores das colunas temporais ordenam por data,
sem ordenar lexicograficamente a apresentação brasileira. Datas civis continuam
LocalDate; ISO/UTC, consultas e persistência não foram migrados. Auditorias em UTC
continuam identificadas. Meses/dias de calendário usam português.

`Role.canActAsTeacher()` inclui ADMIN/TEACHER. Seletores e validações de turmas/aulas
usam essa elegibilidade, incluindo geração, professor padrão e reposições. Promoção
TEACHER↔ADMIN preserva vínculos e histórico. Mudança para Aluno com vínculo docente
ativo é recusada com orientação para transferir/encerrar o vínculo, sem apagar
histórico. Inativos saem das novas opções. Professor não ganha permissões
administrativas; DEVELOPER não ganha elegibilidade docente; último administrador
ativo e identidade de auditoria continuam protegidos. Não há novos papéis ou contas
duplicadas, nem mudança dos códigos persistidos do enum.

## JasperReports e impressão

Adotados `jasperreports`, `jasperreports-pdf` e `jasperreports-fonts` **7.1.1**,
[disponíveis no Maven Central](https://central.sonatype.com/artifact/net.sf.jasperreports/jasperreports/7.1.1).
O módulo PDF resolve `jasperreports-pdf-core` e OpenPDF **1.3.43.jaspersoft.2** do
repositório oficial Jaspersoft. A integração foi compilada/executada com Java 21.
Não foram instalados Studio/Server nem extensões de contratos/financeiro.

`ReportService` recebe dados preparados e usa somente o template confiável
`src/main/resources/reports/access-recovery.jrxml`, no formato 7 editável no Studio
7.1.1. O Maven o compila em `process-classes`, em uma JVM de build que encerra antes
do empacotamento, com a versão exata de runtime, para
`target/classes/reports/access-recovery.jasper`. Em runtime ele é carregado/cacheado;
o fallback de compilação serve ao desenvolvimento quando não há recurso compilado.
Não há SQL, templates externos ou regras de autorização no JRXML.

Documento A4, margens de 48 pontos, econômico em tinta, com academia, conta,
emissão pt-BR/fuso, código integral monoespaçado, instruções e confidencialidade.
O preenchimento/exportação é em memória. A impressão usa o diálogo nativo de
Jasper/AWT fora da thread JavaFX. Copiar/Salvar TXT permanecem; Exportar PDF é uma
ação explícita separada. Não se grava documento permanente nem temporário de forma
automática. A amostra de teste é fictícia e só é gravada sob opt-in específico.

Licenças verificadas nos artefatos e fontes oficiais:

| Componente | Licença/observação |
| --- | --- |
| JasperReports 7.1.1 e módulos | [LGPL v3](https://github.com/Jaspersoft/jasperreports/blob/7.1.1/LICENSE), sem modificações da biblioteca |
| OpenPDF clássico | LGPL 2.1 / MPL 2.0; avisos de código Apache no artefato |
| DejaVu | Bitstream/Arev e alterações DejaVu; permissões de redistribuição/incorporação preservadas |
| SecLists | MIT, copyright/condições junto à lista |

Licenças principais, GPL referenciada pela LGPL e avisos ficam em
`src/main/resources/legal`; os JARs mantêm seus próprios avisos. O inventário resolvido
está em `target/consolidation-dependency-tree.txt`. Jackson, Commons, Batik,
Woodstox/StAX e Adobe XMP são transitivos do conjunto oficial. `commons-logging`
foi excluído dos dois caminhos Jasper para reutilizar spring-jcl sem duplicação.


### Inventário de licenças das dependências documentais

Declarações dos POMs locais (incluindo herança) e conferência dos avisos Jasper/
fontes/OpenPDF dos próprios JARs. Os avisos transitivos permanecem nos artefatos;
a preparação do instalador deverá preservar também esses arquivos.

| Artefato | Versão | Licença declarada |
| --- | --- | --- |
| `net.sf.jasperreports:jasperreports` | 7.1.1 | LGPL v3 (confirmada no LICENSE do artefato/tag) |
| `org.apache.commons:commons-collections4` | 4.5.0 | Apache-2.0 |
| `com.fasterxml.jackson.core:jackson-core` | 2.21.4 | The Apache Software License, Version 2.0 |
| `com.fasterxml.jackson.core:jackson-annotations` | 2.21 | The Apache Software License, Version 2.0 |
| `com.fasterxml.jackson.core:jackson-databind` | 2.21.4 | The Apache Software License, Version 2.0 |
| `com.fasterxml.jackson.dataformat:jackson-dataformat-xml` | 2.21.4 | The Apache Software License, Version 2.0 |
| `org.codehaus.woodstox:stax2-api` | 4.2.2 | The BSD 2-Clause License |
| `com.fasterxml.woodstox:woodstox-core` | 7.1.1 | The Apache License, Version 2.0 |
| `org.apache.xmlgraphics:batik-anim` | 1.19 | The Apache Software License, Version 2.0 |
| `org.apache.xmlgraphics:batik-css` | 1.19 | The Apache Software License, Version 2.0 |
| `org.apache.xmlgraphics:batik-dom` | 1.19 | The Apache Software License, Version 2.0 |
| `org.apache.xmlgraphics:batik-ext` | 1.19 | The Apache Software License, Version 2.0 |
| `org.apache.xmlgraphics:batik-shared-resources` | 1.19 | The Apache Software License, Version 2.0 |
| `org.apache.xmlgraphics:batik-bridge` | 1.19 | The Apache Software License, Version 2.0 |
| `org.apache.xmlgraphics:batik-script` | 1.19 | The Apache Software License, Version 2.0 |
| `org.apache.xmlgraphics:batik-xml` | 1.19 | The Apache Software License, Version 2.0 |
| `org.apache.xmlgraphics:xmlgraphics-commons` | 2.11 | The Apache Software License, Version 2.0 |
| `commons-io:commons-io` | 2.17.0 | Apache-2.0 |
| `org.apache.xmlgraphics:batik-svg-dom` | 1.19 | The Apache Software License, Version 2.0 |
| `org.apache.xmlgraphics:batik-awt-util` | 1.19 | The Apache Software License, Version 2.0 |
| `org.apache.xmlgraphics:batik-gvt` | 1.19 | The Apache Software License, Version 2.0 |
| `org.apache.xmlgraphics:batik-util` | 1.19 | The Apache Software License, Version 2.0 |
| `org.apache.xmlgraphics:batik-constants` | 1.19 | The Apache Software License, Version 2.0 |
| `org.apache.xmlgraphics:batik-i18n` | 1.19 | The Apache Software License, Version 2.0 |
| `org.apache.xmlgraphics:batik-parser` | 1.19 | The Apache Software License, Version 2.0 |
| `xml-apis:xml-apis-ext` | 1.3.04 | Apache 2.0 e avisos W3C DOM/SAC conferidos no diretório license do JAR |
| `org.apache.commons:commons-beanutils2` | 2.0.0-M2 | Apache-2.0 |
| `org.apache.commons:commons-lang3` | 3.17.0 | Apache-2.0 |
| `net.sf.jasperreports:jasperreports-pdf` | 7.1.1 | LGPL v3 (confirmada no LICENSE do artefato/tag) |
| `net.sf.jasperreports:jasperreports-pdf-core` | 7.1.1 | LGPL v3 (confirmada no LICENSE do artefato/tag) |
| `com.github.librepdf:openpdf` | 1.3.43.jaspersoft.2 | GNU Lesser General Public License (LGPL), Version 2.1 / Mozilla Public License Version 2.0 |
| `com.adobe.xmp:xmpcore` | 6.1.11 | The BSD 3-Clause License (BSD3) |
| `net.sf.jasperreports:jasperreports-fonts` | 7.1.1 | LGPL v3 (confirmada no LICENSE do artefato/tag) |

A futura distribuição deverá preservar avisos e obrigações de disponibilização de
fontes/recombinação das bibliotecas, além das licenças das fontes. O runtime privado
precisará de impressão/fontes AWT (`java.desktop`), XML/SQL e locale pt-BR
(`jdk.localedata`), além de JavaFX e dependências já usadas pelo sistema. Templates
compilados evitam exigir Studio/Maven/JDK do usuário final; manter o fallback de
compilação só para desenvolvimento ou incluir o compilador se deliberadamente usado.
O instalador/jpackage não foi implementado nesta entrega. A lista de senhas é
carregada na preparação do serviço, antes de abrir os editores JavaFX, para evitar
I/O inicial no primeiro preenchimento do checklist.

## Validação e evidências

A primeira consolidada teve **470 casos: 453 aprovados, 17 gráficos ignorados por
opt-in, zero falhas/erros de teste**. Os 265 contextos de serviço foram fechados e
não restaram workers conhecidos. O Maven terminou com falha exclusivamente no
`repackage`, pois a instância antiga mantinha o JAR aberto no Windows. O desenvolvedor
fechou essa instância; o resultado da execução final e do empacotamento está abaixo.

As quatro regressões visuais finais passaram, em JVMs separadas:

| Teste | Resultado | Tempo Maven |
| --- | --- | ---: |
| PreDistributionUiTest | 1 aprovado, incluindo proteção de edição sem seleção | 1 min 25 s |
| InitialSetupUiTest | 1 aprovado | 30,777 s |
| AccountProfileUiTest | 1 aprovado | 46,815 s |
| AcademySettingsUiTest | 1 aprovado | 46,342 s |

Também passaram `NavigationUiTest` (50,045 s), `ControlStyleUiTest` (33,849 s),
`TrainingClassUiTest` (45,755 s) e `StudentBiometricUiTest` (aproximadamente 1 min 01 s).
Os cenários de segurança foram mantidos; fixtures de novas senhas foram adequadas à
política, enquanto uma regressão específica verifica o login com hash legado curto.
Os logs ficam em `target/consolidation-*.log`.

A execução consolidada final (`target/consolidation-verify-final.log`) terminou
com **BUILD SUCCESS**, em 10 min 10 s, às 18:56 de 06/12/2026 (America/Fortaleza):
**470 casos, 453 aprovados, 17 gráficos ignorados por opt-in, zero falhas/erros**.
Foram abertos/fechados 265/265 contextos de serviço. Das 29 tentativas de contexto
Boot, 24 ficaram prontas e cinco falharam nos cenários de falha esperados; houve
26 fechamentos registrados e zero workers remanescentes conhecidos.

A proteção final de edição sem seleção foi validada depois dessa consolidada pelo
`PreDistributionUiTest`, em JVM separada, com sucesso. No conjunto, oito testes
gráficos opt-in passaram individualmente; a execução de Aulas e Frequência tem a
pendência abaixo. Os 17 ignorados da suíte padrão não equivalem a aprovação visual.

O PDF atualizado foi novamente gerado por `ReportServiceTest` (um caso aprovado,
15,735 s), renderizado com Poppler e inspecionado: uma página, código completo,
acentos legíveis e instruções sem sobreposição ou cortes. O empacotamento final
`./mvnw.cmd -B -DskipTests package` terminou com **BUILD SUCCESS**, em 14,246 s,
às 18:59. Não reexecutou testes e incluiu a proteção final da interface.

Executável: `target/wadahouse-0.1.0-SNAPSHOT.jar`, **64.535.131 bytes**.
SHA-256: `1a9c66fa5a6a9c5bf7f05927e8ebae1be7f2a631c47d51db6479ef06f7d5342b`.
A integridade ZIP foi conferida sem erro; manifesto aponta para
`br.com.wadahouse.Launcher`, e o arquivo contém template Jasper compilado, JRXML,
lista offline e diálogo FXML. Não contém classes de suporte de teste nem
`logback-test.xml`.

Capturas com dados exclusivamente fictícios:

- [Revisão — Kimura, topo](../target/production-ui/setup-review-top-KIMURA_WADA.png)
  e [ações/rodapé](../target/production-ui/setup-review-bottom-KIMURA_WADA.png).
- [Revisão — original](../target/production-ui/setup-review-top-ORIGINAL.png).
- [Usuários — Kimura](../target/consolidation-ui/users-top-KIMURA_WADA.png)
  e [original](../target/consolidation-ui/users-top-ORIGINAL.png).
- [Diálogo — Kimura](../target/consolidation-ui/dialog-KIMURA_WADA.png)
  e [original](../target/consolidation-ui/dialog-ORIGINAL.png).
- [Documento PDF fictício](../target/report-preview/recovery-sample.pdf)
  e [renderização](../target/report-preview/recovery-sample.png).

Os tamanhos lógicos de janela 1366×768, 1680×900 e 1920×1080 foram exercitados em ambos os temas,
com escala Windows observada de 125%. As asserções geométricas toleram um pixel
lógico para arredondamento de DPI, sem relaxar regras de negócio ou timeouts.
A revisão das capturas corrigiu progresso ilegível, espaçamentos, botão X e ordem
das ações. Não se alterou a resolução física do monitor; outras escalas e múltiplos
monitores físicos não foram homologados.

Limitação observada: `TrainingSessionUiTest` não conseguiu ativar foco da janela
isolada no Windows, falhando antes de exercitar o fluxo. Não foi desabilitado nem
teve timeouts aumentados. A validação de serviços acadêmicos é independente; não
se declara a validação gráfica completa desse fluxo como aprovada. O teste original
foi preservado após tentativas de ativação que não resolveram a limitação.
A repetição após fechar a instância antiga apresentou o mesmo erro na asserção
inicial `calendar.isFocused()` (linha 46), antes das operações do cenário;
registro em `target/consolidation-sessions-ui-release.log`. A causa do foco nativo
não foi comprovada; não se atribui o resultado ao VirtualBox ou à capacidade da
máquina sem evidência.

Diferenças justificadas: a marca real/fallback da instalação substitui o símbolo
fictício do protótipo; as paletas consolidadas foram preservadas. Rótulos/ações de
segurança são funcionais, incluindo exportação PDF explícita e checklist. Controles
do demonstrador de protótipos não viraram funcionalidades operacionais. A rolagem
acomoda conteúdo e DPI sem coordenadas absolutas no layout JavaFX. Tipografia local
pode variar por métricas/renderização da máquina. Impressão física e confirmação
no driver Microsoft Print to PDF permanecem para homologação assistida; a geração
e revisão do PDF pela biblioteca foram verificadas. Nenhum hardware real foi usado.

## Executar e retomar

```powershell
.\mvnw.cmd -B verify
.\mvnw.cmd -B '-Dtest=PasswordPolicyTest,BrazilianDatesTest,AdministratorTeachingTest,ReportServiceTest,AuthenticationTest,ProductionSetupRecoveryTest,UserManagementTest' test
.\mvnw.cmd -B '-Dtest=PreDistributionUiTest' '-Dwadahouse.consolidationUiTest=true' test
.\mvnw.cmd -B '-Dtest=InitialSetupUiTest' '-Dwadahouse.setupUiTest=true' test
.\mvnw.cmd -B '-Dtest=AccountProfileUiTest' '-Dwadahouse.accountUiTest=true' test
.\mvnw.cmd -B '-Dtest=AcademySettingsUiTest' '-Dwadahouse.settingsUiTest=true' test
.\mvnw.cmd -B -DskipTests package
.\verification\Start-ProductionSandbox.ps1
# Para retomar: usar exatamente o diretório informado pelo script, sem recriar dados.
.\verification\Start-ProductionSandbox.ps1 -Resume -DataDirectory 'C:\caminho\da\homologacao-existente'
```

As demais propriedades de opt-in e perfis unit/integration/concurrency permanecem
no README e nos guias existentes. JavaFX sempre em invocações separadas.

</details>
