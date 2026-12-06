# Padronização dos componentes visuais — entrega

Entrega de 05/12/2026. Branch `codex/ui-design-system-standardization`.
Base: `8461f2e`; tag de recuperação `checkpoint/pre-ui-standardization-20261205`.
Commit funcional: `2cf5324` — `refactor: standardize desktop controls and refine biometric presentation`.
Relatório e imagens: commit documental subsequente, `docs: record UI standardization delivery and evidence`.
A branch principal não foi alterada. Não houve teste físico nem acesso aos dados operacionais.

## Resultado e causas

Os controles convencionais compartilham dimensões e estados em `css/controls.css`.
O `ThemeManager` aplica esse arquivo após a paleta; `base.css` também o importa no
início, conforme a sintaxe do JavaFX, para as views isoladas e o Scene Builder.

As inconsistências vinham de estilos locais de campos sem equivalentes para os
botões nativos, preenchimentos diferentes, alturas antigas de 30/36 px e foco
vermelho definido pelo Kimura. A listagem de alunos tinha limite de 170 px; os
cálculos biométricos desconsideravam parte do cabeçalho e das barras de rolagem.

Foram centralizadas as variantes primária, secundária, neutra, destrutiva,
compacta e de ícone, com hover, pressionado, foco e desabilitado. O desabilitado
mantém sua aparência ao passar o mouse. A navegação lateral conserva cores,
alinhamento e marcador próprios; não recebeu o fundo dos botões de formulário.
O foco cinza usa a mesma borda, sem sombra que altere os limites usados para
ancorar menus. Abas distinguem seleção, hover e foco por marcador, fundo e sublinhado.

## Medidas adotadas e observadas

Medidas em pixels lógicos JavaFX. Resultados da execução neste ambiente:

| Componente | Padrão | Medida observada |
| --- | --- | --- |
| Button, TextField, PasswordField, ComboBox, DatePicker, MenuButton e SplitMenuButton | 40 px | 40 px nos dois temas e três tamanhos |
| Ações compactas / ações nas linhas | 32 px | 32 px |
| Linha de tabela | 42 px | 42 px |
| Cabeçalho de tabela | 40 px | 40 px |
| Tabela com zero ou um registro | uma linha para conteúdo/placeholder | cerca de 89,6 px |
| Tabela com cinco ou nove registros | cinco linhas completas e rolagem interna para excedentes | cerca de 258,4 px |

A medida da tabela inclui bordas, margem de segurança, arredondamento da escala e,
quando presente, barra horizontal. O teste com nove registros comprova que a altura
não cresce indefinidamente. [Medições completas](images/ui-design-system-standardization/measurements.csv).

Exceções por função: ícones 32 px, navegação lateral 40 px, breadcrumbs 24 px,
links de indicadores 28 px, menu do perfil 38 px e atalhos com título/descrição 66 px.
Os editores internos de ComboBox/DatePicker usam a área interna do controle de 40 px.

## Alunos, tabelas e rolagem

Pesquisa, filtro e Pesquisar têm 40 px e alinhamento comum; o botão ganhou ícone de
lupa. O seletor de dedo alinha com Cadastrar nova digital pela base da linha, sem
incluir a altura do rótulo no alinhamento do botão.

O cabeçalho do aluno fica fixo acima de uma área de trabalho rolável. Listagem,
abas e conteúdo participam dessa rolagem, permitindo acessar cinco linhas completas
por tabela em 1366×768. As quatro tabelas não precisam caber simultaneamente na tela.
A aba ativa determina a altura do TabPane, evitando espaço reservado pelas demais.
Expandir o inventário atualiza a altura e permite rolar até o fim. Isso foi verificado
comparando a tabela inteira com os limites reais do viewport, não apenas sua altura.

Nome, faixa e situação continuam visíveis ao rolar e alternar abas. Seleção e
rascunho preservam a mesma árvore e os mesmos controllers. Confirmações de descarte,
permissões e ações ligadas ao registro permanecem no fluxo existente.

Todas as TableViews convencionais de Alunos, Usuários, Turmas e Horários e Aulas e
Frequência usam `.content-table` e o dimensionamento compartilhado `ContentSizing`.
As tabelas com poucos registros encolhem; excedentes rolam dentro da tabela.

![Alunos: busca alinhada, cinco registros e contexto fixo](images/ui-design-system-standardization/students.png)

![Inventário: cinco registros completos com contexto preservado](images/ui-design-system-standardization/inventory.png)

[Notificações com cinco registros no tema original](images/ui-design-system-standardization/notifications-original.png).
[Cinco linhas de digitais do aluno](images/ui-design-system-standardization/fingerprints-render-fixture.png):
esta última é uma fixture exclusivamente visual, repetindo uma linha em memória;
não representa cinco digitais ou vínculos criados no banco/equipamento.

## Cadastro biométrico

Os botões têm 40 px e ficam alinhados à direita. Foram reduzidos espaçamento,
reserva vazia da mensagem e altura da janela: cadastro gerenciado de 690 para
610 px; convencional de 450 para 420 px. As mensagens continuam com quebra de linha.

Barra verde arredondada e quatro indicadores acompanham somente capturas aceitas.
100% continua significando quatro capturas validadas. Na gravação, permanece a
orientação para aguardar. Após confirmação definitiva, Cadastro concluído recebe
texto e ícone verdes; Fechar torna-se primário e recebe foco discreto. Continuar e
Reiniciar permanecem inativos. Na falha, os quatro indicadores e a barra conservam
o progresso, com Cadastro não concluído e mensagem contextual; Fechar fica neutro.

![Persistência confirmada: sucesso semântico e Fechar primário](images/ui-design-system-standardization/modal-success.png)

![Falha posterior às quatro capturas: progresso preservado sem sucesso definitivo](images/ui-design-system-standardization/modal-pending.png)

[Galeria de controles Kimura](images/ui-design-system-standardization/controls-kimura.png) ·
[Galeria de controles Original](images/ui-design-system-standardization/controls-original.png).
As galerias são fixtures FXML de teste, não novas telas do produto.

## Verificação visual e funcional

| Tema | Janela | Controles/estados | Alunos, inventário e notificações | Modal 0–4, sucesso e falha |
| --- | --- | --- | --- | --- |
| Kimura | 1366×768 | aprovado | aprovado | aprovado |
| Kimura | 1680×900 | aprovado | aprovado | aprovado |
| Kimura | 1920×1080 | aprovado | aprovado | aprovado |
| Original | 1366×768 | aprovado | aprovado | aprovado |
| Original | 1680×900 | aprovado | aprovado | aprovado |
| Original | 1920×1080 | aprovado | aprovado | aprovado |

`ControlStyleUiTest` mede os controles após CSS/layout, verifica estados por
pseudo-classes reais do JavaFX, linhas inteiras dentro do clip da tabela, diferentes
contagens, views isoladas e o modal. Tab, Shift+Tab, Enter e Espaço usam eventos
JavaFX. `ThemeUiTest` também mede os controles das páginas reais e verifica troca de
tema sem recriar a página ou descartar rascunhos.

`StudentBiometricUiTest` percorre cadastro com eventos do leitor mockado, rejeição,
reinício, gravação protegida, conclusão, falha posterior às capturas, cancelamento
convencional, ações das linhas, notificações e resposta atrasada de aluno anterior.
Verifica as quatro tabelas prioritárias com cinco linhas, alinhamento e contexto
fixo durante rolagem. A quinta linha do inventário fica inteiramente visível.

### Testes de interface

Cada teste rodou em uma invocação/JVM separada, com **um teste aprovado em cada**:

| Teste | Propriedade opt-in |
| --- | --- |
| ControlStyleUiTest | wadahouse.controlsUiTest |
| StudentBiometricUiTest | wadahouse.biometricUiTest |
| NavigationUiTest | wadahouse.uiTest |
| TrainingClassUiTest | wadahouse.classesUiTest |
| TrainingSessionUiTest | wadahouse.sessionsUiTest |
| AccountProfileUiTest | wadahouse.accountUiTest |
| AcademySettingsUiTest | wadahouse.settingsUiTest |
| ThemeUiTest | wadahouse.themeUiTest |

Comando por linha: `./mvnw.cmd -B '-Dtest=<Teste>' '-D<propriedade>=true' test`.

### Testes de serviços

**90 testes aprovados**, zero falhas, erros ou ignorados:

| Classe | Testes |
| --- | --- |
| AccountProfileServiceTest | 9 |
| AcademySettingsServiceTest | 10 |
| TrainingAttendanceServiceTest | 30 |
| StudentBiometricServiceTest | 39 |
| BiometricNotificationServiceTest | 2 |

Comando executado:

```powershell
./mvnw.cmd -B '-Dtest=AccountProfileServiceTest,AcademySettingsServiceTest,TrainingAttendanceServiceTest,StudentBiometricServiceTest,BiometricNotificationServiceTest' test
```

Total consolidado: **98 testes aprovados**. As falhas encontradas durante o ajuste
(alinhamento do FlowPane, âncora do menu e atualização da altura do inventário)
foram corrigidas e suas verificações passaram. Não foi executado `verify` geral.
Logs locais: `target/ui-standardization-checks`; XML JUnit: `target/surefire-reports`.
Capturas da matriz completa permanecem em `target/student-biometric-ui` e
`target/control-style-ui`; somente imagens representativas foram versionadas.

### Compilação e executável

`./mvnw.cmd -B -DskipTests compile` e `./mvnw.cmd -B -DskipTests package`: aprovados.
O empacotamento final não executou novamente a suíte.

- Executável: `target/wadahouse-0.1.0-SNAPSHOT.jar`.
- Tamanho: 41372068 bytes.
- SHA-256: `4a44210a7dad856632a1a5d5932e77259a24ceb89d066ef254c3486e45b1e783`.
- JAR de componentes do Scene Builder gerado com o nome padrão.

## Preservação e arquivos

A comparação binária do JAR final com o backup confirmou **183 classes idênticas**
nos pacotes de serviços, repositórios e modelos, incluindo biometria, autorização,
criptografia e notificações, e nas classes de áudio. Os **14 recursos sonoros**
também são idênticos. Nenhuma entrada protegida mudou.

Algoritmo gerenciado, composição/validação, identificação, reservas, transferência
do leitor, SDK, buzzer, persistência, criptografia, reconciliação, permissões,
contexto operacional e classificação de notificações não foram alterados.
As mudanças dos controllers biométricos limitam-se à apresentação e às classes CSS.

| Área | Arquivos alterados/criados |
| --- | --- |
| Estilos | controls.css, base.css, themes/kimura-wada.css |
| Apresentação compartilhada | ThemeManager.java, ContentSizing.java |
| Controllers de apresentação | EnrollmentDialogController.java, StudentBiometricController.java |
| FXML | biometric-enrollment.fxml, student-biometrics.fxml, students.fxml, users.fxml, training-classes.fxml, training-sessions.fxml |
| Regressões | ControlStyleUiTest.java, StudentBiometricUiTest.java, ThemeUiTest.java, fixture control-style-gallery.fxml |
| Documentação | README.md, design-system.md, este relatório e evidências |

O backup anterior está em `verification/restore-points/20261205-ui-standardization`
(não versionado). SHA-256 do JAR anterior: `45f97aaed186307de71d92610bb43238fe0d24a62b8687df515a4f822aa54955`.
`AGENTS.md`, SDK ZIP e pasta SDK preexistentes foram preservados e não entram nos
commits desta entrega. Referências da pasta `design` não foram modificadas.

## Validação física e limites

Nenhum SDK nativo, leitor real, digital, template ou banco operacional foi usado.
Os testes usaram JavaFX real, SQLite/chaves temporários, dados fictícios e mocks.
O ID 900001 nas capturas pertence ao mock; nenhuma operação foi enviada ao equipamento.
A avaliação física positiva relatada pelo operador é contexto anterior, não resultado
desta bateria; nova homologação física permanece separada e assistida.

As resoluções foram verificadas redimensionando janelas no ambiente disponível;
a área útil exclui bordas e título nativos. Não foi alterada a resolução do monitor
nem homologada uma matriz de escalas DPI, sistemas operacionais ou tecnologias
assistivas. A medição e os eventos de teclado são automatizados; não substituem
uma sessão manual nesses ambientes. Não houve publicação, merge ou reinício da
aplicação operacional.
