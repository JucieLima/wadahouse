# Telas FXML

Os layouts ficam em `src/main/resources/fxml`. Os controllers em
`src/main/java/br/com/wadahouse/controller` coordenam eventos, permissões,
formatação de valores e chamadas aos serviços. As classes `*View` são pontos de
carregamento, sem montagem de formulários ou tabelas em Java.

| Tela | FXML | Controller |
| --- | --- | --- |
| Login | `login.fxml` | `LoginController` |
| Janela e menu lateral | `main-window.fxml` | `MainController` |
| Minha conta | `account.fxml` | `AccountController` |
| Usuários | `users.fxml` | `UserManagementController` |
| Alunos | `students.fxml` | `StudentController` |
| Biometria e inventário do aparelho | `student-biometrics.fxml` | `StudentBiometricController` |
| Turmas, professores, horários, matrículas e programação | `training-classes.fxml` | `TrainingClassController` |
| Aulas e frequência | `training-sessions.fxml` | `TrainingSessionController` |
| Monitor de frequência biométrica | `biometric-monitor.fxml` | `BiometricMonitorController` |
| Dashboard operacional | `dashboard.fxml` | `DashboardController` |
| Conteúdo inicial de Planos | `components/placeholder-card.fxml` | `PlaceholderController` |
| Detalhes expansíveis dos alertas biométricos | `components/diagnostic-details.fxml` | Sem controller |

## Edição no Scene Builder

Abra o FXML correspondente. Espaçamentos, textos fixos, colunas, larguras,
agrupamentos, ícones e classes CSS estão declarados no próprio layout. As raízes
referenciam o tema em `src/main/resources/css/theme.css`, inclusive para a
visualização isolada. Preserve os caminhos relativos ao mover arquivos.

Os layouts que usam `FontIcon` precisam dos JARs de `ikonli-javafx`, `ikonli-core`
e `ikonli-materialdesign2-pack` disponíveis na biblioteca do Scene Builder. São
as dependências já declaradas no `pom.xml`; não é necessário adicionar outra
biblioteca ao projeto. Use os JARs individuais do repositório Maven, pois o JAR
executável Spring Boot armazena suas dependências internamente.

Preserve os `fx:id`, o `fx:controller` e os métodos `onAction` ao personalizar o
visual. Os `id` também são usados pelo CSS e pelos testes gráficos. A prévia do
editor não executa consultas, autenticação ou operações do leitor: dados,
permissões, preenchimento das listas e valores calculados aparecem ao executar
a aplicação.

As colunas são declaradas em FXML; os controllers apenas associam os valores e
as fábricas de células necessárias, como os checkboxes dos horários. As listas
de domínio e o autocomplete continuam configurados no controller.

## Componentes e carregamento

`students.fxml` inclui `student-biometrics.fxml` com `fx:include`. O FXMLLoader
usa a fábrica de controllers do Spring e injeta o controller da seção no
`StudentController`. Isso permite editar a biometria separadamente, mantendo a
seleção de aluno e o bloqueio dos demais controles durante a captura. A seção
fica oculta para perfis sem permissão de gestão biométrica.

O cartão em `components/placeholder-card.fxml` permanece na página Planos. Os textos vêm de `NavigationPage`. O campo de detalhes dos alertas
biométricos também tem um layout reutilizável em `components`.

Os carregadores criam uma árvore visual e um controller por abertura. Controllers
recebem os serviços por construtor; não precisam de construtor vazio para o
Scene Builder. Caixas de diálogo padrão (`Alert`) continuam usando a API JavaFX,
com mensagens e confirmações definidas conforme a operação.

## Máscaras declarativas

Os campos de início e fim dos horários são componentes `MaskedTextField`:

```xml
<?import br.com.wadahouse.view.MaskedTextField?>
<MaskedTextField fx:id="start" id="class-start" mask="##:##"
                 promptText="HH:mm" prefWidth="110" maxWidth="110" />
```

O componente mantém a API `mask`, `plainText` e `placeholder` da classe fornecida,
adaptada ao pacote do WadaHouse. Usa TextFormatter para preservar o histórico de
edição do JavaFX, sem instalar formatadores nos controllers. `TimeTextField` foi
removido. Campos vazios continuam vazios; posições incompletas aparecem com `_`
após iniciar o preenchimento. A validação de horas completas, faixa 00–23/00–59
e ordem início/fim permanece separada da máscara.

| Símbolo | Aceita |
| --- | --- |
| `#` | Dígito de 0 a 9 |
| `?` | Letra |
| `U` / `L` | Letra convertida para maiúscula / minúscula |
| `A` | Letra ou dígito |
| `H` | Dígito hexadecimal |
| `*` | Qualquer caractere, exceto o reservado ao placeholder |
| `'` | Escapa o próximo caractere como literal |

Outros caracteres são literais. Por exemplo, `###.###-#` formata sete dígitos
como `123.456-7`. `getText()` fornece o valor formatado; `getPlainText()` e
`plainTextProperty()` fornecem o conteúdo sem literais e placeholders. O campo
aceita preenchimento programático bruto ou já formatado e edição por teclado.
Colagens com caracteres inválidos ou excesso de conteúdo são recusadas por inteiro.

Para a prévia, execute `./mvnw.cmd -B -DskipTests package` e importe na biblioteca
do Scene Builder o JAR `target/wadahouse-0.1.0-SNAPSHOT-scene-builder-components.jar`.
Ele contém os componentes de máscara, telefone e senha, seus FXMLs e auxiliares,
sem dependência Spring.
Use um Scene Builder com runtime compatível com Java 21, versão de compilação
do componente.
Os JARs do Ikonli citados acima continuam necessários nas telas com ícones.
O executável principal mantém seu nome habitual.

Datas continuam como DatePicker. Nomes, buscas e outros campos de
formato variável mantêm seu comportamento. No perfil, `PhoneInput` oferece máscaras
brasileiras e uma alternativa livre para formatos legados/internacionais, sem
eliminar números existentes. O autocomplete continua ligado
ao ComboBox declarado no FXML.

## Verificação

Compile e execute a suíte geral com `./mvnw.cmd -B verify`. Execute cada teste
gráfico em um processo Maven separado, conforme o README. Os testes de navegação,
turmas, biometria, autocomplete e máscaras cobrem o carregamento e os comportamentos das
telas convertidas, usando banco temporário e leitor simulado apenas nos testes.

## Aulas e Frequência

`training-sessions.fxml` contém três abas e a página contextual de gestão da fase
4.2, aberta pela coluna Gestão de cada aula. Os horários avulsos
usam MaskedTextField com `mask="##:##"`, datas usam DatePicker e os alunos usam o
mesmo autocomplete. `TrainingSessionView` fornece um controller por abertura.
Os serviços não consultam o leitor. Consulte o relatório da fase 4.2 para regras,
permissões e o teste gráfico `TrainingSessionUiTest`.

O botão Gerenciar da tabela usa `components/session-management-cell.fxml` e a
célula `TrainingSessionManagementCell`. A página `managementPage` fica inicialmente
com `visible=false` e `managed=false`; o controller a abre por linha, criação ou
reposição e oferece Voltar ao calendário. Não há uma aba de gestão navegável.


## Monitor biométrico

`biometric-monitor.fxml` declara os controles de leitor, seleção de aula fixa,
resolução automática, ciclo de vida, resultado destacado e detalhes administrativos
recolhidos. `BiometricMonitorView` cria árvore/controller por abertura. A página
usa ScrollPane, FlowPane e cartões do tema, com teclado e mensagens textuais.
A configuração da aula também usa TitledPane e recolhe ao iniciar, mantendo o
resultado visível em janelas menores; ao parar, ela pode ser expandida novamente.
O botão **Monitor biométrico** em Aulas e Frequência só aparece para quem possui
MANAGE_BIOMETRICS e RECORD_ATTENDANCE. O retorno e as outras rotas param o monitor;
callbacks de páginas encerradas são descartados. Não há loop nativo na thread FX.
Consulte `phase4-3-biometric-attendance.md` e o opt-in `BiometricMonitorUiTest`.

## Configurações da Academia

`academy-settings.fxml` declara o formulário completo, a prévia, os placeholders,
os botões e os dias de funcionamento. `AcademySettingsView` fornece uma árvore e
um controller novos por abertura. Não há WebView nem HTML em execução.
A máscara de CNPJ `AA.AAA.AAA/AAAA-##` aceita formatos numéricos/alfanuméricos;
a validação de dígitos permanece no serviço. CEP e horários usam MaskedTextField,
telefones usam PhoneInput, datas usam DatePicker e ícones usam Ikonli.

Para validar manualmente no Scene Builder: gere os artefatos com
`.\mvnw.cmd -B -DskipTests package`, substitua o JAR de componentes anterior pelo
`target/wadahouse-0.1.0-SNAPSHOT-scene-builder-components.jar` e mantenha os JARs
Ikonli indicados neste guia. Abra `src/main/resources/fxml/academy-settings.fxml`
com um Scene Builder compatível com Java 21. Confira o tema, os componentes, os
handlers e a ausência de recursos não encontrados. A interação com serviços
Spring só funciona na aplicação, não na prévia estática do Scene Builder.
A aprovação pelo FXMLLoader e a inspeção do JAR não substituem esta validação
manual; o editor Scene Builder não foi operado nesta entrega.


## Dashboard operacional V1

`dashboard.fxml` declara cabeçalho, atalhos, quatro KPIs, gráfico JavaFX, faixas,
agenda, atividades, placeholders e estados de erro/carregamento. As linhas de
faixa, aula e atividade ficam em `components/dashboard-*-row.fxml`, cada uma com
controller próprio. O controller principal só popula séries e listas/linhas,
coordena eventos e ajusta as restrições dos grids conforme a largura.

`DashboardView` fornece um controller e árvore por abertura. O `MainController`
reutiliza suas rotas e descarta o controller anterior ao trocar o conteúdo, sair
ou fechar. A abertura de aula pelo painel usa **Abrir calendário**, pois não há
rota de aula individual no mecanismo atual; a gestão permanece na própria linha
da tela Aulas e Frequência.

Todos os novos controles são JavaFX padrão ou Ikonli já existente, sem novos
componentes na biblioteca do Scene Builder. Importe os JARs Ikonli descritos
acima, abra `dashboard.fxml` e os três FXMLs de linhas com Java 21 compatível.
A prévia do editor não consulta o banco nem executa autenticação. O editor Scene
Builder não foi operado nesta entrega; a integridade foi verificada pelo
FXMLLoader nos testes e pela conferência dos recursos empacotados.


### Marca intercambiável

O mesmo JAR de componentes inclui `BrandMark`, `VisualTheme`, seu FXML e as
imagens oficiais. O componente declara o conteúdo em FXML e não depende do Spring
para ser aberto no Scene Builder. O preview isolado mostra o símbolo original;
na aplicação, `ThemeManager` coordena a identidade selecionada. `originalExtent`
define o espaço do símbolo e `themeExtent` o espaço da logo cadastrada, em ambos
os temas. As imagens usam
`preserveRatio`, sem viewport ou recorte. Não importar o executável Spring Boot
como biblioteca de componentes.
