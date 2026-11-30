# Identidades visuais — WadaHouse / Kimura Wada

## Uso

Em **Configurações → Identidade visual**, ADMIN/DEVELOPER pode escolher:

- **Kimura Wada — Vermelho e preto** (padrão quando não existe preferência).
- **WadaHouse — Tema original**.

A seleção é persistida antes de atualizar as janelas. Não exige reinício, não
recarrega as páginas e não perde campos ou rascunhos. É independente do botão
Salvar configurações da academia. Uma falha na gravação mantém o tema anterior e
exibe orientação; a interface não anuncia sucesso antes da persistência.

A preferência é da instalação: `appearance.properties` em `wadahouse.data-dir`.
Não utiliza nem modifica tabelas, revisões ou dados institucionais do SQLite.
O arquivo é substituído atomicamente quando o sistema de arquivos oferece esse
recurso, com alternativa de substituição comum. Na ausência de preferência, o
padrão é Kimura. Falhas de leitura usam o padrão e são informadas nas configurações.
Com a aplicação fechada, a mesma seleção pode ser recuperada pelo valor
`identity=ORIGINAL` ou `identity=KIMURA_WADA`, sem recompilar.

## Organização

| Arquivo / classe | Responsabilidade |
| --- | --- |
| `css/base.css` | Estrutura, dimensões e tipografia compartilhadas; cores por referências de CSS JavaFX |
| `css/themes/original.css` | Valores originais de azul, verde-petróleo e neutros |
| `css/themes/kimura-wada.css` | Paleta Kimura e tratamentos visuais específicos, sem duplicar layouts |
| `css/theme.css`, `css/wada_house.css` | Fontes anteriores preservadas integralmente como referência; não são sobrescritas |
| `view/ThemeManager` | Coordena a identidade de cenas existentes e futuras, incluindo popups e janelas secundárias |
| `view/AppearancePreferences` | Leitura e gravação da preferência visual local |
| `view/BrandMark` / `fxml/components/brand-mark.fxml` | Exibe a logo institucional salva ou o símbolo branco com a cor do tema, preservando proporções |
| `view/FeedbackTone` | Aplica cores semânticas a resultados já decididos pelo monitor, sem alterar regras |
| `controller/AcademySettingsController` | Seletor administrativo, persistência assíncrona e retorno contextual |

Os tokens públicos `-brand-primary`, `-brand-secondary`, `-brand-tertiary`,
`-brand-neutral`, `-brand-canvas`, `-brand-surface`, `-brand-border`, `-brand-text`,
`-brand-text-secondary`, `-brand-text-muted`, `-brand-inverse` e `-brand-action`
existem nos dois temas. Os tokens `-w-*` preservam os matizes dos componentes
anteriores na folha estrutural, sem espalhar valores hexadecimais em controllers
ou FXML. As cores das faixas são intencionalmente fixas e iguais nas duas identidades.

A seleção acompanha o ciclo de vida das janelas; não troca os objetos Scene,
controllers ou conteúdo da página. `FxmlViews` e o carregador de Alunos registram
cenas criadas diretamente. `MainWindow` também registra o shell gerido pelo Spring.
Menus de contexto, tooltips, diálogos e terminal recebem o mesmo tema ao abrir.

## Paleta e adaptações JavaFX

A referência prioritária é a seção **Semantic Mapping & Architecture** de
`design/dashboard/DESIGN VERMELHO.md`, conforme solicitado, e não o cabeçalho YAML.

| Papel | Kimura |
| --- | --- |
| Primary | `#F20519` |
| Secondary | `#A60311` |
| Tertiary | `#F20530` |
| Neutral Core / texto principal | `#0D0D0D` |
| Canvas | `#F2F2F2` |
| Surface | `#FFFFFF` |
| Border | `#E5E5E5` |
| Texto secundário / muted | `#555555` / `#888888` |

O preenchimento dos botões principais usa `#D90416`, ligeiramente mais escuro que
a marca, para melhorar o contraste dos rótulos brancos pequenos. Hover usa
`#A60311`; foco, ícones e indicadores mantêm o vermelho oficial. Textos pequenos
secundários usam tons mais escuros quando necessário para legibilidade. A seleção
Kimura usa fundo vermelho muito claro, indicador lateral vermelho e texto escuro;
a seleção original continua verde com texto branco, mesmo sem foco.

Sucesso permanece verde; erro e ações destrutivas são vermelhos, com texto/ícone
e tratamento de contorno; alertas são âmbar e informações são azuis. O monitor e
o terminal apenas classificam visualmente os resultados existentes. Não foram
alterados serviços biométricos, captura, frequência, autorização ou auditoria.

As famílias de fonte, espaçamentos, largura do menu e dimensões existentes foram
mantidos. Recursos CSS web não suportados não foram transpostos. O novo seletor
ocupa um cartão próprio; as marcas de login e terminal usam um espaço adequado
para apresentar a composição completa, sem recorte nem distorção. O símbolo de fallback e o espaço reservado para a imagem são os mesmos nos dois
temas; somente as cores do símbolo seguem a identidade selecionada.

A logo institucional persistida em Configurações é a fonte da marca do aplicativo
nos dois temas. Login, menu, terminal e ícones das janelas recebem a mesma logo.
Escolher ou remover uma imagem na prévia não altera a marca global: é necessário
**Salvar configurações**. A atualização é publicada somente depois do commit da
transação; validação recusada, conflito ou rollback mantêm a marca anterior.

Sem logo, o símbolo branco do aplicativo fica em fundo verde no tema original e
vermelho no Kimura. O ícone nativo é renderizado a partir do mesmo componente
FXML. Logos retangulares são acomodadas em um quadrado transparente para os
ícones nativos, sem distorcer a proporção; nas páginas, ImageView mantém a imagem
completa e não usa recorte. Alterações salvas atualizam as janelas já abertas,
inclusive diálogos e terminal, e são respeitadas antes do login após reiniciar.

`AcademySettingsService.applicationLogo()` retorna somente `AcademyLogo` (imagem
e revisão), permitindo a marca pública no login sem expor contatos, endereço ou
campos administrativos. As autorizações das consultas institucionais completas
e do salvamento continuam inalteradas. A revisão também descarta notificações
visuais antigas; a leitura e a gravação no SQLite permanecem fora da thread gráfica.
Não houve migração nem duplicação da logo em outra configuração.

Os recursos fixos Kimura em `img/themes` e os arquivos de referência em `design`
continuam preservados. A marca global usa a logo cadastrada, sem trocar a foto do
perfil. O JAR de componentes do Scene Builder inclui `BrandMark`, seu FXML e a
enumeração; o componente funciona sem iniciar o Spring.

## Recuperação e checkpoint

Versão anterior preservada no commit **`319a54b`** e na tag
**`checkpoint/pre-kimura-wada-20261129`**, incluindo as alterações locais anteriores.
A recuperação visual cotidiana usa o seletor, sem rollback e sem perder melhorias
funcionais futuras. O checkpoint protege código e recursos; não substitui backup
dos dados operacionais. Bancos, credenciais e templates biométricos não foram versionados.

## Verificação

Os testes direcionados usam diretórios temporários e leitor/SDK mockados. A
validação física do equipamento não faz parte desta alteração de apresentação.
A verificação visual considera 1366×768, 1680×900 e 1920×1080; não constitui uma
homologação de todas as escalas DPI ou de temas de alto contraste do Windows.
Os resultados da bateria desta entrega são registrados ao final deste documento.


### Resultados — 29/11/2026

24 testes direcionados aprovados, sem falhas ou testes ignorados nas classes executadas:

| Teste | Aprovados |
| --- | ---: |
| AppearancePreferencesTest | 2 |
| AccountProfileServiceTest | 9 |
| AcademySettingsServiceTest | 8 |
| ThemeUiTest | 1 |
| AccountProfileUiTest | 1 |
| AcademySettingsUiTest | 1 |
| StudentTerminalUiTest | 1 |
| BiometricMonitorUiTest | 1 |

Comandos utilizados (cada teste JavaFX em invocação própria):

```powershell
.\mvnw.cmd -B '-Dtest=AppearancePreferencesTest' test
.\mvnw.cmd -B '-Dtest=AccountProfileServiceTest,AcademySettingsServiceTest' test
.\mvnw.cmd -B '-Dtest=ThemeUiTest' '-Dwadahouse.themeUiTest=true' test
.\mvnw.cmd -B '-Dtest=AccountProfileUiTest' '-Dwadahouse.accountUiTest=true' test
.\mvnw.cmd -B '-Dtest=AcademySettingsUiTest' '-Dwadahouse.settingsUiTest=true' test
.\mvnw.cmd -B '-Dtest=StudentTerminalUiTest' '-Dwadahouse.terminalUiTest=true' test
.\mvnw.cmd -B '-Dtest=BiometricMonitorUiTest' '-Dwadahouse.monitorUiTest=true' test
.\mvnw.cmd -B -DskipTests package
```

`ThemeUiTest` verifica os dois temas nas três resoluções, as onze cores das faixas,
seleção de tabela após perder foco, retenção do rascunho institucional, reinício
com preferência persistida, menus, modais e terminal, inclusive troca de tema com
a janela do terminal já aberta. As capturas dos dashboards foram revisadas.
Os testes existentes cobrem validação e navegação do perfil e configurações,
rolagem e teclado no monitor e o fluxo de sucesso/alerta do terminal. O terminal
confirma presença persistida antes de mostrar sucesso e mantém o monitor ativo
após fechar a janela; nenhum hardware real foi utilizado.

As folhas `theme.css` e `wada_house.css` foram comparadas ao checkpoint e continuam
inalteradas. Não houve duplicação de páginas ou controllers. Não foi executada a
suíte geral `verify`, por não haver alteração das regras operacionais. Os logs
ficam em `target/kimura-*.log`; o executável mantém o nome
`target/wadahouse-0.1.0-SNAPSHOT.jar`.

A primeira execução gráfica encontrou o bloqueio do sandbox ao carregar a DLL
de imagens do JavaFX no cache externo `.openjfx`. A validação foi repetida com a
permissão do cache e passou; não foi necessário alterar o carregador de imagens.

### Logo institucional — 29/11/2026

12 testes direcionados aprovados: `AcademySettingsServiceTest` (9),
`AcademyBrandingUiTest` (1), `ThemeUiTest` (1) e `AcademySettingsUiTest` (1).

```powershell
.\mvnw.cmd -B '-Dtest=AcademySettingsServiceTest' test
.\mvnw.cmd -B '-Dtest=AcademyBrandingUiTest' '-Dwadahouse.brandingUiTest=true' test
.\mvnw.cmd -B '-Dtest=ThemeUiTest' '-Dwadahouse.themeUiTest=true' test
.\mvnw.cmd -B '-Dtest=AcademySettingsUiTest' '-Dwadahouse.settingsUiTest=true' test
.\mvnw.cmd -B -DskipTests package
```

Verificados: prévia sem aplicação global, atualização após persistência,
rollback sem alteração da marca, remoção com retorno ao símbolo nas duas paletas,
logo no login antes da autenticação e após reinício, menu, terminal e ícones de
janelas existentes e novas. Uma imagem retangular confirma proporção preservada e
ícones quadrados com margem transparente. O login foi verificado em 1366×768,
1680×900 e 1920×1080; os testes de temas e configurações também verificam os
layouts afetados. A captura do login foi revisada visualmente.

Usados banco temporário e leitor desabilitado/mockado. Os ícones foram validados
pela API JavaFX; a renderização específica da barra de tarefas do Windows não
teve conferência manual. Nenhum dado operacional ou hardware real foi utilizado.
Logs em `target/academy-branding-*.log`.

### Correção dos ícones nativos — 29/11/2026

O ícone estava presente em `Stage.getIcons()`, mas o snapshot produzia
`INT_ARGB_PRE`, ignorado pelo seletor de ícones nativos do JavaFX. O snapshot é
agora codificado em PNG em memória e decodificado uma única vez por alteração de
logo/tema, fornecendo pixels compatíveis e mantendo transparência e proporção.
Referência: [WindowStage do OpenJFX](https://github.com/openjdk/jfx/blob/jfx21/modules/javafx.graphics/src/main/java/com/sun/javafx/tk/quantum/WindowStage.java).

`AcademyBrandingUiTest` passou a consultar `WM_GETICON` no Windows e desenhar os
ícones pequeno e grande com `DrawIconEx` para verificar seus pixels. A regressão
reproduziu a ausência do ícone nativo antes da correção e passou depois, incluindo
janela principal, terminal, modal, reinício, troca de temas e remoção da logo.
A inspeção nativa usa apenas as janelas temporárias do teste e a dependência JNA
já existente; não adiciona código específico de Windows ao aplicativo.

Executado: `AcademyBrandingUiTest` com `-Dwadahouse.brandingUiTest=true` (1 teste
aprovado); empacotamento com `-DskipTests package`. Logs:
`target/native-icon-before.log`, `target/native-icon-after.log` e
`target/native-icon-package.log`. A verificação nativa substitui a limitação da
validação anterior restrita à lista de ícones JavaFX. Não houve inspeção manual
da barra de tarefas, alteração de atalhos/ícones de arquivos ou uso do leitor real.
Reabrir o aplicativo com o JAR atualizado para carregar a correção.
