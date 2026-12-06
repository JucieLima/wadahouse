# Preparação do ambiente de produção, configuração inicial e segurança de acesso do WadaHouse.

## Executar sem tocar no ambiente de desenvolvimento

Esta etapa usa Java 21 e o JAR Maven existente. Runtime próprio, `jpackage` e
instalador Windows pertencem à etapa seguinte.

```powershell
.\mvnw.cmd -B -DskipTests package
.\verification\Start-ProductionSandbox.ps1
# O script mostra o diretório temporário exclusivo usado nesta instalação.
# Para retomar a mesma instalação, conserve esse caminho:
.\verification\Start-ProductionSandbox.ps1 -DataDirectory 'C:\caminho\absoluto\da\homologacao' -Resume
```

O script não apaga arquivos, recusa reutilizar um diretório sem `-Resume` e não
acessa o banco ou a chave de desenvolvimento. Leitor e automação ficam desligados
nessa homologação. O aplicativo abre uma janela normal, sem exigir elevação.

Execução direta em diretório isolado:

```powershell
java '-Dwadahouse.biometric.key-file=' -jar target/wadahouse-0.1.0-SNAPSHOT.jar --spring.profiles.active=production '--wadahouse.data-dir=C:/WadaHouse-Homologacao/instalacao-nova' --wadahouse.biometric.enabled=false --wadahouse.automation.enabled=false
```

Use um caminho novo. Não aponte uma homologação para os dados operacionais.
Para desenvolvimento, mantenha os comandos de IDE/Maven existentes e o diretório
`wadahouse.data-dir` anterior; sem perfil `production`, os caminhos e o
provisionamento explícito de desenvolvimento continuam compatíveis. Nenhuma conta
existente é removida ou promovida. Os testes usam diretórios temporários, chaves
próprias e SDK/leitor mockados. Credenciais de `src/test` não entram no JAR.

## Perfis, diretórios e inicialização

O distribuidor deve selecionar explicitamente `production`. Nesse perfil,
`DeveloperProvisioning` não é registrado pelo Spring, mesmo que variáveis de
bootstrap sejam herdadas. Não há conta, senha, código ou chave universal.
O assistente cria exclusivamente uma conta ADMIN.

`StoragePaths` concentra a resolução de caminhos. Em produção, o padrão é
`%ProgramData%\WadaHouse`; `WADAHOUSE_DATA_DIR` ou `--wadahouse.data-dir` permite
um diretório absoluto alternativo. O diretório de trabalho não participa da
resolução padrão. A estrutura é:

```text
WadaHouse/
  database/wadahouse.db       # Incluindo arquivos WAL/SHM durante o uso
  config/installation.properties
  config/appearance.properties
  config/biometric-key-location.properties  # Somente se uma chave for localizada
  security/biometric.key
  uploads/                   # Reservado; fotos e logo existentes continuam no SQLite
  backups/                   # Reservado; não há interface de backup nesta etapa
  logs/wadahouse.log
  installation.lock          # Exclusão entre processos, inclusive sem leitor
```

Os caminhos antigos do desenvolvimento não são movidos nem reinterpretados.
O perfil de produção recusa um banco `wadahouse.db` na raiz no formato antigo,
para não criar uma instalação paralela silenciosamente. Bancos legados no caminho
de produção passam por leitura de integridade/esquema antes das migrações aditivas.
Para atualizar uma instalação existente, preserve seu diretório, perfil e chave.
Uma eventual transferência entre formatos deve ser assistida, com backup e
verificação, sem copiar somente o SQLite aberto.

O marcador externo contém identidade UUID e estado PENDING/COMMITTING/COMPLETE, sem segredos.
O banco registra `installation.id` e `setup.complete` em `app_setting`. A
combinação distingue instalação nova, configuração interrompida e concluída.
Uma instalação nova reserva o banco e o marcador sob bloqueio exclusivo. Um banco
é alocado somente depois de gravar PENDING; interrupção antes do SQLite ou de seu
esquema pode retomar a criação enquanto não há credenciais nem chave. Antes de
qualquer tentativa de criar chave/administrador, o marcador avança a COMMITTING.
Banco ausente ou vazio a partir desse ponto nunca é recriado automaticamente. Um banco
existente não identificado como novo nunca recebe o assistente por estar vazio.
Dados operacionais sem usuários também não autorizam um novo administrador.

Banco ausente após início da conclusão, arquivo inválido/corrompido, identidade divergente ou
marcador COMPLETE com banco não concluído bloqueiam a configuração. O aplicativo
exibe orientação para preservar os arquivos e solicitar recuperação. Banco
configurado sem administrador ativo válido exige recuperação autorizada.
Banco legado válido com contas é reconhecido e preservado, sem abrir o assistente.
O marcador é reconciliado a partir de uma conclusão já persistida, nunca o contrário.

## Assistente e consistência

O assistente tem três páginas: academia/cidade/UF/tema, administrador e
recuperação/revisão. Kimura é o padrão e a troca de tema tem prévia imediata.
O resumo não contém a senha. O usuário precisa confirmar que guardou o código.
Fechar antes da conclusão exige confirmação; uma nova execução permite recomeçar
os campos incompletos. Rascunhos e senhas não são gravados em disco.

Criação da conta, configurações, hash do código, verificador da chave, auditoria e
conclusão são uma transação SQLite. A primeira conta fica pronta para login, sem
senha temporária. A gravação do tema tem intenção registrada no banco até que o
arquivo seja confirmado, permitindo retomar uma falha de escrita. Não é anunciado
sucesso antes da conclusão. O assistente recusa repetição depois de configurado.

A chave é criada antes da transação e validada/reutilizada em uma nova tentativa.
Um rollback do banco não substitui a chave já criada. A inicialização não depende
do leitor. Evidência de material anterior sem chave válida bloqueia uma geração
substituta. Falhas criptográficas da configuração são auditadas sem conteúdo secreto.

## Credenciais e recuperação offline

A consolidação de 06/12/2026 substituiu as políticas anteriores por uma política
única para novas senhas: mínimo de 12 caracteres, maiúscula, minúscula, algarismo
e caractere especial, com bloqueio offline de valores previsíveis. Espaços não
contam como especiais. BCrypt mantém custo 12 e limite de 72 bytes UTF-8 sem
truncamento. Senhas anteriores continuam válidas no login. A decisão é de produto;
não é apresentada como adesão integral ao NIST para fator único. Consulte
[a entrega consolidada](pre-distribution-consolidation.md).

`AccessRecoveryService` gera 32 símbolos Base32 sem caracteres ambíguos, agrupados
em blocos de quatro, com SecureRandom e 160 bits de entropia. A normalização aceita
maiúsculas/minúsculas, espaços e hífens sem reduzir a entropia. SQLite armazena só
BCrypt do código. A tabela tem uma credencial ativa por conta e revisão para CAS.

No login, **Esqueci minha senha** valida usuário/código com erro genérico e fornece
uma autorização privada de cinco minutos, ligada ao ID, hash e revisão daquela
conta. Cancelamento, expiração ou uso tornam a autorização inválida. Um novo código
é apresentado antes da confirmação definitiva. A confirmação de armazenamento é
obrigatória; então senha, consumo do código e novo hash são persistidos juntos.
Cancelamento ou falha anterior ao commit preserva a senha e o código anteriores.
Após commit, a nova senha e o novo código já estão disponíveis ao titular, mesmo
se a janela for interrompida. Não há login automático nem reativação de conta.

As tentativas têm contador e espera persistentes, compartilhados pela instalação:
após cinco falhas, espera exponencial de um segundo até cinco minutos. Reiniciar
não apaga a espera. Não há bloqueio permanente. Atualização condicional impede o
uso simultâneo do mesmo código; uma falha posterior causa rollback integral.

Em **Minha conta → Segurança → Recuperação de acesso**, o titular consulta somente
a existência de código e gera/substitui outro após confirmar sua senha atual.
O código anterior só é invalidado na confirmação final. **Copiar**, **Salvar em
arquivo** e **Imprimir** reutilizam `RecoveryCodePane` nos três fluxos. Arquivos e
papel são exportações voluntárias de um segredo: guardar fora do computador e
proteger o acesso é responsabilidade do titular. O texto não pode ser consultado
novamente; a área de transferência deve ser limpa depois de guardar a cópia.

Em **Usuários**, selecione uma conta e use **Redefinir senha da conta selecionada**.
O diálogo identifica nome e usuário da conta capturada ao abrir. Exige a senha
atual do operador, permissão MANAGE_USERS e uma nova senha temporária confirmada.
O próximo login exige troca de senha; códigos anteriores são revogados. Ações
sobre a própria conta usam Minha conta. Contas DEVELOPER não podem ser redefinidas
nessa operação. Papéis não são alterados. O último ADMIN ativo não pode ser
desativado ou rebaixado pelo serviço. A atribuição humana de DEVELOPER continua
proibida. `Role.name()` continua sendo o identificador persistido.

Sessões revalidam o hash de senha além do papel e situação; recuperação e
redefinição revogam sessões com a credencial anterior. Uma troca pelo titular
atualiza somente a sua sessão válida. Senhas, códigos e chaves não são auditados.

## Migrações, auditoria e preservação biométrica

Migrações `CREATE TABLE IF NOT EXISTS` adicionam:

- `access_recovery`: usuário, hash e revisão do código ativo.
- `access_throttle`: contador e instante de próxima tentativa.
- `security_event`: instante UTC, tipo, conta afetada, ator e resultado.

O estado de instalação reutiliza `app_setting`; usuários, fotos, academia e
templates preservam suas estruturas. Os eventos registram configuração, criação
inicial, geração/substituição de código, falhas/espera de recuperação, recuperação
concluída e redefinição administrativa. Não incluem senha, código, hash, chave ou
template. Não há migração de credenciais existentes.

AES-256-GCM, verificação de integridade e `BiometricKeyFiles` foram preservados.
Uma instalação nova usa exclusivamente sua chave local, com 32 bytes aleatórios,
arquivo criado sem sobrescrita e permissões restritas ao titular Windows (ou 0600
em POSIX). Uma configuração de chave herdada do desenvolvimento não é aceita
para inicializar uma instalação nova de produção. A chave existente pode ser
localizada pelos mecanismos já disponíveis em Configurações, sem recriptografia.
Chave ausente/inválida em instalação existente não é substituída; funcionalidades
não biométricas continuam disponíveis conforme as regras existentes.
Alteração ou recuperação de senha não acessa nem altera chave/templates.

A chave não é derivada da senha, código ou identidade da máquina. É possível
recuperá-la em outro computador por cópia autorizada e protegida do arquivo
original, restaurando permissões e validando o verificador/templates antes de uso.
O backup do SQLite sem a chave não basta para recuperar a biometria.
O diagnóstico Java de templates reconhece os dois formatos de diretório por
`StoragePaths`, mantém a exigência de banco existente e adquire o bloqueio da
instalação de produção. Seus comandos/SDK não foram alterados. Execute sempre
com o aplicativo fechado; validação física desse fluxo continua assistida.

## Recuperação assistida sem credenciais administrativas

Não há ferramenta externa, senha mestra, conta oculta ou acesso remoto permanente.
Para uma intervenção autorizada:

1. Confirmar e registrar autorização do responsável pela academia e acesso ao PC.
2. Encerrar o aplicativo e fazer backup consistente do banco, configurações e chave
   original, protegendo os arquivos; registrar identificação e integridade da cópia.
3. Trabalhar primeiro em cópia isolada. Identificar a conta administrativa existente,
   sem promover contas ou recriar o assistente. Gerar senha temporária exclusiva
   por canal local seguro e hash BCrypt custo 12 com a política vigente.
4. Sob transação, alterar somente o hash da conta autorizada, exigir troca no
   próximo acesso, limpar bloqueio transitório e revogar `access_recovery` daquela
   conta. Registrar `ASSISTED_PASSWORD_RESET` em `security_event`, com conta, ator
   disponível, instante e resultado; manter evidência externa da autorização.
5. Conferir integridade, login e troca obrigatória na cópia antes de aplicar a
   intervenção aprovada ao original. Preservar os demais dados, IDs, papéis e chave.
6. O titular define sua senha e gera/guarda novo código em Minha conta. Registrar
   conclusão sem anexar credenciais ao chamado. Se não houver administrador válido,
   a reativação cadastral exige autorização específica e conferência da situação.

## Validação e requisitos da próxima etapa

Os resultados finais e comandos executados constam no relatório da entrega.
Testes novos: `ProductionSetupRecoveryTest` e `InitialSetupUiTest`
(`-Dwadahouse.setupUiTest=true`). Regressões de perfil continuam em invocações
separadas com `AccountProfileUiTest` / `-Dwadahouse.accountUiTest=true`.

Impressão física, exportação por seletor nativo, área de transferência, múltiplas
contas do Windows e ACLs definitivas de ProgramData precisam de homologação manual.
Os testes não acessam leitor real. O instalador deverá selecionar `production`,
fornecer Java/runtime e bibliotecas nativas, criar as pastas com permissões adequadas
ao operador comum e manter executáveis separados dos dados. Não deve apagar dados,
marcador ou chave em atualização/desinstalação sem decisão explícita do responsável.
Não conceder acesso global de escrita/leitura como solução de permissões. A chave
deve continuar restrita à identidade operacional autorizada; compartilhamento entre
contas não deve ser resolvido por ACL aberta. O instalador deve deixar a criação
de `security` para a identidade operacional ou provisionar corretamente seu titular.
O compartilhamento entre
contas Windows exige um projeto específico de proteção/ACL, não permissões abertas.
Backup/restauração completos, instalador e homologação física permanecem nas etapas
2 e 3; não estão implementados nesta entrega.

## Resultado da entrega — 06/12/2026

Arquivos centrais:

| Área | Arquivos principais |
| --- | --- |
| Armazenamento e perfis | `config/StoragePaths.java`, `DatabaseConfiguration.java`, `application-production.properties` |
| Configuração inicial | `service/InitialSetupService.java`, `controller/InitialSetupController.java`, `fxml/initial-setup.fxml`, `view/MainWindow.java` |
| Recuperação e auditoria | `service/AccessRecoveryService.java`, `repository/AccessSecurityRepository.java`, `controller/AccessRecoveryController.java`, `view/RecoveryCodePane.java` e respectivos FXMLs |
| Integração | `AuthenticationService`, `SessionService`, `PasswordService`, `UserManagementService`, `AccountController`, `LoginController`, `UserManagementController` e `TemplateDiagnostic` |

Reaproveitados: BCrypt/validação, sessão/autorização, `UserRepository`, SQLite e
`TransactionTemplate`, cadastro institucional único, `app_setting`, `ThemeManager`,
preferências de aparência, `BiometricKeyFiles`/verificador de templates,
`PasswordInput`, `AsyncAction`, `UserFeedback` e o CSS compartilhado. O JAR de
componentes do Scene Builder inclui o novo componente de apresentação de código,
que não depende dos serviços Spring para carregar seu layout.

Verificações realizadas:

- `mvnw.cmd -B verify`: 457 casos listados, 440 aprovados, 16 gráficos opt-in
  ignorados e uma falha em `StudentBiometricServiceTest.cancellationAndConcurrentOperationsAreControlled`:
  o mock de captura não foi alcançado no limite de três segundos. Portanto, essa
  invocação consolidada terminou com **BUILD FAILURE**, não com aprovação integral.
- O caso que falhou passou isoladamente, sem modificar o teste ou ampliar seu
  timeout. A causa temporal da falha na rodada longa não foi determinada; não se
  reproduziu na execução direcionada.
- Bateria direcionada final de serviços: 13 aprovados (política de senha 3,
  configuração/recuperação 9 na ocasião e o caso biométrico isolado 1).
- `ProductionSetupRecoveryTest` ampliado: 10 aprovados, incluindo reserva antes
  de inicializar SQLite, bloqueio de processo concorrente, commit/rollback,
  retomada e divergência do marcador. Os dois casos posteriormente refinados de
  marcador e desbloqueio administrativo também passaram em execução direcionada.
- `InitialSetupUiTest`, `AccountProfileUiTest` e `NavigationUiTest`: um teste
  aprovado em cada invocação separada. O fluxo de primeiro uso foi repetido após
  os ajustes finais e aprovado. O teste novo percorre setup, recuperação pelo
  login e geração em Minha conta; verifica os dois temas, três dimensões de janela,
  foco e rolagem do formulário administrativo. O perfil também verifica as três
  resoluções, foco, rolagem e proteção de rascunhos.
- Capturas sem senhas/códigos do assistente nas duas identidades foram revisadas.
  Não houve revisão manual exaustiva de todos os diálogos ou escalas DPI.
- Sintaxe PowerShell e XML dos FXMLs novos verificados; `git diff --check` sem erros.
- Empacotamento final `mvnw.cmd -B -DskipTests package` aprovado. Uma primeira
  tentativa encontrou bloqueio transitório de renomeação do JAR; a repetição gerou
  normalmente `target/wadahouse-0.1.0-SNAPSHOT.jar`, sem renomear a aplicação.

Comandos gráficos (executados separadamente):

```powershell
.\mvnw.cmd -B '-Dtest=InitialSetupUiTest' '-Dwadahouse.setupUiTest=true' test
.\mvnw.cmd -B '-Dtest=AccountProfileUiTest' '-Dwadahouse.accountUiTest=true' test
.\mvnw.cmd -B '-Dtest=NavigationUiTest' '-Dwadahouse.uiTest=true' test
```

Logs em `target/production-*.log`. Nenhum teste operou sobre banco, chave,
fotografia ou digital real. Os pontos manuais descritos acima permanecem pendentes;
esta entrega não representa homologação física nem distribuição por instalador.

Git: checkpoint anterior no commit `5282556`, tag
`codex/pre-production-setup-20261206`; entrega na branch
`codex/production-setup-20261206`, identificada pela tag
`codex/production-stage1-20261206`. O SDK ZIP e sua pasta local fornecidos pelo
desenvolvedor foram preservados fora do commit. Bancos, chaves, logs e códigos
exportados não fazem parte da entrega versionada.
