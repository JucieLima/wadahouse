# Diretrizes visuais adotadas — WadaHouse

> A versão atual oferece Kimura Wada como padrão e preserva o tema original.
> Consulte [Identidades visuais](visual-themes.md) para arquitetura, seleção e paleta.
> As decisões anteriores abaixo documentam o tema original e os fluxos preservados.

A referência é o conjunto Stitch entregue para Minha conta (`screen 1–5.png`,
`code 1–5.html` e `DESIGN 1.md`). Os protótipos orientam hierarquia, cartões,
estados e interação. Seus textos, métricas, verificações e integrações são exemplos,
não funcionalidades existentes. O estilo foi adaptado ao JavaFX e à navegação atual.

| Elemento | Decisão aplicada |
| --- | --- |
| Navegação | Barra lateral existente, azul `#142238`; sem reorganizar módulos |
| Fundo | Cinza claro `#f3f5f9` |
| Cartões | Branco, borda `#e0e5ed`, raio 12, preenchimento 24 |
| Ação principal | Verde-petróleo `#006a65`, texto branco; hover `#00544f` |
| Texto | Títulos `#17243a`; secundário `#475569` |
| Erro | Texto `#a51620`, fundo `#fff1f2`, mensagem e foco no campo |
| Sucesso | Texto `#006748`, fundo `#ecfdf5`, descrição após confirmação |
| Tipografia | Segoe UI / Noto Sans já utilizadas; sem baixar Inter remotamente |
| Escala | Título de perfil 23; seções 18; campos 14; ajuda 12 px |
| Espaçamento | Seções 18, cartões 24, colunas 20, campos 16 px |
| Formulários | Duas colunas; uma coluna quando a área da página tem menos de 760 px |

Os seletores `.account-*` em `css/theme.css` limitam a mudança ao perfil. Evitar
estilos inline e a criação de telas completas em Java. Estados condicionais alteram
`visible` e `managed` juntos. A posição responsiva muda apenas as restrições dos
GridPanes declarados no FXML. Os botões ficam no fluxo da rolagem, sem cobrir campos.

`PasswordInput` e `PhoneInput` são componentes com estrutura em FXML. As máscaras
ficam declaradas nos próprios arquivos: CEP `#####-###`, celular `(##) #####-####`,
fixo `(##) ####-####`. Outro formato/internacional usa campo livre com validação
de 7–15 dígitos, para preservar compatibilidade. Não instalar máscaras no controller.

Interações: iniciar por Dados pessoais; a troca obrigatória de senha abre Segurança
e libera Dados pessoais após sucesso. Salvar e Cancelar têm escopos distintos da
troca de senha. Sair com alterações oferece permanecer, descartar ou salvar e sair;
campos de senha pendentes precisam ser concluídos ou limpos antes deste último.
Não reproduzir indicadores de força com requisitos diferentes da política vigente.

Manter rótulos, foco de teclado e mensagens textuais junto aos campos. Resumos de
erro devem permitir alcançar o primeiro campo inválido. Não esconder erros atrás
de botões desativados. Uma tarefa em andamento bloqueia ações concorrentes e tem
indicador de carregamento. Confirmar resultados somente após a operação terminar.

Nas próximas telas, revisar hierarquia, contexto das ações, convenções de desktop,
estados completos, proteção de edições e resolução disponível antes da entrega.


## Gestão de alunos e biometria

O cabeçalho de contexto fica fixo acima da área de trabalho rolável. Listagem e
conteúdo da aba ativa compartilham essa rolagem, permitindo tabelas com cinco linhas
completas também em 1366×768. Nome
completo tem destaque; faixa/situação são secundárias. Alternar abas conserva o
formulário e seu rascunho. O inventário e as notificações são explicitamente globais.
Ações de vínculos/templates ficam nas linhas, com ícone e texto. A captura usa
modal FXML: quatro indicadores com cor e texto derivados dos eventos reais,
distinguindo capturas validadas de persistência confirmada. Estilos em `base.css`
usam tokens compartilhados dos temas. Consulte o relatório de refatoração de 05/12/2026.

## Configurações da Academia

`academy-settings.fxml` reutiliza cartões, máscaras, telefone, tipografia e cores
de Minha conta. A identidade aparece no topo, seguida de identificação, endereço,
contatos e dois cartões para funcionamento/preferências. O resumo é sempre uma
prévia, identificado por texto; a data de atualização refere-se ao último commit.

Os erros são progressivos após concluir a edição; ao salvar, o formulário inteiro
é validado, com contagem real por seção e atalho ao primeiro erro. Salvar permanece
acionável quando há um rascunho inválido, para que o usuário possa descobrir os
erros. O rodapé acompanha a rolagem e não cobre campos. Abaixo de 760 px úteis,
os grids ficam com uma coluna; os horários também se reorganizam conforme a
largura do próprio cartão. Os seletores `.academy-*` complementam o tema sem
alterar outras telas. Não copiar marcadores de matriz, sincronização, certificados
ou estados de hardware dos HTMLs de referência.

O cartão **Segurança biométrica**, antes do leitor, usa a mesma hierarquia e ações
em FlowPane para permitir quebra de linha. Exibe estado textual e caminho, nunca
conteúdo da chave. Inicialização explícita tem confirmação e bloqueio por evidência;
localização usa seletor nativo e validação em segundo plano. Essas ações são salvas
separadamente dos dados institucionais e preservam seu rascunho. A seção só fica
visível e gerenciada para quem possui as duas permissões exigidas, sem consultas
restritas quando oculta. A navegação aguarda a operação criptográfica terminar.


## Interface principal e Dashboard

A referência prioritária é a adaptação manual `design/dashboard/dashboard.fxml`,
com a identidade de `css/wada_house.css`. O HTML e a imagem anteriores são
complementares. O tema importa essa folha; os estilos recorrentes do painel e do
shell ficam centralizados nela, sem seletores de protótipo inativos.

Menu de 225 px, azul `#142238`; seleção `#1d2e49` com borda esquerda `#1e827c`.
Minha conta, Configurações e Sair ficam na base. Cabeçalho branco compacto com
usuário/perfil e breadcrumb funcional, sem usar histórico. Categorias sem página
própria são texto; destinos anteriores usam botões acessíveis. Contextos de aluno,
abas de turmas e gestão de aula publicam eventos para o cabeçalho compartilhado.
O retorno respeita as proteções de edição existentes e o rascunho de alunos.

A identificação inteira do usuário é um botão acessível por teclado, preservando
nome e função. Foto de 34 px com recorte circular central, proporção preservada e
ícone alternativo. O ContextMenu nativo alinha à direita abaixo do perfil, com
Minha Conta e Sair; fechamento por seleção, clique externo ou Esc. Estilos
`.shell-profile-button` e `.profile-menu` ficam no tema compartilhado. A consulta
da foto usa `AccountProfileService` em segundo plano e descarta resultados de
sessões encerradas; o sucesso da troca em Minha Conta notifica o cabeçalho.

Cartões brancos com raio 5, borda `#ededed`, preenchimento 12; títulos de 16/14 px
e números de 29 px. Quatro colunas a partir de 820 px úteis, duas entre 540–819 px,
uma abaixo disso. Gráfico e agenda ficam lado a lado a partir de 820 px úteis;
abaixo, empilham. O cabeçalho mantém título/saudação e ações na mesma linha;
atualização somente por ícone, com Tooltip e horário da última leitura,
imediatamente antes da matrícula. Ambos os botões têm 36 px de altura.

Atalhos de 66 px com caixa de ícone de 40 px, título e descrição; os quatro
fundos usam as cores do pedido de refinamento. Indicadores de 132 px com ícone
no canto superior direito e seta na base; detalhes adicionais ficam em Tooltips.

AreaChart com ToggleButtons segmentados de 7/30/90 dias (30 inicialmente e
sempre um selecionado), lacunas históricas preservadas, sem metas ou
estimativas. Distribuição por faixa usa barras, faixa visual, nome e contagem.
Avisos e pendências aparecem somente após consulta real, ou com mensagem de
indisponibilidade; a ausência de avisos não recebe um cartão vazio. Conteúdo
restrito permanece fora do layout. O X do aviso só o oculta nesta abertura;
uma nova ocorrência (identificação, aviso ou conteúdo alterado) o reapresenta.
Fechar não resolve pendências. `managed` acompanha `visible` por binding.
A agenda preserva rolagem própria.

O rodapé consulta SQLite em segundo plano e apresenta o snapshot passivo do
monitor, sem abrir ou reservar o equipamento. Versão vem do `build-info` Maven.
Hardware sem captura ativa não é anunciado como conectado. Telemetria biométrica
exige as permissões operacionais, com texto de acesso restrito nos outros perfis.

Diferenças necessárias em relação ao FXML manual: controles JavaFX acionáveis,
AreaChart e barras por faixa substituem os gráficos experimentais; placeholders,
valores fixos e aviso fictício foram substituídos pelos serviços existentes.
Os FXMLs de produção usam JavaFX 21 e recursos relativos, editáveis no Scene Builder.

## Monitor de frequência biométrica

O monitor usa os cartões, cores e fonte locais, sem protótipo específico aprovado.
O resultado textual tem 28 px e o nome 24 px; detalhes técnicos do leitor ficam
recolhidos na área administrativa. Botões do ciclo de vida usam FlowPane, com
rolagem vertical externa e seleção de aula na própria página. Estados e recusas
sempre possuem texto, sem depender de cor. Consulte o guia da fase 4.3 para validação.

## Automação e terminal — fase 4.4

O Dashboard recebe um cartão operacional com estado textual do leitor, notificações, acesso direto à gestão da aula e atribuição de identificações pendentes. A justificativa em edição impede descarte silencioso na navegação. Atualizações de leitura não bloqueiam a troca de página.

O terminal usa FXML próprio, fundo cinza, texto azul/verde-petróleo e tipografia local. Não há modalidade nem controles acadêmicos no visor do aluno. Resultados confirmados são apresentados em ordem, com retorno à espera; indisponibilidade sempre possui texto. A Stage acompanha as áreas visuais dos monitores, sem modo exclusivo de tela cheia.


## Refinamento de aulas e notificações — 29/11/2026

A gestão individual de aula usa a página contextual, sem aba de frequência.
O cabeçalho da listagem e os filtros ficam recolhidos durante a gestão, liberando
espaço para a chamada e preservando os filtros ao voltar. Presença usa dois
RadioButtons por linha; ambos desmarcados indicam que não houve uma decisão.
A justificativa usa DialogPane e conteúdo declarados em FXML, com validação local.
Reposição e criação extraordinária possuem formulários e campos independentes.

A seção biométrica de Alunos prioriza a tabela de notificações. As operações
existentes do leitor ficam no painel expansível **Gerenciar digitais e conferir
leitor**, dentro do formulário do aluno, imediatamente abaixo dos botões Salvar,
Novo aluno e Inativar. As listas textuais de reconciliação foram removidas: as
ocorrências ficam somente na tabela de notificações e em seus detalhes. Os
controles operacionais e as orientações de captura foram preservados. A referência
`design/alunos/alunos.fxml` foi mantida intacta. A tabela nova corresponde ao
refinamento solicitado, sem recriar o shell do protótipo dentro da página.
As colunas novas usam redimensionamento restrito para evitar rolagem horizontal.
O CSS global cobre texto, labels, ícones, botões e controles das linhas selecionadas,
inclusive quando o foco está em outro componente.


## Logo institucional como marca do aplicativo

A logo salva em Configurações também identifica login, menu, terminal e janelas,
independentemente do tema. A prévia não muda a aplicação antes do salvamento.
Sem logo, o componente `BrandMark` mostra o símbolo branco em verde no tema
original e em vermelho no Kimura. Logos retangulares preservam a proporção nas
páginas e recebem margens transparentes no ícone nativo quadrado. Remover e salvar
restaura o símbolo em todas as janelas abertas, sem interferir nos rascunhos.


## Componentes e medidas compartilhadas — dezembro de 2026

`css/controls.css` concentra medidas e estados, aplicado após a paleta pelo
`ThemeManager` e importado por `base.css` para as views isoladas. Os dois temas
compartilham a geometria, mantendo suas cores. Medidas em pixels lógicos JavaFX;
a escala do monitor pode arredondar a dimensão efetiva para o pixel físico.

| Componente | Altura / convenção |
| --- | --- |
| Button, TextField, PasswordField, ComboBox, DatePicker, MenuButton, SplitMenuButton | 40 px, borda de 1 px, raio 7 px |
| `.compact-button`, ações dentro de tabelas | 32 px, texto 13 px, preenchimento horizontal 9 px |
| `.icon-button`, `.table-action`, atualizar painel | 32 px; ícone com nome acessível ou tooltip |
| Navegação lateral | 40 px, fundo próprio da identidade e marcador de seleção preservados |
| Breadcrumb / link de indicador / perfil | 24 / 28 / 38 px, exceções pela função de navegação |
| Atalhos do painel | 66 px, título e descrição existentes |
| TableView | linha 42 px, cabeçalho 40 px; altura conforme conteúdo, até cinco linhas |

Variantes: `.primary-button` para a ação principal, `.secondary-button` para ação
alternativa com borda da identidade, `.neutral-button` e botão sem variante para
ações comuns, `.destructive-button` para exclusões. Cada variante distingue hover,
pressionado, foco e desabilitado. Hover desabilitado preserva a aparência inativa.
O foco tem borda cinza estável; abas usam fundo discreto e título sublinhado quando
recebem foco, além do marcador da aba selecionada. Não remover foco de teclado.
Links dos indicadores do painel usam sublinhado para foco, sem borda. O hover
preserva o fundo e o sublinhado existentes e recua somente o conteúdo em 5 px,
sem alterar as dimensões do botão ou do cartão. Rótulo e seta ficam centralizados
verticalmente, nas extremidades opostas da área clicável.

Células de tabela compartilham 10 px de padding horizontal com os títulos;
o padding vertical e os alinhamentos específicos permanecem preservados. No
Kimura, itens preenchidos dos popups de ComboBox usam fundo vermelho escuro e
texto branco em hover, seleção e foco, sem afetar o ComboBox fechado. O ícone
decorativo do perfil usa branco com opacidade 0,65 somente nessa identidade.

As tabelas FXML usam `.content-table`. `ContentSizing` mede o cabeçalho, os insets,
a escala e a barra horizontal real, reservando de uma a cinco linhas; excedentes
rolam internamente. Tabelas vazias continuam com placeholder legível. Não fixar
alturas concorrentes nos controllers. `.content-tabs` dimensiona o TabPane pela aba
ativa; adicionar conteúdo em outra aba não cria espaço vazio na atual.

No cadastro, 100% significa quatro capturas aceitas. A barra e os indicadores são
verdes mesmo se a gravação falhar; somente `completed()` apresenta o ícone de
sucesso e transforma Fechar em ação primária. Continuar e Reiniciar ficam inativos.
Consulte [a entrega e as evidências](ui-design-system-standardization-delivery.md).

### Refinamento de acabamento visual e consistência dos componentes — 06/12/2026

12 testes aprovados: `AccountProfileServiceTest` (9), `ThemeUiTest` (1),
`ControlStyleUiTest` (1) e `AccountProfileUiTest` (1). Cada teste JavaFX foi
executado em invocação própria, com o respectivo opt-in:

```powershell
.\mvnw.cmd -B '-Dtest=AccountProfileServiceTest' test
.\mvnw.cmd -B '-Dtest=ThemeUiTest' '-Dwadahouse.themeUiTest=true' test
.\mvnw.cmd -B '-Dtest=ControlStyleUiTest' '-Dwadahouse.controlsUiTest=true' test
.\mvnw.cmd -B '-Dtest=AccountProfileUiTest' '-Dwadahouse.accountUiTest=true' test
.\mvnw.cmd -B -DskipTests package
```

Os dois temas e as medidas dos componentes foram verificados em 1366×768,
1680×900 e 1920×1080. Foram conferidos hover/foco sem borda ou deslocamento nos
indicadores, contraste dos itens do popup, cor do ícone do perfil, padding e
seleção das tabelas, alturas e cinco linhas completas. O teste de perfil também
verificou rolagem, foco e proteção de alterações não salvas nessas resoluções.
As capturas atuais dos dashboards dos dois temas, da galeria de componentes e
do perfil Kimura em 1366×768 foram revisadas visualmente. A revisão não abrange
manualmente todas as telas ou escalas DPI do Windows. Não foram usados dados
operacionais nem hardware real. Logs: `target/visual-finish-*.log`.


## Consolidação pré-distribuição — 06/12/2026

Os protótipos anexados constituem especificação de estrutura, medidas e hierarquia,
com a mesma geometria nos dois temas. A diretriz visual mais recente prevalece.
O assistente usa cartão central de 770 px máximos, cabeçalho institucional escuro,
progresso em três etapas, resumo em duas colunas e navegação no fluxo da rolagem.
As ações do assistente têm 54 px; as três ações de código, 60 px, conforme a referência.
São exceções locais à medida global de 40 px. Não se usam fundos com screenshots.

`PasswordInput`, `PasswordRequirements` e `RecoveryCodePane` centralizam senha,
checklist e apresentação/exportação do código. `AppDialog` usa um único FXML para
informação, sucesso, aviso, erro e confirmação, com fechamento seguro, foco e
identidade real da instalação. Os componentes nativos de arquivo/impressão continuam
responsáveis pela integração com o sistema. Confirmações mantêm a alternativa segura
como padrão; X e Esc nunca aprovam uma operação sensível.

`controls.css` centraliza superfícies editáveis e estados, incluindo as regiões
internas de TextArea. Inputs vazios têm borda e superfície visíveis sem hover.
O foco usa a identidade; erros e sucessos usam vermelho/verde semânticos nos dois
temas. Somente leitura e desabilitado preservam texto legível. Não padronizar TextArea
multilinha com a altura de TextField. `BrazilianDates` concentra conversão estrita
pt-BR; a localização não altera datas civis, ISO ou UTC persistidos.

Usuários separa Nova conta de Editar conta, preserva rascunhos, mostra o contexto
da conta e usa seleção pesquisável por ID estável. O papel Aluno revela o cartão
acadêmico. Campos se reorganizam em uma coluna em áreas estreitas. Os diálogos
seguem o protótipo de 620 px, adaptados à área útil e ao DPI. As medidas referem-se
a pixels lógicos; arredondamentos de um pixel físico são esperados em DPI fracionário.

Veja [resultados, imagens e limitações](pre-distribution-consolidation.md).


## Ajustes da homologação final — 06/12/2026

Usuários acompanha a largura útil do módulo; a referência de 770 px continua
restrita ao assistente inicial. Os campos usam o raio compartilhado de 7 px.
Nome de conta Aluno vinculada é somente leitura, com origem acadêmica indicada.
Nova conta não mantém orientações pertencentes ao estado Editar conta.

AppDialog mantém FXML e decoração própria: Stage transparente, Scene transparente,
recorte arredondado e arraste por coordenadas de tela na barra superior. Centraliza
somente na abertura. As ações são os botões reais do DialogPane, preservando handlers,
IDs e estados, numa FlowPane com largura pelo conteúdo e quebra de linha. Enter,
Esc e X priorizam CANCEL_CLOSE (permanecer na edição), inclusive quando existe uma
alternativa NO para descarte. Não uniformizar larguras à custa de truncar rótulos.

Calendário Kimura usa texto branco nos cabeçalhos/destaques vermelhos, bordas
neutras nos dias comuns e texto secundário nos meses adjacentes. Hoje usa contorno;
a seleção usa preenchimento. A geometria nativa do DatePicker é preservada.
BrazilianDates sincroniza o editor nas alterações programáticas do valor, inclusive
antes da criação da skin; consultas e salvamentos continuam validando texto manual
estritamente, inclusive entrada vazia ou inválida.


### Altura proporcional dos diálogos — 06/12/2026

AppDialog mede o corpo e as linhas de ações na largura efetiva, limita a altura
à área útil do monitor e centraliza depois desse cálculo. A rolagem só aparece
quando o corpo excede a área restante. Foi removido o padding vertical duplicado
do contêiner de conteúdo; margens horizontais e estilos dos botões permanecem.
O raio externo é 8 px, coerente com o recorte e a barra superior.

Validação exclusiva: `AppDialogSizingUiTest`, com
`-Dwadahouse.dialogSizingUiTest=true`; seis cenários nos dois temas, DPI de 125%:
mensagem curta com uma/duas ações, longa, três ações, quebra de ações e excesso
limitado pelo monitor. Não foi executada a suíte consolidada nesta correção.
Capturas locais: `target/dialog-sizing-ui/`; log: `target/dialog-sizing-ui.log`.
