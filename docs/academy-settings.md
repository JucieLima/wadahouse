# Entrega — Configurações da Academia

Data: 17/11/2026. Cadastro institucional único, posterior à fase 4.2. Não altera
o funcionamento acadêmico nem implementa a fase 4.3.

## Implementação e referências

A página está no menu **Configurações**, para ADMIN e DEVELOPER. Reúne a
identidade visual, identificação, endereço, contatos, funcionamento habitual e
meta de frequência. A primeira referência (`design/config/screen 1.png` e
`code 1.html`) orientou a organização em cartões, prévia institucional e ações.
A segunda (`screen 2.png` e `code 2.html`) orientou mensagens junto aos campos,
contagem de erros por seção, resumo e acesso ao primeiro erro. Os HTMLs não são
executados nem convertidos para WebView. Foram seguidas as orientações do texto
anexado, preservando FXML, CSS e a arquitetura JavaFX/Spring existente.

A adaptação mantém a barra lateral, tipografia local e tema de Minha conta.
Não reproduz exemplos de matriz/filial, códigos de unidade, sincronização remota,
federação, certificações, chamados de suporte, métricas de memória, RFID ou
biometria. Telefone e e-mail são opcionais, apesar dos asteriscos ilustrativos
da primeira imagem. Apenas o nome é obrigatório. A meta usa campo numérico com
até duas casas decimais, em vez de slider, permitindo preenchimento preciso e
ausência de valor. O rodapé participa da rolagem, sem sobrepor campos.

## Arquivos e responsabilidades

| Arquivo | Responsabilidade |
| --- | --- |
| `model/AcademyData.java` | Campos institucionais e dias habituais; sem identidade de usuário/unidade |
| `repository/AcademySettingsRepository.java` | Esquema aditivo, registro único, SQL e revisão |
| `service/AcademySettingsService.java` | Autorização, transações, validações, imagens e fonte institucional reutilizável |
| `controller/AcademySettingsController.java` | Eventos, prévia, estados, validação progressiva, tarefas e proteção de rascunho |
| `view/AcademySettingsView.java` | Carregamento de uma árvore/controller por abertura |
| `resources/fxml/academy-settings.fxml` | Layout completo, formulários, máscaras, botões, prévia e dias |
| `resources/css/theme.css` | Complementos locais `.academy-*`; reutiliza estilos do perfil |
| `controller/MainController.java` | Integração da página ao mesmo ponto de proteção de navegação, logout e fechamento |
| `resources/fxml/main-window.fxml` | Botão Configurações no menu existente |
| `model/Permission.java` | Permissão `MANAGE_ACADEMY_SETTINGS` |
| `test/.../AcademySettingsServiceTest.java` | Persistência, validação, autorização, logo, concorrência e falhas |
| `test/.../AcademySettingsUiTest.java` | Formulário, prévia, logo, falhas, navegação, permissões e resoluções |
| `AGENTS.md`, `README.md`, `docs/design-system.md`, `docs/fxml-views.md` | Diretrizes, uso, componentes e validação |

Os caminhos Java partem de `src/main/java/br/com/wadahouse`; recursos, de
`src/main`; testes, de `src/test/java/br/com/wadahouse`.

## Persistência, revisão e autorização

`academy_settings` possui chave primária `id`, com `CHECK(id=1)`, para garantir
uma única academia. A inicialização transacional usa `CREATE TABLE IF NOT EXISTS`
e `INSERT ... ON CONFLICT DO NOTHING`. O registro inicial tem campos vazios,
nenhum logotipo, revisão zero e data de atualização nula. Não há dados de exemplo
copiados das imagens, consultas externas ou alteração de bancos existentes.

As colunas guardam os campos institucionais, dias habituais, logotipo PNG em BLOB,
`revision` e `updated_at`. O salvamento atômico atualiza formulário e imagem,
confere a revisão e registra o instante UTC. A interface apresenta esse instante
no fuso acadêmico existente. Uma revisão antiga é recusada com orientação de
recarregamento; falhas não atualizam a data nem descartam o rascunho. Não existem
gravações automáticas por tecla. Campos opcionais podem ser preenchidos ou limpos.

ADMIN e DEVELOPER já recebem todas as permissões no modelo vigente. TEACHER e
STUDENT não recebem `MANAGE_ACADEMY_SETTINGS`; o menu fica invisível e fora do
layout. As operações de carregar, salvar e preparar imagem repetem a autorização
no serviço, inclusive a restrição de troca obrigatória de senha. A sessão é
verificada antes do trabalho e novamente antes da escrita; callbacks não usam
resultados de uma sessão substituída. `institutionalIdentity()` disponibiliza uma
leitura dos dados e do logotipo para módulos com `VIEW_DASHBOARD`, sem adicionar novos
consumidores ou indicadores nesta entrega.

## Campos e validação

| Grupo | Comportamento |
| --- | --- |
| Identificação | Nome obrigatório, até 150 caracteres; nome fantasia 150, razão social 200, responsável 150; fundação opcional, válida e não futura |
| CNPJ | Opcional; máscara FXML, 14 posições e verificação local dos dois dígitos; aceita os formatos numérico e alfanumérico |
| Endereço | CEP opcional de 8 números; logradouro 200, número 20 (aceita s/n), complemento 150, bairro/cidade 100; UF opcional e válida |
| Contatos | Telefones opcionais de 7–15 dígitos, máscaras para fixo/celular e alternativa internacional; e-mail até 254 caracteres com formato válido |
| Presença pública | Site HTTP/HTTPS com host, até 500 caracteres; Instagram como nome do perfil, com ou sem @, até 30 caracteres |
| Funcionamento | Dois horários HH:mm ou ambos vazios; dias selecionáveis; encerramento anterior à abertura representa o dia seguinte; horários iguais representam 24 horas |
| Fuso | Consulta do fuso já utilizado por `AcademicTime`, sem nova configuração concorrente |
| Meta | Opcional, de 0 a 100%, até duas casas decimais; aceita vírgula; nenhum cálculo novo no dashboard |
| Logotipo | PNG/JPG até 5 MB e 12 megapixels; valida conteúdo, reduz para no máximo 512 px no maior lado, preserva proporção e transparência; padrão com ícone/identidade WadaHouse quando ausente |

O CNPJ alfanumérico segue o [manual técnico da Receita Federal/Serpro](https://www.gov.br/receitafederal/pt-br/centrais-de-conteudo/publicacoes/documentos-tecnicos/cnpj/manual-dv-cnpj.pdf):
o cálculo usa módulo 11 e valores ASCII menos 48. O exemplo oficial
`12.ABC.345/01DE-35` compõe a regressão, junto de CNPJs numéricos e DVs inválidos.
Essa verificação de estrutura não consulta nem comprova situação cadastral.

Não há infraestrutura de consulta de CEP no projeto. Foi mantido o preenchimento
manual para evitar uma nova dependência externa; número e complemento não são
substituídos automaticamente. Horários institucionais não reescrevem horários
recorrentes, aulas, matrículas, frequências nem eventos de vigência.

## Fluxos e estados

- Abertura: carrega em tarefa com indicador; nenhum cadastro inicial é anunciado
  como salvo. Falha de carga mostra mensagem e botão para tentar novamente.
- Edição: prévia acompanha nome, razão social, localização e contatos. O estado
  informa alterações pendentes; data e hora continuam referentes ao último commit.
- Validação: campos concluídos recebem orientação contextual; salvar valida tudo,
  atualiza a contagem e indica as seções afetadas. O atalho ao primeiro erro rola
  até o controle e posiciona o foco. Dados inválidos permanecem no formulário.
- Salvar: captura o rascunho, bloqueia ações concorrentes, autoriza e persiste fora
  da thread JavaFX. Só confirma sucesso depois da transação concluída.
- Cancelar: com alterações, pede confirmação e recarrega o cadastro salvo, incluindo
  logotipo. Sem alterações, a ação fica desativada. Cancelar o diálogo mantém a edição.
- Logotipo: seletor nativo, preparação fora da thread gráfica e prévia identificada
  como pendente. Remoção altera apenas o rascunho até salvar. Cancelar restaura o
  logotipo persistido; uma imagem inválida preserva a prévia anterior.
- Navegação: sair para qualquer módulo, Minha conta, Usuários, logout ou fechamento
  passa pelo mesmo `leavePage` do controller principal. Com rascunho, oferece
  **Salvar e continuar**, **Descartar alterações** e **Continuar editando**.
  Falha de validação ou escrita impede a saída. Fechar o diálogo equivale a permanecer.
- Operações malsucedidas usam `UserFeedback` e `AsyncAction`, com mensagens em
  português. Detalhes de SQLite não aparecem para o usuário.

## Verificações e limites

Os testes usam SQLite, contas e imagens temporárias, com leitor desabilitado.
Nenhuma digital, logotipo operacional ou cadastro real é usado para validar código.
Os testes gráficos opt-in são executados separadamente, conforme o projeto.
Resultados e comandos desta entrega são registrados ao final deste documento.

O teste gráfico carrega o FXML em uma árvore real do aplicativo, cobre o callback
de seleção de arquivo e depois reabre a página pelo menu para testar a integração
de navegação. O seletor nativo de arquivos do Windows não é operado automaticamente.
As capturas usam nomes, endereços e logotipo explicitamente de teste.

O Scene Builder não foi operado. O carregamento do FXML pelo FXMLLoader e a
verificação de recursos nos artefatos cobrem sua integridade de execução; para
validar no editor, importe os JARs atualizados de componentes e Ikonli conforme
[fxml-views.md](fxml-views.md), abra o novo FXML e confira a prévia estática.
Não é necessário alterar o JAR de componentes compartilhados nem adicionar
dependências; o empacotamento habitual inclui PhoneInput e MaskedTextField.

## Validação manual

1. Abra o executável padrão com uma conta ADMIN ou DEVELOPER e entre em
   **Configurações**. Se necessário, role o menu lateral para alcançar a opção.
2. Preencha nome e alguns dados opcionais. Confira a prévia e o estado pendente.
   Deixe nome vazio ou informe e-mail/CNPJ inválido; tente salvar, confira erros,
   contagem por seção e o botão para focar o primeiro campo inválido.
3. Corrija e salve; saia e reabra. Reinicie a aplicação e confira os dados.
4. Escolha um PNG/JPG, confira a prévia pendente e salve. Remova o logotipo,
   cancele com confirmação e confira a restauração; depois remova e salve.
   Experimente cancelar o seletor e escolher arquivo inválido ou grande demais.
5. Edite e clique em outro módulo, Minha conta, Sair e fechar a janela. Confira as
   três opções de saída e a preservação dos dados se houver erro ao salvar.
6. Confira abertura 22:00 / encerramento 06:00 e seleção dos dias. A programação
   de turmas e aulas deve permanecer igual. O fuso é informativo nesta página.
7. Verifique rolagem até o rodapé, Tab/Shift+Tab, Space nos dias, Enter nos botões,
   foco visível e ausência de cortes em 1366×768, 1680×900 e 1920×1080.
8. Entre como TEACHER ou STUDENT; a opção Configurações não deve aparecer.

O único item opcional avaliado e não implementado é a consulta externa de CEP.
Não há alterações de dashboard, recursos federativos, múltiplas unidades ou
configurações de dispositivos. A fonte institucional está disponível para uso
futuro por outros módulos, sem exigir essa expansão agora.

## Resultados e comandos executados

| Verificação | Resultado |
| --- | --- |
| `AcademySettingsServiceTest` | Sete testes aprovados; inclui os quatro papéis, persistência após reinício, campos opcionais, logo, revisão, validação e falha SQL |
| `AcademySettingsUiTest` | Aprovado; Tab, Shift+Tab e Space por eventos JavaFX em cada uma das três resoluções, foco no primeiro erro, sessão encerrada e carga de CNPJ/telefone sem formatação sem marcar edição indevida |
| `NavigationUiTest` | Aprovado em invocação separada |
| `AccountProfileUiTest` | Aprovado em invocação separada |
| `verify` | BUILD SUCCESS: 159 descobertos, 151 aprovados, oito gráficos opt-in ignorados; nenhuma falha/erro |
| Empacotamento final | BUILD SUCCESS; executável padrão e JAR de componentes gerados após os últimos ajustes |

A suíte geral inclui os nove testes de `AccountProfileServiceTest` e a regressão
acadêmica. Três dos oito gráficos opt-in foram executados separadamente nesta
entrega: 154 testes distintos aprovados no conjunto. Os cinco gráficos de módulos
não alterados (turmas, aulas, biometria, autocomplete e máscaras) não foram
reexecutados como opt-in. Não houve uso do leitor nem de dados operacionais.

Comandos principais:

```powershell
.\mvnw.cmd -B '-Dtest=AcademySettingsServiceTest' test
.\mvnw.cmd -B '-Dtest=AcademySettingsUiTest' '-Dwadahouse.settingsUiTest=true' test
.\mvnw.cmd -B '-Dtest=NavigationUiTest' '-Dwadahouse.uiTest=true' test
.\mvnw.cmd -B '-Dtest=AccountProfileUiTest' '-Dwadahouse.accountUiTest=true' test
.\mvnw.cmd -B verify
.\mvnw.cmd -B -DskipTests package
```

Na rodada final, somente os processos de compilação/teste receberam limites para
reduzir a pressão de memória do ambiente: `MAVEN_OPTS=-Xms64m -Xmx256m
-XX:ActiveProcessorCount=2` e `-DargLine=-Xmx512m -XX:ActiveProcessorCount=2` nas
invocações de teste/verify. Isso não altera a configuração da aplicação entregue.

Logs: `target/academy-service-tests.log`, `academy-ui-tests.log`,
`academy-ui-final.log`, `academy-navigation-tests.log`,
`academy-profile-ui-tests.log`, `academy-verify.log` e `academy-package.log`.
As falhas SQL induzidas nos testes são intencionais e verificam a preservação do
rascunho e o feedback em português. Os avisos de namespace JavaFX 23 de uma tela
anterior não impediram os testes.

Foram inspecionadas capturas do topo e do rodapé nas três resoluções, além do
resumo de erros, em `target/academy-settings/`. O teste verifica os limites dos
campos e que o botão Salvar fica alcançável ao final da rolagem. A correção do
placeholder literal `@perfil` também tem regressão explícita; o FXMLLoader não
deve interpretá-lo como caminho de recurso. A comparação de alterações usa os
valores apresentados após preencher os controles, sem considerar sua simples
formatação como uma edição do usuário.

O executável contém o novo FXML, serviço e controller. O JAR do Scene Builder
contém `PhoneInput`, `MaskedTextField` e `components/phone-input.fxml`; sua
conferência foi feita como ZIP, pois o comando `jar` não está no PATH deste
terminal. A validação no editor Scene Builder e a operação do seletor nativo
continuam manuais, conforme o procedimento acima.
