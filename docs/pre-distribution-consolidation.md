# Consolidação da segurança de acesso, refinamento visual e correções de homologação pré-distribuição do WadaHouse.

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
