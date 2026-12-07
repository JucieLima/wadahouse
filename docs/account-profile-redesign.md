# Entrega — refatoração de Minha conta

Data: 17/11/2026. Escopo: edição do perfil do titular e segurança da conta,
posterior à fase 4.2. Esta entrega não implementa a fase 4.3.

## Situação anterior e referências

`account.fxml` exibia nome, papel e um bloco de texto com os dados, seguido de
três campos de senha. Não havia edição de dados pessoais, cancelamento,
validação por campo ou proteção de alterações ao navegar/fechar. A troca de
senha já conferia a senha atual, a confirmação e a política BCrypt; foi preservada.

Foram considerados o texto anexado (`Texto colado(3).txt`), `DESIGN 1.md`, as cinco
telas Stitch `screen 1–5.png` e os HTMLs `code 1–5.html`. Foram aproveitados o
cabeçalho com iniciais, cartões brancos, verde-petróleo, abas, hierarquia dos campos,
retornos de erro/sucesso e proteção de edições. A barra lateral existente permanece.

As referências têm diferenças entre si e exibem funcionalidades ilustrativas.
A adaptação segue [design-system.md](design-system.md): tipografia local já
utilizada, cartões com raio 12, duas colunas e reagrupamento para uma coluna
abaixo de 760 px de área útil. Não houve cópia de uma página web para WebView.

## Dados e permissões

| Informação | Comportamento |
| --- | --- |
| Nome completo | Editável e obrigatório, até 150 caracteres; para Aluno vinculado, somente leitura e obtido do cadastro acadêmico |
| E-mail | Opcional; formato válido e até 254 caracteres |
| Telefone | Opcional; celular, fixo ou outro formato/internacional |
| Nascimento | DatePicker; opcional, data válida e não futura |
| CEP | Opcional; 8 dígitos quando preenchido; sem consulta externa |
| Logradouro, número, complemento, bairro, cidade e UF | Editáveis; ao preencher endereço, exigir logradouro, cidade e UF; número aceita s/n |
| Peso | Opcional; vazio corresponde a não informado; maior que zero, até 500 kg, até duas casas decimais |
| Contato de emergência | Nome e telefone opcionais; textos antigos não são divididos automaticamente |
| Usuário, ID e papel | Somente leitura no cabeçalho; não pertencem ao DTO de edição |
| Vínculo acadêmico e graduação | Não editáveis pelo titular; faixa consultada no aluno realmente vinculado |
| Graduação histórica do perfil | Preservada no banco, sem apresentá-la como graduação acadêmica quando não há vínculo confiável |
| CPF, federação, linhagem e estatísticas | Não adicionados; sem criar dados fictícios |

Os limites de endereço são: logradouro 200, número 20, complemento 150, bairro e
cidade 100 caracteres; nome do contato 150. Telefones aceitam sinais usuais,
até 30 caracteres e 7–15 dígitos. Máscaras brasileiras incompletas são inválidas.
Formatos internacionais existentes permanecem disponíveis em Outro formato.

`AccountProfileService` usa somente a identidade da sessão autenticada. Não recebe
ID de titular do controller e não exige permissão administrativa para editar a
própria conta. Não modifica `student`, matrículas, faixas, papéis ou vínculos.
Mesmo um aluno pode editar seu perfil sem obter permissões de administração.
Na homologação de 06/12/2026, o nome de Aluno vinculado passou a respeitar a fonte
acadêmica também no serviço, mesmo se um DTO tentar substituí-lo. Renomear em Alunos
sincroniza a cópia da conta na mesma transação e atualiza a revisão do perfil;
o nome de login permanece independente. Não houve nova migração.
Uma conta com troca obrigatória de senha conclui Segurança antes de editar dados.

## Persistência e compatibilidade

A migração de `AccountProfileRepository` é aditiva, idempotente e transacional:

- Acrescenta `profile_revision` (inicialmente zero) e `profile_updated_at`
  (inicialmente nulo) a `app_user`.
- Cria `account_details`, vinculada por chave estrangeira ao usuário, para endereço
  estruturado e contato de emergência. Não copia nem tenta interpretar textos livres.
- Cria `account_profile_revision`, que incrementa a revisão e registra o instante
  UTC de atualização de dados pessoais. Não altera triggers acadêmicos.
- Mantém os campos livres antigos de endereço e contato. A tela os exibe como
  cadastro anterior até que o titular preencha os campos que os substituem.
  Ao substituir explicitamente, grava também um resumo nos campos livres, mantendo
  compatibilidade com consumidores anteriores de `UserProfile`.

Não recria bancos nem apaga dados. Não inventa datas de atualização anteriores.
O salvamento confere a revisão e grava `app_user` e `account_details` na mesma
transação; uma falha desfaz ambas as escritas, inclusive o incremento da revisão.
Alteração concorrente gera mensagem para recarregar conscientemente, preservando
o rascunho na interface. O DTO contém apenas campos editáveis.

As operações são executadas fora da JavaFX Application Thread. A sessão é
revalidada no serviço e mantida estável durante a transação. Callbacks verificam
o marcador da sessão e a validade da tela antes de apresentar resultados.
`SessionService` reconsulta o titular; após salvar, o cabeçalho e o nome da barra
lateral também recebem os dados confirmados, sem relogin.

## Fluxos e estados

1. Abrir Minha conta carrega dados com indicador de andamento e abre Dados pessoais.
   Exceção: troca obrigatória abre Segurança, conforme o controle de primeiro acesso.
2. Editar mostra alterações pendentes e erros junto aos campos, com mensagem textual
   e destaque. O resumo permite ir ao primeiro erro. O salvamento permanece
   desativado se não há alterações ou se a entrada é inválida.
3. Salvar captura os campos, bloqueia operações concorrentes e informa sucesso
   somente após o commit. A tela mantém valores digitados se a operação falhar.
4. Cancelar alterações recarrega os dados atuais persistidos e informa o descarte;
   não tenta salvar o rascunho nem modificar a senha.
5. Sair pela navegação, logout ou fechamento controlado usa um único diálogo com
   destino e nomes dos campos alterados, sem expor valores pessoais ou senhas.
   Descartar segue o destino; continuar mantém a edição; salvar e sair só navega
   após validação e persistência bem-sucedidas. Fechar o diálogo equivale a continuar.
6. Com campos de senha pendentes, Salvar e sair fica desativado e o diálogo explica
   que a senha precisa ser atualizada ou os campos limpos. Não há troca de senha
   implícita durante um salvamento de dados pessoais.
7. Dados pessoais e Segurança mantêm seus rascunhos ao alternar abas. O sucesso
   da senha não apaga edições pessoais, nem força a navegação ao Dashboard.
8. Falha de carregamento oferece tentar novamente. Uma sessão invalidada não aplica
   respostas antigas; informa que é necessário sair e entrar novamente.

A proteção se aplica às saídas controladas da aplicação, não a encerramento forçado
do processo ou desligamento do computador. Cancelar alterações descarta o rascunho
por ação explícita do usuário. A página rola verticalmente e seus botões permanecem
no fluxo, sem rodapé sobreposto aos campos.

## Senhas e máscaras

Cada campo de senha usa `PasswordInput`, com Mostrar/Ocultar independente. A senha
atual, a nova senha e a confirmação são obrigatórias para essa operação. A política
continua sendo pelo menos 6 caracteres Unicode, até 72 bytes UTF-8, não apenas
espaços, e senha diferente da atual. Não exige a composição ilustrativa dos protótipos.
BCrypt, controle de tentativas e bloqueio temporário foram preservados.

Os campos sensíveis são limpos após sucesso e falha, inclusive os campos visíveis.
Não são registrados em logs ou resumos. `AuthenticationService` também aceita o
marcador da sessão, prevenindo uma troca de senha iniciada por uma tela antiga.
Não foram anunciados logout de sessões remotas, criptografia AES ou conta verificada.

`PhoneInput` tem as duas máscaras declaradas no FXML, sem instalar máscara pelo
controller: `(##) #####-####` e `(##) ####-####`. A alternativa livre preserva outros
formatos. Trocar para um formato que não comporta os dígitos mantém o telefone e
informa o motivo. CEP usa `mask="#####-###"`; datas usam DatePicker, com validação
de entrada inválida sem apagar o texto digitado. Peso aceita vírgula ou ponto.

## Arquivos e componentes

| Arquivo / conjunto | Responsabilidade |
| --- | --- |
| `fxml/account.fxml` | Layout, abas, cartões, campos, ações e estados |
| `css/theme.css` | Estilos do perfil com seletores locais `.account-*` |
| `controller/AccountController.java` | Eventos, validação visual, fluxo assíncrono, rascunho e proteção de saída |
| `view/AccountView.java` | Novo carregamento e controller por abertura |
| `view/PasswordInput.java` + `fxml/components/password-input.fxml` | Campo de senha reutilizável |
| `view/PhoneInput.java` + `fxml/components/phone-input.fxml` | Formatos de telefone e máscaras declarativas |
| `model/AccountData.java` | Contrato limitado aos campos editáveis |
| `service/AccountProfileService.java` | Titular, validação, transação e controle de sessão/revisão |
| `repository/AccountProfileRepository.java` | Migração e SQL do perfil |
| `controller/MainController.java`, `view/MainWindow.java` | Integração com navegação, logout e fechamento |
| `service/AuthenticationService.java`, `SessionService.java` | Proteção de operações e callbacks por sessão |
| `pom.xml` | Inclusão dos componentes/FXMLs no JAR do Scene Builder |
| `AGENTS.md`, `README.md`, `docs/design-system.md`, `docs/fxml-views.md` | Regras permanentes e documentação de uso/manutenção |

O JAR de componentes inclui máscara, telefone, senha, seus FXMLs e o utilitário
JavaFX de feedback, sem Spring. Importar o artefato com sufixo
`-scene-builder-components.jar`, não o executável Boot. Não houve construção de
uma tela completa em Java; os diálogos padrão usam `Alert`, conforme a regra do projeto.

`AGENTS.md` recebeu a seção **Diretrizes de UX/UI e desenvolvimento orientado por
protótipos**: planejar tarefas/estados, seguir convenções, respeitar escopo,
reutilizar componentes, revisar acessibilidade e proteger alterações antes de entregar.

## Validação da entrega

Todos os testes usam SQLite temporário e leitor desativado. Nenhum teste opera sobre
dados ou digitais reais. As evidências gráficas ficam em `target/account-profile`.

`AccountProfileServiceTest` cobre atualização completa, sessão atualizada,
persistência após reinício, migração de banco legado preenchido, preservação dos
textos antigos, validação, rollback integral, revisão concorrente, sessão trocada/
encerrada, conta desativada, isolamento entre titulares, campos restritos,
vínculo acadêmico e independência da senha.

`AccountProfileUiTest` cobre abas, dados carregados, máscara parcial, e-mail/data
inválidos, telefone internacional, botões, sucesso, falha de banco com rascunho
preservado, cancelamento, navegação, três escolhas de saída, senha visível/oculta,
limpeza de segredos, permanência de edições pessoais durante a troca da senha,
fechamento da janela e ausência de cortes horizontais nas resoluções solicitadas.
Os tamanhos informados incluem a moldura da janela; a área cliente é ligeiramente
menor. As capturas são da aplicação JavaFX, não imagens do protótipo.

Comandos executados usam o repositório Maven local já disponível neste ambiente:

```powershell
$testRepo=Join-Path $env:TEMP 'wadahouse-maven-repository'
.\mvnw.cmd -B "-Dmaven.repo.local=$testRepo" "-Dtest=AccountProfileServiceTest" test
.\mvnw.cmd -B "-Dmaven.repo.local=$testRepo" "-Dtest=AccountProfileUiTest" "-Dwadahouse.accountUiTest=true" test
.\mvnw.cmd -B "-Dmaven.repo.local=$testRepo" "-Dtest=NavigationUiTest" "-Dwadahouse.uiTest=true" test
.\mvnw.cmd -B "-Dmaven.repo.local=$testRepo" verify
```

Também foram executados, cada um em processo Maven separado:

```powershell
.\mvnw.cmd -B "-Dmaven.repo.local=$testRepo" "-Dtest=MaskedTextFieldUiTest" "-Dwadahouse.masksUiTest=true" test
.\mvnw.cmd -B "-Dmaven.repo.local=$testRepo" "-Dtest=TrainingClassUiTest" "-Dwadahouse.classesUiTest=true" test
.\mvnw.cmd -B "-Dmaven.repo.local=$testRepo" "-Dtest=StudentBiometricUiTest" "-Dwadahouse.biometricUiTest=true" test
.\mvnw.cmd -B "-Dmaven.repo.local=$testRepo" "-Dtest=AutoCompleteComboBoxUiTest" "-Dwadahouse.autocompleteUiTest=true" test
.\mvnw.cmd -B "-Dmaven.repo.local=$testRepo" "-Dtest=TrainingSessionUiTest" "-Dwadahouse.sessionsUiTest=true" test
.\mvnw.cmd -B "-Dmaven.repo.local=$testRepo" -DskipTests package
```

| Verificação | Resultado |
| --- | --- |
| `verify` | BUILD SUCCESS: 150 descobertos, 143 aprovados, 7 gráficos opt-in ignorados nesta invocação, nenhuma falha/erro |
| `AccountProfileServiceTest` | 8 aprovados na suíte geral |
| `AccountProfileUiTest` | Aprovado; 1366×768, 1680×900 e 1920×1080 |
| `NavigationUiTest` | Aprovado, incluindo troca obrigatória e permissões de aluno/professor |
| `MaskedTextFieldUiTest` | Aprovado |
| `TrainingClassUiTest` | Aprovado |
| `StudentBiometricUiTest` | Aprovado, sem leitor real |
| `AutoCompleteComboBoxUiTest` | Aprovado |
| `TrainingSessionUiTest` | Aprovado |
| Empacotamento final | BUILD SUCCESS; executável padrão e JAR do Scene Builder gerados |

Os sete gráficos ignorados por padrão foram todos aprovados nas invocações
separadas: 150 testes distintos aprovados no conjunto. Depois deles, o empacotamento
final recompõe o mesmo executável padrão e o JAR de componentes. Não foi necessária
substituição de uma janela operacional em uso; não há nova aplicação renomeada.

Foi conferida a presença das classes e dos FXMLs de telefone/senha nos dois JARs,
e de `AccountProfileService` no executável. O JAR de componentes não contém Boot
nem classes Spring. Os relatórios XML consolidados registram 150 executados,
zero falhas, zero erros e zero ignorados após as invocações gráficas.

Os logs da entrega estão em `target/profile-verify.log`,
`target/*UiTest.log` (os sete nomes acima) e `target/profile-package.log`.
As mensagens não fatais do JavaFX sobre classpath sem módulos e o namespace de uma
tela antiga foram mantidas; não impediram as verificações. A falha SQL induzida no
teste de perfil é intencional, com banco temporário, para verificar a preservação
do rascunho e o feedback amigável.

## Limites de escopo

Não foram adicionados carteirinha/QR, consulta de CEP, recuperação
de senha, preferências, notificações remotas, dados de federação, graduação oficial,
histórico de graduações, linhagem, atividade recente ou indicadores financeiros/
físicos. Não existem selos de verificação sem implementação real. Os textos antigos
continuam inteiros; os campos estruturados exigem preenchimento explícito.

A integração do leitor real permanece inalterada. O perfil não registra frequência,
não controla identificação contínua e não altera a separação acadêmica da fase 4.2.
O executável mantém `target/wadahouse-0.1.0-SNAPSHOT.jar`.


## Continuação do cabeçalho — 17/11/2026

Para o titular autenticado, o cabeçalho passa a apresentar faixa superior em
azul-petróleo com degradê, ícones Material Design já disponíveis no projeto,
foto à esquerda com borda discreta e botão **Trocar foto** à direita. Avatar e
botão são controles acessíveis por teclado e acionam o mesmo seletor nativo.
Sem foto, permanecem as iniciais. Papel, usuário/ID e graduação vêm da conta;
cidade/UF só aparecem quando há cidade estruturada salva. A referência anexada
foi usada visualmente; licença, federação, carteirinha e outros dados ilustrativos
não foram incorporados.

A foto é uma operação independente pelo `AccountProfileService`, restrita ao
titular da sessão e bloqueada até a troca obrigatória de senha. O serviço aceita
PNG/JPEG até 5 MB e 12 megapixels, valida o conteúdo, recorta ao centro e converte
para PNG de 512×512. Leitura, conversão e persistência acontecem fora da thread
JavaFX. A nova tabela aditiva `account_photo` guarda imagem e revisão própria;
conflitos são rejeitados e não sobrescrevem fotos concorrentes. Não depende do
caminho original do arquivo. Salvar foto preserva rascunhos pessoais e de senha;
a mensagem de sucesso só aparece depois do commit. Cancelar o seletor mantém a
foto atual e informa o cancelamento. Os campos PhoneInput comentados no FXML
foram restaurados pois sua ausência impedia a inicialização do controller.

Arquivos alterados: `account.fxml`, `theme.css`, `AccountController`,
`AccountProfileService`, `AccountProfileRepository`, seus testes de perfil,
este documento e README. Os testes usam banco e imagens temporários.


Verificações desta continuação (logs em `target/account-header-*.log`):

```powershell
.\mvnw.cmd -B '-Dtest=AccountProfileServiceTest' test
.\mvnw.cmd -B '-Dtest=AccountProfileUiTest' '-Dwadahouse.accountUiTest=true' test
.\mvnw.cmd -B verify
```

O teste do serviço inclui persistência após reinício, atualização da foto,
conflito de revisão, arquivo inválido, limite de tamanho, troca obrigatória de
senha e sessão substituída. A regressão gráfica verifica iniciais, foto persistida,
foco no avatar, limites horizontais do cabeçalho e campos nas três resoluções,
e acesso ao botão Salvar pela rolagem até o fim. Capturas em
`target/account-profile/profile-{resolução}.png` foram inspecionadas visualmente.
Limitações: o seletor nativo do Windows não é operado pelo teste automatizado;
o foco do avatar é verificado, sem uma varredura completa de atalhos por teclado.
Não foram utilizados dados operacionais nem imagens reais de usuários.


Resultados: `AccountProfileServiceTest` aprovou os nove testes; `verify` concluiu
com BUILD SUCCESS (151 descobertos, 144 aprovados, sete gráficos opt-in ignorados).
`AccountProfileUiTest` passou separadamente, incluindo a checagem final de rolagem
nas três resoluções. Os outros seis testes gráficos não foram reexecutados nesta
continuação. O comando final `.\mvnw.cmd -B -DskipTests package` recompõe o
executável padrão e o JAR de componentes após os últimos ajustes do cabeçalho.
