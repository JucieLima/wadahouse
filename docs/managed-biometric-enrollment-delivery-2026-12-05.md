# Cadastro biométrico gerenciado — implementação, validação independente e feedback sonoro

Entrega de 05/12/2026. Branch `codex/managed-biometric-enrollment-2026-12-05`.
Checkpoint anterior: tag `checkpoint/pre-managed-enrollment-20261205`, commit
`3e051b3`. Não houve merge na principal nem execução com o leitor físico.
Commit funcional: `e1c9eb4` — `feat: add managed biometric enrollment with independent validation`.
Este relatório é registrado em commit documental subsequente, na mesma branch.

## Comportamento implementado

O padrão institucional passa a ser **Cadastro gerenciado (recomendado)**.
Configurações da Academia → Leitor biométrico permite escolher também
**Cadastro convencional**, baseado no CaptureAndEnroll existente. A preferência
é salva com os demais dados, na mesma transação e revisão institucional, exigindo
MANAGE_ACADEMY_SETTINGS. Conflitos mantêm o rascunho. Migração idempotente cria
somente a tabela de preferência; não altera cadastros biométricos anteriores.
O serviço obtém a estratégia no início do cadastro e a mantém até terminar.
Não há fallback automático para o convencional.

Em Alunos, a seção existente conserva seleção, dedo, vínculo e identidade visual.
Não existia modal de acompanhamento: havia confirmação e execução assíncrona na
própria seção. O acompanhamento foi integrado ali, em FXML, sem reconstruir a página.
Mostra etapa, progresso real e mensagem, com Continuar captura, Reiniciar cadastro
e Cancelar captura. A confirmação anterior continua disponível. Controllers
apenas coordenam interação/Task; regras e estado ficam nos serviços, sem JavaFX.

1. O gerenciador aguarda a captura do monitor terminar naturalmente e transfere
   uma única reserva. Nenhum cancelamento periódico foi introduzido.
2. O operador retira o dedo e confirma em Continuar captura. CheckFingerprint
   confirma sensor livre sequencialmente; sensor ocupado pede nova confirmação,
   sem sondagem paralela ou polling. Só então a tela solicita apresentação.
3. CaptureImageAndTemplate fornece A. Depois, B deve corresponder a A; C deve
   corresponder a A e B. Rejeições recuperáveis preservam amostras aceitas e
   repetem somente a etapa após nova ação do operador.
4. MergeTemplates produz M na RAM. M deve corresponder a A, B e C. Erro, composto
   vazio/inválido ou confronto falho encerra sem persistir. Não repete merge
   automaticamente de forma indefinida.
5. Uma quarta captura independente D deve corresponder a M. D não é incorporada
   ao composto. Rejeição permite repetir D ou reiniciar desde A, descartando o treino.
6. Somente após D aceita começa a persistência coordenada descrita abaixo.

Qualidade é validada como retorno presente na faixa oficial de 0 a 100. Não foi
encontrado limiar institucional aplicável para essa qualidade; MIN_VAR não é um
corte equivalente. Não se introduziu mínimo arbitrário: captura válida e
correspondências são obrigatórias. Templates não vazios, Base64 válido e tamanho
limitado a 1 MiB são exigidos. Qualidade zero válida não é rejeitada por si só.

## SDK e componentes reaproveitados

BiometricDeviceManager, StudentBiometricService, BiometricReader,
ControlIdBiometricReader, NativeControlIdSdk e BuzzerPolicySdk foram estendidos
localmente. BiometricAttendanceMonitor e AutomaticBiometricCoordinator conservam
o handoff, disponibilidade e regras de retomada existentes. Não há segundo
gerenciador, sessão, reserva ou worker biométrico. Os métodos novos usam o worker
serial já existente; a Task da interface aguarda as confirmações do operador.

As assinaturas foram verificadas nos headers oficiais locais e com javap no
CIDBio.jar 1.7.0: CaptureImageAndTemplate, CheckFingerprint, MatchTemplates,
MergeTemplates, SaveTemplate, GetTemplate, GetTemplateIDs e MatchTemplateByID.
O wrapper oficial já oferece todas, dispensando JNA adicional ou processo C++.
Os novos métodos foram encaminhados também pelo BuzzerPolicySdk, preservando
o mesmo guard. A correção do retorno externo de CaptureImageAndTemplate permanece:
resultado externo de erro nunca expõe a saída como template utilizável.

O contrato BiometricReader expõe capacidade opcional, amostra sem imagem e operações
neutras de captura/sensor/comparação/merge/persistência. Outros adaptadores reportam
indisponibilidade por padrão. Falta de suporte exige escolha explícita do
convencional; não há dependência proprietária no controller ou serviço de negócio.
O método legado de cadastro sem interação não inicia um fluxo gerenciado sem
operador: orienta abrir o acompanhamento em Alunos. O convencional mantém sua API.

Imagens produzidas pelo wrapper são descartadas e seus arrays mutáveis zerados
após uso. Arrays decodificados próprios e referências de treino são limpos quando
possível. Strings imutáveis/JVM e cópias internas do SDK não têm limpeza garantida.
Não são persistidas imagens nem A/B/C/D; somente M é armazenado definitivamente.
Não há conteúdo biométrico, Base64 ou chave em logs. Códigos e scores diagnósticos
permanecem separados das mensagens amigáveis da interface.

## Persistência, falhas e reconciliação

SQLite permanece fonte primária, com BiometricTemplateRepository, TemplateCipher,
AES-256-GCM, SHA-256 e chave externa existentes. Usa-se a política de IDs aleatórios
livres, excluindo IDs físicos, vínculos, diário e templates locais.

- Depois da validação, uma transação curta cria a reserva ENROLL, armazena M
  criptografado e registra CAPTURE_REQUESTED/MANAGED_WRITE_PREPARED. Ainda sem vínculo.
- Fora da transação, confere novamente o ID livre e SaveNewTemplate faz outra
  conferência imediatamente antes de SaveTemplate. Nunca sobrescreve por intenção.
- GetTemplate é lido duas vezes pelo adaptador existente. Seu SHA-256 deve coincidir
  com M; MatchTemplateByID deve confirmar D contra o novo ID.
- Uma transação final revalida sessão/aluno, cria o vínculo e marca LINKED/MANAGED_SUCCESS.
  Só após commit há sucesso final. Nenhuma transação engloba captura ou I/O nativo.

Falha na preparação local impede SaveTemplate. Falha nativa, resultado incerto,
hash divergente, conferência biométrica falha ou commit final malsucedido mantém
o composto criptografado e diário para revisão, sem associação e sem sucesso final.
Se o processo terminar inesperadamente, RESERVED/CAPTURE_REQUESTED continua visível
como pendência. Os estados existentes foram reaproveitados; não há atomicidade
presumida entre SQLite e equipamento. Não se executam exclusões compensatórias,
restauração, sincronização ou recadastro automático.

A reconciliação explícita usa Conferir leitor e vínculos / Vincular ID existente,
após conferir aluno, dedo e ID da pendência. O repositório não substitui conteúdo
ou titular divergente. Há teste de recuperação após falha do vínculo final usando
esse caminho, sem novo cadastro. ID ocupado com conteúdo diferente exige investigação;
não vincular nem apagar para contornar o conflito.

## Cancelamento e exclusividade

Cancelar durante o handoff abandona a solicitação. Durante preparo, etapas e
capturas, a sessão de interação e o cancelamento nativo existentes são respeitados.
Captura e cancelamento nativos devem retornar antes de liberar a reserva; não
há nova captura ou retomada no meio do fluxo. Validação da sessão ocorre também
enquanto se aguarda a ação do operador. Resultados de telas/sessões antigas são
descartados e callbacks da interface têm geração própria.

Ao entrar na persistência, o cancelamento passa a ser recusado sem enviar
CancelCapture; a interface informa que deve aguardar a conferência e desabilita
Cancelar. A operação coordenada termina com sucesso confirmado ou pendência.
Pausa, logout, troca de sessão e encerramento continuam condicionando a retomada
pelo monitor. O terminal conserva a indicação de leitor temporariamente ocupado;
nenhum método interno provoca handoff ou retomada entre amostras.

Timeout/ausência/erro de captura permitem repetição explícita; incompatibilidade
preserva o treino aceito. Falha de merge/composto, comunicação, função indisponível,
conflito de ID e persistência encerram com orientação contextual. Cancelamento
voluntário é distinguido de falha. Comunicação não vira digital desconhecida.

## Sons e parâmetros

São reutilizados SoundEvent, OperationFeedback, SoundService e os quatro recursos
existentes. Não se adicionou áudio ou alterou sua seleção/licença.

| Resultado | Evento |
|---|---|
| A, B, C e D efetivamente aceitas | ENROLLMENT_CAPTURE_SUCCESS, um por aceitação |
| Rejeição recuperável | ENROLLMENT_CAPTURE_ERROR, sem avanço |
| Falha definitiva | ENROLLMENT_ERROR, sem duplicar erro recuperável |
| Commit final e associação confirmados | ENROLLMENT_SUCCESS |
| Espera, sensor, processamento e cancelamento voluntário | silêncio |

O SoundService mantém cache, preferências, volume, executor único e fila de um item.
Para não perder a confirmação de D com conclusão imediata, o worker de áudio
preserva sua execução e garante intervalo mínimo de 700 ms antes do som final.
Isso não bloqueia a thread biométrica nem cria fila/executor adicional. O início
de novo cadastro limpa a referência sonora da operação anterior. Falhas de áudio
são isoladas do resultado e da liberação do leitor. Audibilidade real e adequação
do intervalo continuam sujeitas à validação assistida.

PASSIVE continua padrão. O cadastro gerenciado não consulta/alterna/restaura buzzer
nem escreve SetParameter, timeout, rotação, limiar ou formato. A política MANAGED
explícita mantém seu comportamento anterior no convencional; o novo fluxo não
chama esse caminho de alternância. Configuração de conexão MANAGED preexistente
continua sendo de conexão, não uma ação introduzida pelo cadastro gerenciado.
CaptureAndIdentify e identificação automática não foram substituídos.

## Referências e preservação

Foram consultados AGENTS.md, README, design system, relatos 4.4.3/4.4.4/4.4.5,
auditoria e isolamento SDK, relatório M7–M9, TESTAR_MERGE C++, persistência e
política atual. Histórico não foi usado para restaurar buzzer experimental.

Os arquivos M8-EXTRACAO-MERGE.txt, M8-EXTRACAO-MERGE-B.txt e
M8-EXTRACAO-MERGE-C.txt disponíveis em `%LOCALAPPDATA%/WadaHouse-Diagnostic` foram
lidos sem modificar a pasta nem seu banco. M8-B registra o composto independente
com score 20000, rejeição do outro dedo e incompatibilidade com cadastro anterior;
outro caso do arquivo registra 19088. Isso sustenta viabilidade, não estabilidade
prolongada ou causa definitiva de firmware. Não se retomou a matriz experimental.

JAR anterior preservado em
`verification/restore-points/20261205-managed-enrollment/wadahouse-0.1.0-SNAPSHOT.jar`,
SHA-256 `b3ced98a37ef9187002de69ea34fc3d03d10bfcf0605234855bd778952a5024c`.
SDKs, firmware, diagnósticos e relatórios anteriores, dados, chaves, backups e
recursos sonoros foram preservados. Somente bancos/chaves de teste foram criados.

## Utilização e reversão

1. Configurações da Academia → Leitor biométrico → Cadastro gerenciado (recomendado).
   Salvar configurações. A alteração requer perfil autorizado e revisão atual.
2. Alunos → selecionar aluno ativo salvo → gerenciar digitais → selecionar dedo →
   Cadastrar nova digital. Confirmar e aguardar a liberação do leitor.
3. Retirar o dedo, Continuar captura, apresentar quando solicitado. Repetir as três
   etapas e a validação final. Rejeição não avança; Reiniciar descarta todo o treino.
4. Aguardar a conclusão da gravação e conferência. Em pendência, não repetir:
   preservar ID/referência e conferir antes de vincular explicitamente.

Para reverter somente a estratégia, selecionar Cadastro convencional em
Configurações e salvar. Isso não converte, regrava ou exclui digitais existentes.
Validação física posterior deve usar inicialmente um cadastro experimental em
ambiente isolado, preservando templates existentes. A aplicação não foi iniciada
automaticamente nem conectada ao leitor ao concluir esta entrega.

## Validação automatizada e artefato

Java 21.0.3, Maven Wrapper do projeto. Foram aprovados **146 casos distintos não
gráficos**, em bateria agrupada e complementos direcionados, além de dois testes
JavaFX abrangendo múltiplos fluxos. Contagens abaixo não somam retentativas.

| Componente | Casos distintos aprovados |
|---|---:|
| AcademySettingsServiceTest | 10 |
| BiometricDeviceManagerTest | 11 |
| ManagedEnrollmentTest | 27 |
| ControlIdBiometricReaderTest | 40 |
| NativeControlIdSdkTest | 8 |
| StudentBiometricServiceTest | 39 |
| SoundServiceTest | 5 |
| BiometricAttendanceMonitorTest — seis casos selecionados | 6 |

Comando agrupado executado:

```powershell
.\mvnw.cmd -B '-Dtest=ManagedEnrollmentTest,StudentBiometricServiceTest,ControlIdBiometricReaderTest,NativeControlIdSdkTest,AcademySettingsServiceTest,BiometricDeviceManagerTest,SoundServiceTest' test
```

Os complementos selecionaram os métodos novos/corrigidos com `-Dtest=Classe#metodo`:
cancelamento antes de A e entre etapas, durante captura nativa, handoff com sucesso,
cancelamento e falha, persistência intermediária, identidade alterada durante gravação,
conclusão com cancelamento tardio e limpeza de arrays de imagens. Os seis casos do
monitor foram `stopWaitsForNativeReleaseAndEnrollmentInventoryCannotInterleave`,
`pauseAndResumeKeepLeaseAndDoNotPersistCancelledResult`,
`cancellationMustAlsoCompleteBeforeReaderLeaseIsReleased`,
`logoutDuringCaptureCannotRecordLateResult`,
`replacementLoginInvalidatesOldCaptureEvenForSameAccount` e
`screenRemovalCancelsAndDiscardsLateSuccessfulCapture`.

As primeiras execuções encontraram a restrição do sandbox ao configurar ACL da
chave temporária e asserções de teste a ajustar (tipo do ComboBox, texto antigo,
exceção encapsulada e lista vazia). Foram corrigidas e os casos afetados passaram.
Os testes com chave temporária foram executados fora do sandbox para manter sua
proteção de ACL, sem alterar a segurança do código nem usar a chave operacional.
Logs locais: `target/managed-tests*.log` e relatórios Surefire. Não se declara
aprovação das tentativas anteriores malsucedidas nem da suíte geral.

### Interface de cadastro

```powershell
.\mvnw.cmd -B '-Dtest=StudentBiometricUiTest' '-Dwadahouse.biometricUiTest=true' test
```

Um teste aprovado, em JVM própria: fluxo convencional preservado, cancelamento,
cadastro gerenciado com rejeição de B e repetição sem avançar, quatro aceitações,
persistência e exclusão selecionada, com mocks. Os três tamanhos 1366×768, 1680×900
e 1920×1080 foram verificados após efetivar o redimensionamento, descontando a área
de menu/cabeçalho para a seção embutida; foco no botão de continuação, largura do
painel e seus controles sem corte horizontal. Capturas recortadas em
`target/managed-enrollment-*.png`; a menor foi inspecionada visualmente.

### Interface de Configurações

```powershell
.\mvnw.cmd -B '-Dtest=AcademySettingsUiTest' '-Dwadahouse.settingsUiTest=true' test
```

Um teste aprovado, em invocação separada: escolha da estratégia, salvamento,
rascunho/conflitos, teclado, rolagem e limites dos controles nas três resoluções.
Capturas em `target/academy-settings`; a seção inferior de 1366×768 foi inspecionada.
Essas verificações são programáticas e em telas de teste; não substituem operação
assistida, audibilidade real ou homologação do equipamento.

### Compilação e empacotamento

```powershell
.\mvnw.cmd -B -DskipTests compile
.\mvnw.cmd -B -DskipTests package
```

Sucesso. JAR habitual: `target/wadahouse-0.1.0-SNAPSHOT.jar`, 41.344.436 bytes.
SHA-256: `7a069f1f17d06555abc4a7044901a4ef7f12e03197760b4b29ab3a1482244600`.
Conferidos os novos componentes/FXML dentro do JAR e os 14 arquivos da pasta
sounds, byte a byte iguais aos do executável preservado (incluindo licenças).
`git diff --check` sem erros de whitespace. A suíte completa verify não foi rodada.

Homologação física, reconhecimento após tempo/reconexão e adequação auditiva
permanecem pendentes. O novo processo não comprova correção definitiva da
instabilidade. A persistência entre equipamento e SQLite continua coordenada,
com pendências explícitas, sem atomicidade distribuída ou compensação destrutiva.

Arquivos principais: StudentBiometricService, EnrollmentSession, BiometricReader,
ControlIdBiometricReader, NativeControlIdSdk, ControlIdSdk, BuzzerPolicySdk,
AcademySettingsRepository/Service/Controller, StudentBiometricController,
EnrollmentStrategy, OperationFeedback, SoundService e os dois FXML existentes.
