# WadaHouse

## Desenvolvimento 0.9.3 — Etapa 1

O ciclo acadêmico separa presença no instante da identificação de faltas pela matrícula no início programado. Após fechar a coleta comprovada e processar leituras tempestivas, apura faltas automaticamente; no término, conclui com as frequências obrigatórias definidas. Faltas podem ser corrigidas com justificativa enquanto a aula estiver em andamento. Timeouts normais, digitais desconhecidas e rejeições acadêmicas não invalidam ciclos operacionais confirmados; interrupções reais e inconsistências continuam protegidas. [Regras, diagnóstico, testes e homologação manual](docs/phase4-4-automation-and-terminal.md#093--refinamento-da-autonomia-acadêmica-12122026). [Roadmap e pendências](docs/roadmap-0.9.3.md).

## Distribuição Windows 0.9.2 — integridade biométrica, segurança e recuperação

App-image com runtime privado e instalador EXE: [entrega, atualização, backup e diagnóstico](docs/windows-distribution-0.9.2.md). As referências [0.9.1](docs/windows-distribution-0.9.1.md) e [0.9.0](docs/windows-distribution-0.9.0.md) permanecem preservadas.
Geração em PowerShell x64: `powershell -File .\packaging\Build-Distribution.ps1`.
Configurações reúne Dispositivos biométricos, auditoria de duplicidades e Backup e recuperação. Backups portáveis exigem uma senha própria; o assistente independente também funciona sem inicializar o banco ativo.
O SDK Control iD continua externo, protegido em Program Files\WadaHouse-SDK, fora da pasta removida nas atualizações. Não está incluído na distribuição.

**Investigação do SDK (04/12/2026):** a captura diagnóstica preserva agora o retorno externo de `CaptureImageAndTemplate`. Para comparar as três DLLs x64 em processos independentes, use os consoles isolados Java/C++, somente leitura, descritos em [correção e isolamento experimental](docs/biometric-sdk-isolation-delivery-2026-12-04.md). Eles não usam banco, não alteram parâmetros ou templates e exigem confirmação do módulo carregado. A execução física continua pendente e assistida; não há diagnóstico definitivo da perda de reconhecimento. Os scripts de diagnóstico anteriores mantêm seus modos legados, inclusive comandos de escrita, e não devem ser usados como substitutos desse protocolo. As baterias Java/C++ pedem dedos por menu numerado, ID quando necessário e quantidade; preservam resultados individuais/consolidados e distinguem SAIR na bateria (cancelar) de SAIR no menu (encerrar).

Sistema desktop de gestão de uma academia de Jiu-Jitsu, com cadastro de alunos, turmas, horários, frequência e identificação biométrica. O objetivo é automatizar a rotina operacional e reservar a intervenção humana para exceções.

## Estado atual — fase 4.4.5

A centralização do leitor está consolidada no `BiometricDeviceManager`. A fase 4.4.5 corrigiu o conflito de reserva que impedia excluir digitais com o monitoramento ativo: operações compostas reutilizam o mesmo handoff e só retomam o monitor ao final. A exclusão de digitais, o cadastro com monitoramento ativo, o cancelamento, a conferência de vínculos e a retomada automática da identificação foram validados fisicamente pelo operador. Após a recuperação manual das digitais pelo operador, a última tentativa de buzzer temporário foi validada em 26/11/2026: os três sinais de cadastro funcionaram, as quatro digitais permaneceram reconhecidas após reconexão e reinício completo, e os ciclos ociosos ficaram silenciosos. O registro manual de presença apresentou falha relatada pelo operador, prevista para a fase 4.4.6.

| Fase | Entrega | Estado |
|---|---|---|
| 3 | Cadastro e gestão de digitais | Implementada; revisão de operações em andamento |
| 4.1 | Turmas, horários e matrículas | Implementada |
| 4.2 | Aulas e frequência | Implementada; frequência manual requer correção |
| 4.3 | Frequência biométrica | Implementada |
| 4.4 | Automação acadêmica e terminal | Implementada; homologação integral pendente |
| 4.4.1 | Acesso ao terminal pelo menu | Implementada |
| 4.4.2 | Correção da identificação física | Validada manualmente |
| 4.4.3 | Sinalização sonora | Validada manualmente |
| 4.4.4 | Gerenciamento central do leitor | Implementada; validação física incompleta |
| 4.4.5 | Correção das operações biométricas e feedback de captura | Buzzer temporário validado no leitor de teste em 26/11/2026 |
| 4.4.6 | Correção da frequência manual | Planejada |
| 4.5 | Consolidação acadêmica e geração automática de aulas | Proposta |
| 5 | Gestão financeira | Futura |
| 6 | Relatórios e indicadores | Futura |

Não há controle físico de acesso, gamificação ou regras financeiras implementadas. Planos e Mensalidades permanece como tela inicial.

## Tecnologias

- Java 21; JavaFX 21.0.13 (FXML, CSS e mídia).
- Spring Boot 3.5.16, Spring JDBC e Spring Security Crypto (BCrypt).
- SQLite JDBC 3.54.1.0; Maven 3.9.9 via Wrapper 3.3.4.
- Ikonli 12.4.0; leitor USB Control iD iDBio Pro e SDK nativo.

As versões efetivas estão no `pom.xml`. A aplicação é desktop local, sem servidor HTTP, JPA, JWT ou OAuth2.

## Executar e desenvolver

Requisitos: JDK 21 atualizado, `JAVA_HOME`, Java no `PATH` e sessão gráfica. O primeiro uso do Maven Wrapper requer internet.

```powershell
.\mvnw.cmd javafx:run
```

Para empacotar após executar os testes direcionados:

```powershell
.\mvnw.cmd -B -DskipTests package
java -jar target/wadahouse-0.9.1.jar
```

No Linux/macOS, utilizar `./mvnw` ou `sh ./mvnw`. A distribuição e o hardware nessas plataformas ainda requerem validação. O JAR não inclui JRE ou instalador. Compilar para a plataforma de destino.

Na IDE, executar `br.com.wadahouse.Launcher`. A configuração compartilhada **WadaHouse - JAR local** executa o JAR existente, sem recompilar, com diretório de dados `$USER_HOME$/AppData/Local/WadaHouse`. Fechar a instância anterior antes de empacotar e reabrir a versão atualizada. Manter o nome habitual do executável.

## Dados locais e segurança

| Plataforma | Diretório padrão |
|---|---|
| Windows | `%LOCALAPPDATA%\WadaHouse` (fallback: `~/AppData/Local/WadaHouse`) |
| macOS | `~/Library/Application Support/WadaHouse` |
| Linux | `$XDG_DATA_HOME/wadahouse` ou `~/.local/share/wadahouse` |

O banco `wadahouse.db` usa WAL, chaves estrangeiras e espera de 5 segundos por bloqueios. O caminho efetivo aparece no log de inicialização. Para escolher outro diretório:

```powershell
java -jar target/wadahouse-0.9.1.jar --wadahouse.data-dir=C:/dados/WadaHouse
```

Também é possível definir `WADAHOUSE_DATA_DIR`. Não guardar dados em `target`. Fazer backup da pasta de dados com a aplicação fechada antes de alterações relevantes. Não há backup automático nem criptografia do SQLite pelo aplicativo. Proteger o acesso pelo sistema operacional. As digitais permanecem no leitor; o SQLite mantém associações e metadados, não imagens de digitais.

### Primeiro acesso

Não existe senha padrão. Em banco ainda não provisionado, gerar o hash em console interativo:

```powershell
java -jar target/wadahouse-0.9.1.jar --hash-password
$env:WADAHOUSE_BOOTSTRAP_USERNAME = Read-Host 'Login do desenvolvedor'
$env:WADAHOUSE_BOOTSTRAP_NAME = Read-Host 'Nome de exibição'
$env:WADAHOUSE_BOOTSTRAP_PASSWORD_HASH = Read-Host 'Hash BCrypt gerado'
java -jar target/wadahouse-0.9.1.jar
```

O provisionamento aceita apenas hash BCrypt, ocorre uma única vez e exige troca de senha no primeiro acesso. Não divulgar o hash nem alterar o marcador `app_setting.developer_provisioned` para recuperar acesso. Após provisionar, remover as variáveis da sessão:

```powershell
Remove-Item Env:WADAHOUSE_BOOTSTRAP_USERNAME, Env:WADAHOUSE_BOOTSTRAP_NAME, Env:WADAHOUSE_BOOTSTRAP_PASSWORD_HASH
```

Novas senhas usam uma política única: 12 caracteres, maiúscula, minúscula, número e caractere especial, até 72 bytes UTF-8; espaços são permitidos, mas não contam como especiais. Uma lista local MIT bloqueia senhas previsíveis. BCrypt mantém custo 12 e o login continua compatível com hashes antigos. Cinco tentativas inválidas bloqueiam a conta por um minuto. A recuperação offline continua com código pessoal de uso único.

Os [ajustes finais de homologação pré-distribuição](docs/pre-distribution-consolidation.md) registram as correções, evidências e validações atuais, preservando a referência técnica de JasperReports 7.1.1 e suas licenças. Administradores ativos podem atuar como professores; isso não amplia permissões de professores ou desenvolvedores.

## Perfis e permissões

Instalações novas de produção usam o assistente de primeiro uso e recuperação
offline, sem conta ou senha padrão. Execute uma homologação isolada com
`.\verification\Start-ProductionSandbox.ps1`. Consulte [configuração inicial,
segurança de acesso e diretórios de produção](docs/production-setup-and-access-security.md).

As telas exibem Desenvolvedor, Administrador, Professor e Aluno, definidos em
`Role.getDisplayName()`/`toString()`. O banco continua armazenando os códigos
`DEVELOPER`, `ADMIN`, `TEACHER` e `STUDENT` por `name()`; os números de `getValue()`
não são usados na persistência. Alterar um rótulo não altera permissões nem exige
migração dos registros existentes.

- DEVELOPER e ADMIN: administração de alunos, usuários, turmas, matrículas, configurações e biometria, conforme permissões.
- TEACHER: consulta de alunos e turmas atribuídas, gestão dos respectivos horários e operações acadêmicas autorizadas. A frequência manual é comportamento previsto, mas atualmente requer correção.
- STUDENT: dashboard, conta própria e consulta do cadastro vinculado.

`AuthorizationService` centraliza a autorização; os serviços revalidam permissões. O menu reflete os acessos autorizados. Contas DEVELOPER são restritas ao provisionamento; não se permite desativar a própria conta nem alterar o próprio papel. Logout invalida a sessão humana. O monitor automático possui ciclo de vida independente da navegação e do login.

## Operação acadêmica

### Alunos, turmas e horários

Em **Alunos**, cadastrar, editar, pesquisar, ativar/inativar e gerenciar digitais. Em **Turmas e Horários**, administrar turmas, responsáveis, auxiliares, horários semanais e matrículas. Uma turma pode ter múltiplos horários. Sobreposições na mesma turma são bloqueadas; conflitos entre turmas exigem revisão conforme regras existentes. Transferências de matrícula são transacionais e preservam histórico.

### Aulas e frequência

Uma turma possui horários recorrentes, a partir dos quais são geradas aulas concretas. A geração ainda é explícita no calendário; não há geração automática implementada. Aulas extraordinárias e reposições são suportadas. Alterações na programação não sobrescrevem silenciosamente aulas existentes.

- Aulas concretas iniciam automaticamente no horário previsto em condições normais.
- A coleta biométrica começa 15 minutos antes e termina após o percentual configurado da duração, contado a partir do início previsto (padrão: 50%). O percentual é preservado para janelas já abertas.
- A identificação considera matrícula válida, aluno e turma ativos. Havendo múltiplas aulas elegíveis, prevalece a de início mais recente; empate gera pendência persistente para resolução.
- Presenças não são duplicadas. A origem biométrica é `BIOMETRIC`; lançamentos humanos utilizam `MANUAL` e auditoria.
- O encerramento automático exige cobertura operacional comprovada durante toda a janela e ausência de pendências impeditivas. Falhas, manutenção ou interrupções impedem faltas automáticas indevidas e exigem revisão.
- Aulas vencidas encontradas após interrupção não são encerradas retroativamente de forma automática.
- Aulas encerradas não aceitam novos lançamentos, correções ou reabertura nesta fase.

**Frequência manual — regra prevista:** operadores autorizados devem poder registrar presença durante aulas em andamento, inclusive após a janela biométrica e em caso de falha do leitor. Participação excepcional de aluno de outra turma exige autorização e justificativa. A falha relatada nesse fluxo e a efetiva autorização do professor para exceções serão verificadas na fase 4.4.6. Não tratar esse comportamento como homologado.

A janela principal segue o layout manual do Scene Builder, com breadcrumb funcional,
menu de sistema na base e status passivo do banco/leitor/monitor. O botão
**Matricular aluno** abre o cadastro existente; indicadores e filtros de 7/30/90 dias
usam dados persistidos e respeitam as permissões.

O fuso acadêmico padrão é `America/Fortaleza`. O dashboard apresenta agenda, indicadores, pendências e estado operacional; ausência de dados não equivale a falta.

## Biometria

### Configuração e monitoramento

O leitor é habilitado por padrão (`wadahouse.biometric.enabled=true`, porta `COM5` na configuração documentada). Confirmar a porta real do equipamento. Em máquinas sem leitor, definir `WADAHOUSE_BIOMETRIC_ENABLED=false`. Para desabilitar a automação, usar `WADAHOUSE_AUTOMATION_ENABLED=false` ou `--wadahouse.automation.enabled=false`.

O monitor conecta automaticamente. A captura nativa utiliza timeout natural de aproximadamente 30 segundos. Não reintroduzir cancelamentos periódicos: essa estratégia causou instabilidade física anteriormente.

O item **Monitor biométrico** do menu lateral abre o terminal do aluno em janela única, independente da interface administrativa. Em monitor secundário, abre maximizado; com uma tela, utiliza a principal. Fechar ou minimizar o terminal não interrompe a identificação.

### Gerenciamento central do equipamento

A fase 4.4.4 introduziu `BiometricDeviceManager`, reutilizando `StudentBiometricService`, `BiometricAttendanceMonitor`, `AutomaticBiometricCoordinator` e o adaptador Control iD. A fase 4.4.5 consolidou esse caminho único.

Fluxo previsto para operações exclusivas: impedir novas capturas, aguardar retorno natural da operação nativa, liberar `MonitorLease`, executar a operação e retomar o monitor se anteriormente ativo e não explicitamente desabilitado. Não criar workers concorrentes nem liberar reservas artificialmente. A espera não deve bloquear a thread JavaFX.

Operações compostas executam dentro de um único handoff. Consultas internas, como `inspect()`, `listChecked()` e a conferência de exclusão, não reiniciam o monitoramento entre etapas: a profundidade da operação garante que apenas a chamada mais externa retome o monitor. Foi o que eliminou a mensagem `"O leitor está ocupado por outra operação."` ao excluir digitais com monitoramento ativo.

Durante cadastro ou manutenção, a coleta fica temporariamente indisponível. O terminal informa a ocupação e a cobertura operacional não deve ser certificada artificialmente.

### Gestão de digitais

Em **Alunos → Biometria real**, selecionar aluno e dedo, cadastrar, conferir leitor e vínculos, vincular ID existente, desvincular ou excluir conforme permissões. A conexão manual e a identificação diagnóstica foram retiradas dessa tela na fase 4.4.4.

- Cadastro: usar o mesmo dedo nas três capturas, seguindo as instruções disponíveis. O leitor pode emitir bipes a cada captura.
- Vinculação: confirmar titularidade e existência do template; não transferir diretamente digitais já vinculadas.
- Desvinculação: remove apenas a associação local, mantendo o template físico.
- Exclusão física: atua somente sobre o ID selecionado, confirma ausência no aparelho e remove o vínculo correspondente. Preservar as demais digitais.

O diário `biometric_deletion` registra solicitações e resultados. Antes de repetir uma exclusão malsucedida, a conferência verifica o diário: se o template já estiver ausente do leitor, apenas o vínculo local e os registros pendentes são reconciliados, sem enviar nova exclusão ao aparelho. Uma retentativa bem-sucedida encerra as pendências anteriores com o código `RECONCILED_RETRY`; a reconciliação sem comando nativo usa `RECONCILED_ABSENT`. Não excluir templates em massa nem utilizar digitais reais em testes automatizados. Preservar o template legado `900001`.

A exclusão atua somente sobre o ID selecionado e seu vínculo, mesmo quando o aluno possui várias digitais. A desvinculação é local, não usa a porta nativa e permanece disponível com o monitor ativo ou o leitor desconectado; as demais ações da tela passam pelo `BiometricDeviceManager`. Em falha parcial, conferir o aparelho e os vínculos antes de repetir.

**Pendência:** a correção do conflito de leitor ocupado está coberta por testes automatizados, mas a exclusão física com o monitoramento ativo ainda não foi homologada no iDBio Pro.

### Diagnóstico

O console de templates oferece `TESTAR_INTERFERENCIA <ID_REFERENCIA> <NOVO_ID>` para comparar T/A preservados antes/depois de um cadastro explícito, cinco novas amostras e duas identificações convencionais na mesma sessão PASSIVE. Ele grava relatório e somente o novo template criptografado em `diagnostic-interference/<UUID>`, sem vínculos acadêmicos ou recuperação automática. Execute com a aplicação fechada: `./biometric-test/DiagnosticoIDBio.ps1 -Templates -SkipBuild -DataDirectory 'C:/caminho/dados-experimento' -Port COM5`. Consulte as etapas, confirmações e limites em [Persistência e diagnóstico de templates](docs/biometric-template-persistence.md#diagnóstico-de-interferência-entre-cadastros--03122026). O instrumento foi implementado para investigação; não representa validação física ou correção da causa.

Em **Configurações da Academia → Leitor biométrico**, consultar estado, modelo, serial, porta, firmware, SDK, timeout, buzzer e modo. Ações técnicas: testar comunicação, testar identificação, consultar informações e reconectar. Exigem as permissões administrativas correspondentes. A identificação diagnóstica não registra presença nem altera vínculos. Todas as operações nativas devem respeitar o gerenciamento central.

### Sinalização sonora

Em **Configurações da Academia → Sinalização sonora**, habilitar efeitos, ajustar volume e testar som. Padrão: habilitado, 50%. Salvar para aplicar. O `SoundService` utiliza arquivos WAV/MP3 em `src/main/resources/sounds/`, com licenças em `LICENSES.md`. Substituir arquivos exige nova build.

Durante a investigação, `wadahouse.biometric.buzzer-mode` usa **PASSIVE** por padrão: permite consultas e bloqueia qualquer escrita de `BUZZER_ON` no adaptador, preservando o estado físico na inicialização, cadastro, monitor, recuperação e encerramento. Para retornar ao comportamento anterior, use `--wadahouse.biometric.buzzer-mode=MANAGED` ou `WADAHOUSE_BIOMETRIC_BUZZER_MODE=MANAGED` e reinicie a aplicação. Somente em MANAGED, `wadahouse.biometric.buzzer-enabled` (padrão false) define o estado inicial; no cadastro, o buzzer é habilitado temporariamente quando necessário e restaurado com confirmação após captura/cancelamento. A política não altera o timeout, os limiares ou o armazenamento dos templates. Os registros históricos de validação do buzzer abaixo se referem ao comportamento MANAGED.

O console independente `./biometric-test/DiagnosticoIDBio.ps1 -Buzzer -SkipBuild` oferece `BUZZER_STATUS`, `BUZZER_ON`, `BUZZER_OFF` e `SAIR`. Feche a aplicação antes de utilizá-lo. Esse console é uma sessão MANAGED explícita, independente da configuração da aplicação: não consulta nem escreve o bipe automaticamente, confirma cada alteração por leitura e não restaura o estado ao sair. O diagnóstico padrão de cadastro usa PASSIVE; `-ReadOnly` continua sem escritas. A instrumentação registra modo, horário com offset, origem, valor e retorno de BUZZER_ON, tentativas bloqueadas e início/término de CaptureAndEnroll com ID, sem conteúdo de templates ou chave. Nenhum teste físico desta política foi executado nesta entrega.

Os efeitos de resultado de presença, identificação, conexão e cadastro foram validados manualmente pelo operador. Ciclos ociosos e tentativas repetidas de reconexão devem permanecer silenciosos. Transições operacionais normais do gerenciador (reserva, retomada, cadastro e manutenção) não emitem `READER_DISCONNECTED` nem `READER_RECONNECTED`; esses sons ficam restritos a falhas e reconexões reais.

O cadastro usa `enrollment-success.mp3` após a persistência e `enrollment-error.mp3` em falha definitiva. Rejeições recuperáveis da captura (amostras não combinadas, dedo não detectado ou tempo de captura esgotado) usam `enrollment-capture-error.mp3`, sem preencher a tela como se o cadastro tivesse sido concluído. Cancelamento e espera pelo leitor permanecem silenciosos. No cadastro gerenciado, `enrollment-capture-success.mp3` sinaliza a aceitação efetiva de cada uma das três amostras e da validação independente.

**Cadastro gerenciado (padrão):** em Configurações da Academia → Leitor biométrico, escolha a estratégia e salve. Em Alunos, selecione o dedo e inicie o cadastro. Retire o dedo, use **Continuar captura** e apresente-o quando solicitado. São três amostras correspondentes, merge em memória e uma quarta captura independente; rejeições permitem repetir a etapa ou reiniciar. A gravação só começa após a validação e é conferida antes do vínculo definitivo. A preferência **Cadastro convencional** preserva `CaptureAndEnroll`, sem progresso intermediário artificial. O gerenciado não escreve parâmetros nem buzzer, inclusive sob política MANAGED. Veja [implementação, persistência e validação](docs/managed-biometric-enrollment-delivery-2026-12-05.md). Homologação física desta estratégia permanece pendente.

## Configurações, conta e interface

Configurações institucionais: nome, endereço, contatos, logotipo, funcionamento habitual e meta de frequência. Horários institucionais não alteram horários acadêmicos. Alterações são persistidas ao salvar, com proteção de rascunhos.

Minha conta: foto, dados pessoais, contato, endereço e troca de senha. A troca exige senha atual; no primeiro acesso é obrigatória. A interface utiliza FXML e CSS, com componentes reutilizáveis, máscaras e autocomplete. Layouts editáveis no Scene Builder.

A AppBar exibe a foto circular do titular e mantém o ícone quando não há imagem válida. Clique no nome, função ou foto para abrir Minha Conta ou Sair; os atalhos laterais continuam disponíveis. A foto salva em Minha Conta atualiza o cabeçalho sem novo login.

## Organização do código

```text
src/main/java/br/com/wadahouse/
  Launcher.java
  WadaHouseApplication.java
  config/       Contexto Spring, SQLite e agendamentos
  controller/   Controllers JavaFX
  view/         Janelas e componentes
  model/        Entidades e estados
  repository/   Persistência JDBC
  service/      Regras de negócio e coordenação
src/main/resources/
  application.properties
  fxml/
  css/
  sounds/
src/test/java/br/com/wadahouse/
docs/
AGENTS.md
```

Controllers são fornecidos pelo Spring ao FXML. Operações demoradas devem executar fora da thread gráfica. Preservar separação entre regras acadêmicas, persistência, coordenação do leitor e apresentação.

## Política de desenvolvimento e testes

Para a estratégia de fixtures isoladas, comandos `-Punit`, `-Pintegration` e
`-Pconcurrency`, métricas de recursos e resultados atuais, consulte
[Estabilização e otimização da suíte](docs/test-suite-stability.md).

Seguir o `AGENTS.md`: entregas funcionais, reaproveitamento, simplicidade, segurança e testes proporcionais ao impacto. Agrupar alterações e executar somente testes diretamente afetados nas entregas intermediárias. Não repetir a suíte completa sem justificativa. Preservar os testes existentes.

Exemplo de execução direcionada (selecionar apenas classes ou métodos pertinentes):

```powershell
.\mvnw.cmd -B '-Dtest=BiometricDeviceManagerTest,StudentBiometricServiceTest' test
.\mvnw.cmd -B -DskipTests package
```

Testes JavaFX optativos devem executar separadamente quando necessários. Testes automatizados utilizam mocks e bancos temporários, sem alterar o hardware real. Reservar `./mvnw.cmd -B verify` e regressões gráficas completas para homologação ou mudanças de risco transversal.

A fase 4.4.4 registrou aprovação dos testes direcionados e empacotamento, mas não validação física. A fase 4.4.5 aprovou a bateria direcionada de exclusão, retomada e sons. A execução integral de `BiometricAttendanceMonitorTest` em uma JVM apresentou encerramento nativo (`-1073740791`); os casos passaram em lotes menores. A causa definitiva não está confirmada. Investigar na homologação, ou antes se ocorrer em produção. Não confundir aprovação automatizada com homologação física.

## Documentação técnica

Os relatórios históricos detalham decisões, testes e procedimentos de cada entrega. Em caso de divergência operacional, consultar a entrega mais recente e confirmar no código.

- [Diretrizes do projeto](AGENTS.md)
- [Design system](docs/design-system.md) e [FXML](docs/fxml-views.md)
- [Configurações da academia](docs/academy-settings.md), [Minha conta](docs/account-profile-redesign.md) e [Dashboard](docs/dashboard-v1.md)
- [Biometria — fase 3](docs/phase3-biometrics.md) e [diagnóstico](biometric-test/README.md)
- [Turmas e horários](docs/phase4-1-classes-and-schedules.md)
- [Aulas e frequência](docs/phase4-2-sessions-and-attendance.md)
- [Frequência biométrica](docs/phase4-3-biometric-attendance.md)
- [Automação e terminal](docs/phase4-4-automation-and-terminal.md) e [relatório 4.4](docs/phase4-4-delivery-report.md)
- [Relatório 4.4.1](docs/phase4-4-1-delivery-report.md)
- [Relatório 4.4.2](docs/phase4-4-2-delivery-report.md)
- [Relatório 4.4.3](docs/phase4-4-3-delivery-report.md)
- [Relatório 4.4.4](docs/phase4-4-4-delivery-report.md)
- [Relatório 4.4.5](docs/phase4-4-5-delivery-report.md)

### Histórico do diagnóstico da regressão de reconhecimento — 4.4.5

Com a aplicação fechada e o leitor livre, execute:

```powershell
.\biometric-test\DiagnosticoIDBio.ps1 -ReadOnly -SkipBuild
```

Usa o executável habitual. O modo somente leitura registra parâmetros atuais,
IDs, retorno de `GetTemplate` (sem conteúdo), comparação oficial do template
consigo mesmo e retorno bruto de `CaptureAndIdentify` (código, ID, score,
qualidade). Digite `IDENTIFICAR` para cada tentativa, `COMPARAR` para confrontar
uma amostra temporária com os templates fora da busca 1:N, e `SAIR` para encerrar.
Não cadastra, exclui, escreve parâmetros, cancela periodicamente nem acessa SQLite.
Uma comparação consigo mesmo não prova titularidade nem reconhecimento 1:N.
O diagnóstico não restaura templates ou índices. Nenhuma recuperação foi presumida.
Veja o [relatório da fase 4.4.5](docs/phase4-4-5-delivery-report.md).

Na investigação assistida de 25/11/2026, o SDK direto retornou
`ERROR_NOT_IDENTIFIED` nas duas leituras 1:N e `ERROR_MATCHING` ao comparar uma
amostra viva (qualidade 71, indicador antigo confirmado pelo operador) com os sete
templates. A causa e a recuperação continuam não confirmadas; não considerar a
regressão resolvida. Não excluir, recadastrar ou alterar parâmetros para tentar
recuperação. Os detalhes técnicos para avaliação pelo fabricante constam do
relatório da fase 4.4.5.

### Última tentativa de buzzer nativo — validada em 26/11/2026

Desenvolvida na branch `experiment/phase445-final-buzzer-20261126`; critérios
físicos aprovados pelo operador no iDBio Pro 1.6.4. Restauração do código:
`restore/phase445-before-final-buzzer-20261126` (commit `cd618a8`). JAR funcional
preservado em `verification/restore-points/20261126-native-buzzer/`.

Nesta branch o cadastro usa a reserva existente do `BiometricDeviceManager`,
aguarda a captura anterior naturalmente, preserva `BUZZER_ON`, habilita somente
se necessário e restaura/confirma o original após captura e cancelamento nativos.
Uma restauração não confirmada bloqueia identificação; a recuperação utiliza a
reconexão/configuração existente. Sons finais do WadaHouse permanecem.

Antes do ensaio físico, fechar o aplicativo, confirmar três digitais distintas e
executar `./biometric-test/BackupTemplates.ps1`. O backup usa `GetTemplate` oficial
em formato ICS, dupla leitura e DPAPI Windows por usuário, com ACL privada, em
`biometric-test/private-backups/` (ignorado pelo Git). O modo `--backup-export` é
um canal binário interno do script: não executá-lo em console nem redirecioná-lo
para logs. A restauração oficial via `SaveTemplate` é individual, sem garantia
atômica documentada; não há importação ou recuperação automática nesta tentativa.

A aprovação exige nova digital e antigas reconhecidas após cadastro, reconexão
e reinício físico completo; ciclos ociosos silenciosos. Em qualquer reincidência,
interromper o ensaio, preservar evidências e reverter apenas esta tentativa.
Não experimentar outros ajustes do buzzer.

Para o ensaio assistido já preparado em 26/11/2026, abra na sessão do operador:
`./biometric-test/IniciarValidacaoBuzzer.cmd`. O iniciador usa o banco isolado
previamente criado e registra a validação em `target/phase445-final-buzzer-operator.log`;
não utilizar o JAR de `restore-points` para testar o buzzer experimental.

Resultado do ensaio: três digitais reconhecidas antes do cadastro; nova digital
556886592 e três antigas reconhecidas após cadastro, reconexão e reinício completo;
três ciclos ociosos consecutivos silenciosos. IDs anteriores preservados.
O novo vínculo existe apenas no banco isolado; seu template permanece no leitor.
O banco habitual não foi alterado pelo ensaio. A causa da regressão anterior não
foi comprovada e a restauração de templates a partir do backup não foi ensaiada.


### Refinamento de gestão e usabilidade — 29/11/2026

Em **Aulas e Frequência**, use o ícone de lista na coluna **Gestão** da aula.
A página reúne chamada, justificativas por aluno, ministrante, observações e
alterações. **Salvar alterações** mantém a aula aberta; **Encerrar aula** salva e
consolida como ausentes os matriculados elegíveis sem registro. Aulas abertas
após o horário previsto aparecem como pendentes de encerramento. Aulas concluídas
continuam disponíveis somente para consulta.

A reposição parte do ícone de recarregar da aula cancelada, mantendo sua origem.
**Nova aula extraordinária** abre um formulário independente, sem aula de origem.
Qualquer professor ativo pode ser escolhido como ministrante; isso não altera o
responsável pela turma. Os rascunhos são protegidos na navegação e no fechamento.

**Alunos** apresenta uma tabela de notificações biométricas com detalhes, exclusão
individual e limpeza mediante confirmação. A gestão das digitais permanece em
**Gerenciar digitais e conferir leitor**, dentro do formulário do aluno, logo
abaixo de Salvar, Novo aluno e Inativar. As listas textuais de pendências foram
substituídas pela tabela de notificações. Excluir notificações não resolve nem
apaga pendências operacionais, vínculos, templates, frequência ou auditoria.
A geração de alunos de demonstração foi removida; cadastros legados são preservados.

O campo `training_session.changes` e a caixa de notificações são acrescentados por
migrações idempotentes. A identificação do aluno na chamada usa o ID existente;
um número de matrícula permanente e exclusivo permanece como evolução futura.
Consulte o [guia de aulas e frequência](docs/phase4-2-sessions-and-attendance.md).


### Identidade visual intercambiável — Kimura Wada

Esta versão inicia com **Kimura Wada — Vermelho e preto**. Administradores e
Desenvolvedores podem alternar em **Configurações → Identidade visual** para
**WadaHouse — Tema original**, ou retornar ao Kimura. A seleção é aplicada e salva
imediatamente, sem reiniciar nem descartar a página ou os dados em edição; não é
necessário clicar em Salvar configurações para confirmar a aparência.

A escolha vale para a instalação e fica em `appearance.properties`, dentro de
`wadahouse.data-dir`, sem alterar registros do SQLite. Novas janelas, modais,
menus e o terminal acompanham a identidade. A logo salva em Configurações é reutilizada no login, no menu e nos ícones das
janelas e do aplicativo em execução, nos dois temas. A prévia só passa a valer
depois de Salvar configurações. Sem logo, o símbolo branco usa fundo verde no
tema original e vermelho no Kimura; remover e salvar restaura esse símbolo.
A foto do usuário continua independente.

O checkpoint anterior é `319a54b`, com a tag
`checkpoint/pre-kimura-wada-20261129`. A troca para o tema original funciona pela
interface e não exige restaurar esse commit. Consulte
[Gerenciamento das identidades visuais](docs/visual-themes.md).

## Persistência biométrica e diagnóstico

A página Alunos organiza dados, Cadastro Biométrico e notificações em abas, com
nome, faixa e situação do aluno sempre visíveis. O cadastro tem acompanhamento
modal com quatro indicadores reais; inventário e notificações mantêm escopo global.
Os controles compartilham alturas de 40 px, com ações de tabela de 32 px. As tabelas
ajustam a altura até cinco linhas; em Alunos, a área de trabalho rola sob o cabeçalho
fixo. Consulte a [padronização visual e suas verificações](docs/ui-design-system-standardization-delivery.md).
O acabamento compartilhado inclui links dos indicadores sem borda, tabelas com
10 px de padding horizontal e contraste dos seletores e do ícone de perfil no
Kimura; veja [componentes e medidas compartilhadas](docs/design-system.md).
Veja a [entrega da interface de gestão de alunos e biometria](docs/student-management-biometric-ui-refactoring-delivery-2026-12-05.md).

A ampliação independente C++ inclui M7 (verificação 1:1, sensor e imagem) e M8
(reextração da mesma imagem, merge em memória e matriz de cadastros autorizados).
Consulte a [entrega M7–M9 e os limites da sondagem serial](docs/biometric-m7-m9-delivery-2026-12-04.md).
M9 oferece somente `GetDeviceIdentification`; operações posteriores aguardam
confirmação física da compatibilidade. Nenhum teste desta entrega acessou hardware.

Templates dos novos cadastros e vínculos explícitos são persistidos no SQLite com AES-256-GCM e SHA-256. Em **Configurações > Segurança biométrica**, usuários autorizados podem verificar a chave, inicializar a primeira chave de uma instalação sem evidências anteriores ou localizar a original e validar todos os templates. A variável `WADAHOUSE_BIOMETRIC_KEY_FILE` continua prioritária; sem configuração, a aplicação procura `%LOCALAPPDATA%\WadaHouseSecrets\biometric.key`. Nenhuma chave existente é modificada. O diagnóstico independente compara banco/equipamento e permite restauração individual com confirmação, sem sincronização automática. Veja [gerenciamento, backup e recuperação da chave](docs/biometric-template-persistence.md).

O diagnóstico inclui `AUTOCOMPARAR <ID>`, `TESTAR_CAPTURA` e `TESTAR_DISTINTOS`, com validação Base64 sem modificar templates e saída UTF-8. Esses comandos usam templates somente em memória e não gravam digitais. Use a nova versão somente após encerrar a sessão anterior de diagnóstico.
