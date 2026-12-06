# Estabilização da concorrência e otimização da suíte de testes do WadaHouse.

## Diagnóstico

Não havia `@SpringBootTest` nem `@DirtiesContext`. O custo vinha da abertura manual
de um `SpringApplicationBuilder` em `TestSupport.start()` a cada método, sem cache
do Spring Test. Cada abertura inicializava toda a aplicação, migrações e serviços
não utilizados pelo cenário. Reutilizar os singletons entre métodos seria arriscado:
os testes registram leitores, substituem relógios/repositórios por spies, criam
triggers de falha e alteram sessões e preferências.

As falhas históricas de três segundos para alcançar a captura e de cinco segundos
para concluir a escrita não foram reproduzidas na execução inicial conjunta.
O log fornecido não contém pilhas das threads bloqueadas; não permite confirmar
deadlock, vazamento ou erro do SQLite. Não foi declarada uma causa de produção
como resolvida sem reprodução. A concorrência de CPU/disco com VirtualBox é uma
variável relevante, mas não foi medida nem reproduzida. Segundo a informação do
desenvolvedor, a execução do VirtualBox já havia sido cancelada durante a
comparação controlada desta tarefa.

Havia fragilidades concretas na infraestrutura: tarefas enviadas ao pool comum,
executores com `shutdownNow()` sem aguardar término, cleanup que podia pular o
fechamento do contexto se `stop().get()` falhasse e captura mockada sem liberação
garantida em uma falha de asserção. Essas condições permitiam trabalho de um teste
continuar enquanto a próxima fixture iniciava. Foram corrigidas sem aumentar os
limites originais ou remover asserções.

O trecho operacional do log mostra timeouts ociosos do equipamento em ciclos de
aproximadamente 30 segundos e cancelamento ao encerrar. Isso é compatível com o
contrato nativo já documentado. Não demonstra uso do leitor real pelos testes;
eles configuram biometria/automação desabilitadas e usam mocks.

## Estratégia adotada

- `ServiceTestConfiguration`: contexto Spring de serviços, com as classes reais,
  exceções de repositório, transações e SQLite real. Cada abertura continua com
  objetos e armazenamento próprios. Serviços não solicitados ficam lazy.
- As mesmas migrações idempotentes dos repositórios preparam a fixture em uma
  transação. Isso reduz commits de preparação sem alterar SQL, WAL, foreign keys,
  busy timeout, validação, revisões ou transações das operações sob teste.
- A preparação do histórico positivo de telemetria também agrupa seus ciclos
  originais numa transação de fixture; nenhum ciclo ou regra de cobertura foi
  removido. Falhas, gaps e persistência de operação continuam sendo testados.
- Inicialização, provisionamento e produção continuam usando Boot real. A
  configuração de fixture tem perfil exclusivo, inativo nesses testes. O modo
  `-Dwadahouse.test.fixture=boot` permite comparar serviços com o caminho anterior.
- A chave injetada na fixture é capturada dentro do diretório temporário daquela
  abertura; não passa a apontar para outro teste quando uma propriedade global
  muda. `ServiceFixtureIsolationTest` verifica dados, chaves, rollback, WAL e FK.
- `TestTasks`: executor próprio limitado a duas threads, liberação dos mocks e
  espera de encerramento antes de fechar o contexto. Cleanup usa `finally`.
- A disputa manual/biométrica tem barreira antes da aquisição do bloqueio SQL:
  ambas as operações precisam chegar à transação, e continua sendo exigido um
  único registro e um único evento. Os limites originais de 3/5 segundos permanecem.
- Os dois testes problemáticos têm guarda externa de 20 segundos; isso não relaxa
  seus limites internos. Timeouts de fase incluem diagnóstico das threads.
- Relógio mutável compartilhado com o monitor tem publicação `volatile`.

Única alteração de produção: `AuthenticationService` recebe
`ObjectProvider<AccessRecoveryService>` e resolve o serviço quando solicitado.
Isso permite não construí-lo em fixtures que apenas autenticam; não altera senha,
BCrypt, limites de tentativas, autorização ou recuperação. Não foram alterados
leitor/SDK, janelas de coleta, regras acadêmicas, esquema ou dados operacionais.
BCrypt mantém custo 12 e continua sendo executado realmente nos testes de acesso.

## Execução e observabilidade

```powershell
# Consolidada: todos os testes não gráficos aplicáveis; gráficos continuam opt-in
.\mvnw.cmd -B verify

# Seleções rápidas, sem combinar os três perfis
.\mvnw.cmd -B -Punit test
.\mvnw.cmd -B -Pintegration test
.\mvnw.cmd -B -Pconcurrency test

# Casos históricos isolados ou juntos
.\mvnw.cmd -B '-Dtest=StudentBiometricServiceTest#cancellationAndConcurrentOperationsAreControlled' test
.\mvnw.cmd -B '-Dtest=BiometricAttendanceMonitorTest#simultaneousManualAndBiometricWritesProduceSingleRecordAndAudit' test
.\mvnw.cmd -B '-Dtest=StudentBiometricServiceTest#cancellationAndConcurrentOperationsAreControlled,BiometricAttendanceMonitorTest#simultaneousManualAndBiometricWritesProduceSingleRecordAndAudit' test

# UI em JVM separada, como antes
.\mvnw.cmd -B '-Dtest=NavigationUiTest' '-Dwadahouse.uiTest=true' test

# Comparação da mesma matriz com Boot real / fixture leve
.\mvnw.cmd -B '-Dtest=AuthorizationTest' '-Dwadahouse.test.fixture=boot' test
.\mvnw.cmd -B '-Dtest=AuthorizationTest' test
```

`unit` seleciona contratos sem Boot, incluindo alguns fixtures SQLite diretos;
`integration` seleciona as classes de serviços/inicialização na raiz do pacote,
excluindo esses contratos e os testes gráficos; `concurrency` usa tags explícitas.
Sem perfil, `verify` preserva a seleção completa. Nenhum paralelismo global foi
habilitado: testes compartilham propriedades de JVM e estruturas JavaFX e devem
continuar seriais. As threads dentro dos cenários de disputa permanecem concorrentes.

Surefire mostra classes, duração, falhas e totais. `logback-test.xml` reduz somente
o ruído dos testes para WARN e preserva erros. Para detalhes adicionais, use
`-Dwadahouse.test.loglevel=INFO` ou `DEBUG`. Não existe essa configuração no JAR.

Ao fim de cada JVM, `TestRunDiagnostics` imprime e grava em
`target/test-infrastructure-metrics.txt` as aberturas/fechamentos de fixtures,
tentativas reais de Boot, sucessos/falhas esperadas e workers remanescentes.
`TestBootListener` conta lançamentos independentemente do nível de log. Há falha
se um contexto de serviço ou worker conhecido ficar ativo; nesse caso as pilhas
são gravadas em `target/test-remaining-workers.txt`. Esses diagnósticos não incluem
heap, senhas, chaves ou templates. Recursos do JDK/driver não pertencentes às
fixtures não são classificados como vazamento apenas por permanecerem daemon.

O processo de teste tem teto de 900 segundos para impedir bloqueio indefinido da
JVM. A propriedade `test.fork.timeoutSeconds` controla somente esse teto global;
não modifica timeouts ou asserções dos métodos. Em caso de falha, inspecione os
relatórios Surefire e as pilhas antes de alterar qualquer prazo.

## Medições e resultados

Amostra controlada de `AuthorizationTest`, seis casos em ambos os modos, com a
execução do VirtualBox cancelada: Boot **19,81 s**, fixture **11,30 s** (cerca de 43% de
redução). São durações da classe, não do Maven com recompilação. Trata-se de uma
amostra por modo, não um benchmark estatístico.
Na invocação da amostra leve, os seis casos de autorização passaram; o novo
teste de isolamento, executado em seguida, revelou falta de criação de um
subdiretório temporário. O helper foi corrigido e esse teste passou na bateria
dirigida e nas duas consolidadas. A medição acima se refere somente à classe
de autorização aprovada, não ao sucesso daquela invocação inicial inteira.

Comparações históricas abaixo não isolam o efeito do VirtualBox, aquecimento de
JVM/cache ou carga de disco. Não se atribui toda a diferença à mudança de fixture.

| Classe | Log fornecido | Consolidada 1 | Consolidada 2 |
| --- | ---: | ---: | ---: |
| BiometricAttendanceMonitorTest (34) | 315,6 s | 85,34 s | 76,48 s |
| AttendanceAutomationTest (31) | 115,7 s | 64,24 s | 60,87 s |
| BiometricDeviceManagerTest (12) | 81,04 s | 31,91 s | 31,50 s |
| AcademySettingsServiceTest (10) | 28,23 s | 16,36 s | 17,46 s |
| DashboardServiceTest (8) | 22,51 s | 16,56 s | 16,88 s |
| AccountProfileServiceTest (9) | 20,57 s | 12,67 s | 11,73 s |
| AuthorizationTest (6) | 15,93 s | 6,184 s | 6,148 s |
| AuthenticationTest (2) | 11,12 s | 6,639 s | 6,551 s |
| ManagedEnrollmentTest (27) | execução interrompida | 42,41 s | 42,19 s |
| StudentBiometricServiceTest (39) | sem término no log | 45,79 s | 44,16 s |

A bateria dirigida teve 144 aprovações, incluindo a nova proteção da fixture,
148 contextos abertos/fechados e zero workers restantes. O agrupamento posterior
do histórico de telemetria foi validado na execução consolidada.

A primeira execução consolidada terminou em **8 min 09 s**: 463 casos,
**447 aprovados, 16 gráficos ignorados por opt-in, zero falhas/erros**.
Foram 269 contextos de serviço abertos/fechados, 23 tentativas de Boot
(18 sucessos e cinco falhas esperadas), zero workers remanescentes.
O log está em `target/test-stability-verify-1.log`. Depois dessa compilação,
os testes de inicialização/provisionamento foram explicitamente mantidos no
caminho Boot real.

A segunda execução, na versão final, terminou em **7 min 56 s**, novamente com
**447 aprovados, 16 gráficos ignorados e zero falhas/erros**. Foram 263 contextos
de serviço abertos/fechados, 29 tentativas reais de Boot (24 prontas e cinco
falhas esperadas de inicialização), zero workers remanescentes. As 26 notificações
de fechamento Boot incluem os contextos já ativos durante falhas esperadas;
uma tentativa que falha antes de ativar o contexto não publica esse evento.
O log está em `target/test-stability-verify-2.log`. Os 155 inícios do log fornecido
pertenciam a uma execução parcial, portanto não são uma contagem diretamente
comparável de contextos de uma suíte completa.

Os casos históricos passaram isoladamente (uma JVM por caso) e juntos, com os
mesmos limites internos. As invocações isoladas levaram 15,061 s e 25,006 s no
Maven; a execução conjunta teve dois aprovados em 26,988 s. Os logs são
`target/test-stability-student-isolated.log`, `test-stability-monitor-isolated.log`
e `test-stability-pair.log`. Nenhuma dessas execuções deixou workers ou contextos
de serviço ativos. O perfil `-Punit test` passou com **183 casos em 21,002 s**,
sem abrir contextos de serviço ou Boot (`target/test-stability-unit.log`).
O perfil `-Pconcurrency test` passou com **19 casos em 1 min 16 s**, 22 contextos
de serviço abertos/fechados e zero workers restantes
(`target/test-stability-concurrency-final.log`). O perfil `integration` é uma
seleção de classes já cobertas pelas consolidadas e não foi executado novamente
em separado.

`NavigationUiTest`, em JVM separada com `-Dwadahouse.uiTest=true`, teve um caso
aprovado em **48,279 s** no Maven, com o contexto fechado e zero workers. O teste
exercita login, troca obrigatória de senha, navegação, permissões, logout e os
checks existentes de layout de Aulas e Frequência em 1366×768, 1680×900 e
1920×1080 (`target/test-stability-navigation.log`). Isso valida a compatibilidade
da fixture com a UI; não substitui revisão visual/teclado manual nem representa
execução dos demais testes gráficos opt-in. Não houve alteração de FXML/CSS.

O empacotamento final `.\mvnw.cmd -B -DskipTests package` passou em **7,244 s**,
gerando `target/wadahouse-0.1.0-SNAPSHOT.jar`, sem executar novamente os testes
(`target/test-stability-package.log`).

## Arquivos e limites

- Produção: `src/main/java/br/com/wadahouse/service/AuthenticationService.java`.
- Infraestrutura em `src/test/java/br/com/wadahouse`: `TestSupport`,
  `ServiceTestConfiguration`, `ServiceFixtureIsolationTest`, `TestTasks`,
  `TestRunDiagnostics` e `TestBootListener`.
- Cenários: `StudentBiometricServiceTest`, `BiometricAttendanceMonitorTest`,
  `BiometricDeviceManagerTest`, `ManagedEnrollmentTest`, `AttendanceAutomationTest`,
  `TrainingAttendanceServiceTest`, `TrainingClassServiceTest`, `ApplicationStartupTest`
  e `ProvisioningTest`.
- Seleção/observabilidade: `pom.xml`, `src/test/resources/logback-test.xml`,
  `junit-platform.properties`, os registros em `META-INF` e `README.md`.

Não há evidência para descartar contenção de máquina, corrida ou bloqueio como
causa das falhas históricas; elas não foram reproduzidas. Foram descartadas como
explicação da repetição de Boot as hipóteses de `@DirtiesContext` e cache quebrado
de `@SpringBootTest`, pois essas anotações não existem na suíte. O custo identificado
é a criação manual de aplicações completas. A contagem final de workers cobre
os executores conhecidos; não equivale a uma análise de heap ou prova de ausência
de todo vazamento possível. Nenhum banco operacional, chave existente, template
ou equipamento real foi usado. Validação física continua separada e não foi
realizada nesta tarefa.
