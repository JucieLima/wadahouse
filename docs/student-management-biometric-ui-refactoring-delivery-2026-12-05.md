# Gestão de alunos e Cadastro Biométrico — refatoração da interface

Entrega de 05/12/2026, branch `codex/student-biometric-ui-2026-12-05`.
Base preservada: `921d053`, tag `checkpoint/pre-student-biometric-ui-20261205`.
Sem merge automático na principal. Nenhum leitor físico foi conectado.
Commit funcional: `f3a811b` — `refactor: streamline student management and biometric enrollment UI`.
Este relatório e suas imagens são versionados em commit documental subsequente.

## Organização e contexto

A página conserva pesquisa, filtros e listagem. Abaixo ficam o cabeçalho persistente
e três abas: **Dados do aluno**, **Cadastro Biométrico** e **Notificações biométricas**.
O nome completo tem destaque, seguido de faixa e situação. O cabeçalho não pertence
à rolagem do conteúdo das abas. A rolagem externa do shell passa a ajustar a altura
somente nesta página; formulários e biometria rolam dentro de suas respectivas abas.
Notificações usam a própria rolagem da tabela. Há menos conteúdo simultâneo e o
operador não precisa procurar o nome do aluno no formulário ou voltar à listagem.

O estado central de edição continua no StudentController, vinculado ao ID interno.
O mesmo aluno é passado à seção biométrica; nomes nunca identificam operações.
Mudar de aba conserva a árvore do formulário, seleção e rascunho. Mudar de aluno,
pesquisar novamente, iniciar novo cadastro, inativar ou sair protege alterações com as opções
Salvar e continuar, Descartar e Continuar editando. A restauração da seleção após
recusar uma troca é feita após o evento da TableView, evitando reentrância do seu
modelo de seleção. Ao trocar de aluno, os vínculos antigos são limpos imediatamente
e resultados de consultas locais antigas são ignorados pela geração da consulta.

Durante operações biométricas, listagem, formulário e abas incompatíveis ficam
bloqueados. Cada ação captura aluno/ID/dedo antes do trabalho assíncrono. As ações
das tabelas capturam o próprio registro da linha; não dependem de outra seleção
distante. Confirmações de vínculo, desvínculo e exclusão identificam titular,
dedo e/ou ID conforme os dados existentes. Permissões continuam aplicadas nos
serviços; abas biométricas são removidas para perfis sem MANAGE_BIOMETRICS, sem
consultas de notificações ou atualizações de estado restritas para esses perfis.

## Cadastro Biométrico e inventário

Removido o título “Biometria real • Control iD”. A apresentação operacional usa
nomes independentes do fabricante; modelo/firmware/identificação ficam na área
**Leitor biométrico**, usando os dados fornecidos pela integração. Ela não expõe
fabricante em um campo próprio, por isso consta “Fabricante não informado”, sem
inventar essa informação. Estado textual acompanha verde, cinza e laranja para
conexão, indisponibilidade, reconexão ou ocupação. Falha de comunicação conserva
dados anteriores somente como informação da última conferência.

**Conferir leitor e vínculos** tem ícone e permanece no contexto do equipamento.
O primeiro acesso à aba faz a conferência usando o gerenciador existente; abrir
somente Dados do aluno não consulta o equipamento. Alternar repetidamente abas não
repete essa conferência. Leituras locais de vínculos não tomam uma reserva nativa.

**Digitais do aluno** mostra somente vínculos do selecionado: Dedo, ID, Conferência
e Ações. A altura é limitada ao conteúdo e o estado vazio é compacto. A coluna
Ações oferece Desvincular com ícone/texto, preservando a diferença entre remover
o vínculo e apagar a digital física. Presença/ausência é indicada como resultado
da última conferência, não como telemetria instantânea.

**Cadastro e vínculo** contém Dedo, placeholder Selecione o dedo e ação primária
Cadastrar nova digital. **Digitais armazenadas no leitor — inventário global**
fica recolhido inicialmente e traz data/identificação da última conferência.
As linhas têm Vincular e Excluir, com confirmação e estilo destrutivo apenas na
exclusão. O inventário e o histórico de notificações são globais; selecionar um
aluno não transforma seus registros em dados exclusivos dele.

![Página com cabeçalho persistente e aba biométrica](images/student-biometric-ui-2026-12-05/students-KIMURA_WADA-1366x768.png)

[Dados do aluno](images/student-biometric-ui-2026-12-05/students-data.png) ·
[Tema original em 1366×768](images/student-biometric-ui-2026-12-05/students-ORIGINAL-1366x768.png) ·
[1680×900](images/student-biometric-ui-2026-12-05/students-KIMURA_WADA-1680x900.png) ·
[1920×1080](images/student-biometric-ui-2026-12-05/students-KIMURA_WADA-1920x1080.png).

![Inventário global com ações junto ao registro](images/student-biometric-ui-2026-12-05/students-biometric-row-actions.png)

## Janela dedicada de captura

O acompanhamento saiu do formulário longo e passou a uma janela WINDOW_MODAL,
com FXML e controller próprios de apresentação. Reutiliza a mesma EnrollmentSession,
Task, BiometricDeviceManager e chamadas de serviço. Não abre SDK, processo, worker
biométrico ou reserva adicional. O modal identifica nome, dedo e operação.

Antes das capturas, explica que o gerenciado exige quatro apresentações do mesmo
dedo: três amostras e uma validação independente. Na espera pela transferência,
orienta não colocar o dedo até a solicitação. Ao conhecer o modo gerenciado,
mostra quatro ícones de impressão digital, etiquetas e estados textuais:
Amostra 1, Amostra 2, Amostra 3 e Validação final. No convencional, o indicador de
quatro etapas não é apresentado e o texto orienta seguir as leituras do equipamento.

Ícones futuros são cinza; aceitos, verdes; a etapa atual tem contorno e texto.
Contagem e barra usam os eventos reais do serviço. Rejeição não avança; reiniciar
restaura todos os indicadores. Não há estimativa por tempo. Cem por cento significa
somente capturas validadas: a janela ainda informa Gravando e conferindo o cadastro.
Somente a conclusão da Task com resultado confirmado apresenta sucesso definitivo.
Em falha na persistência, as quatro capturas continuam visíveis como aceitas, mas
a janela apresenta Cadastro não concluído e a orientação da pendência.

Continuar e Reiniciar seguem a disponibilidade dos eventos. Fechar pela decoração
durante uma captura solicita cancelamento e mantém o modal até a liberação segura.
Na persistência crítica, cancelamento/fechamento são recusados com explicação.
Depois do resultado, Fechar fica disponível. O tamanho se ajusta entre espera,
modo convencional e acompanhamento gerenciado, sem rolagem para localizar botões.

Todas as imagens abaixo usam leitor simulado e dados fictícios; não são evidência
de homologação física.

| Estado | Evidência |
|---|---|
| 0 de 4, nenhuma aceita | [Capturas iniciais](images/student-biometric-ui-2026-12-05/capture-0.png) |
| 1 de 4, primeira verde | [Amostra 1](images/student-biometric-ui-2026-12-05/capture-1.png) |
| 2 de 4 | [Amostra 2](images/student-biometric-ui-2026-12-05/capture-2.png) |
| 3 de 4, validação final pendente | [Amostra 3](images/student-biometric-ui-2026-12-05/capture-3.png) |
| Rejeição sem avanço | [Amostra rejeitada](images/student-biometric-ui-2026-12-05/capture-rejected.png) |
| Reinício, indicadores restaurados | [Cadastro reiniciado](images/student-biometric-ui-2026-12-05/capture-restarted.png) |
| 4 de 4, gravação ainda em andamento | [Persistência](images/student-biometric-ui-2026-12-05/capture-4-saving.png) |
| Conclusão confirmada | [Sucesso definitivo](images/student-biometric-ui-2026-12-05/capture-completed.png) |
| Falha de persistência, sem sucesso indevido | [Pendência](images/student-biometric-ui-2026-12-05/capture-pending.png) |
| Convencional, sem quatro indicadores | [Modo convencional](images/student-biometric-ui-2026-12-05/capture-conventional.png) |

![Quatro capturas aceitas, ainda aguardando conclusão da gravação](images/student-biometric-ui-2026-12-05/capture-4-saving.png)

![Falha na persistência, com orientação para conferir o vínculo](images/student-biometric-ui-2026-12-05/capture-pending.png)

## Investigação das notificações

### Duplicidade

Foi confirmada uma origem no controller: `run()` registrava notificação após
qualquer operação. A conclusão de excluir/vincular/desvincular também disparava
`refreshAfterChange()`, cuja nova conferência usava o mesmo `run()` e repetia a
mensagem da mutação. Assim, uma alteração e a consulta subsequente podiam gerar
duas notificações equivalentes, inclusive no mesmo segundo.

Consultas de conferência e atualização agora usam `recordOutcome=false`.
Somente a mutação registra seu resultado. O teste gráfico verifica que vínculo
gera uma notificação, outra conferência não acrescenta nenhuma, e exclusão gera
somente uma nova ocorrência. Não foi feita deduplicação por texto/data/ID nem
remoção retroativa de registros. Pendências importadas dos diários continuam
separadas e idempotentes pela chave existente; isso não é duplicidade de auditoria.

### Cancelamento apresentado como falha

O controller reconhecia apenas OperationCanceled na preparação. Cancelamento do
SDK chegava como BiometricException e o convencional podia encapsulá-lo em
EnrollmentFailure com código ERROR_CAPTURE_CANCELED/CANCEL_REQUESTED. Isso caía
no caminho genérico Falha na operação. A apresentação agora reconhece essas
formas, registra Cancelamento e não abre alerta de erro para o cancelamento normal.

O histórico permanece intacto. Uma classificação de apresentação reconhece
cancelamentos identificáveis em registros antigos; os detalhes informam também
o tipo originalmente registrado. Falha de comunicação continua Falha. Pendências
têm prioridade de classificação, mesmo com código de cancelamento, para não
esconder a necessidade de reconciliação. O convencional pode conservar uma
pendência após cancelar uma tentativa nativa com resultado incerto: essa regra
existente foi preservada, não tratada como sucesso nem removida pela interface.

Há filtros Todas, Operações concluídas, Falhas, Pendências e Cancelamentos. Tipos
têm texto/ícone. Ver detalhes e Excluir continuam na linha; Limpar notificações
confirma explicitamente o histórico global, inclusive outras categorias.
Limpar a caixa não limpa auditoria, diário de recuperação, vínculos ou templates.

![Histórico global e filtros](images/student-biometric-ui-2026-12-05/notifications-all.png)

## Investigação da possível apresentação adicional do dedo

O fluxo preservado é: solicitar exclusividade → impedir novo ciclo do monitor →
aguardar CaptureAndIdentify já em andamento retornar naturalmente → liberar o
MonitorLease → iniciar o cadastro gerenciado. O serviço de cadastro não faz uma
captura de template adicional antes de A: usa a verificação sequencial de sensor
livre e a primeira captura gerenciada somente após a ação do operador.

Uma apresentação durante a espera pode terminar a identificação anterior e ser
percebida como apresentação extra. **Ela não é necessária:** sem dedo, o timeout
natural também encerra aquele ciclo. A interface passa a distinguir essa espera
das quatro capturas e orienta explicitamente a não antecipar a apresentação.

No cenário reproduzido com mock, o handoff já estava pendente quando a identificação
retornou um ID conhecido. O monitor verificou `handoffPending()` antes de processar
o resultado: não houve presença nem som de identificação. O teste novo confirma
essa condição e a ausência de CancelCapture para acelerar a transferência.

Limite identificado por análise: o pedido pode chegar depois dessa verificação,
quando um resultado já estiver em processamento. `valid()` verifica sessão,
parada/pausa/tela, mas não revalida handoff naquela transação. Não se demonstrou
essa corrida fisicamente nesta entrega; não se garante que um resultado já em
processamento seja suprimido. Se a homologação exigir essa garantia, a proposta
é invalidar a evidência pelo handoff e revalidá-la no caminho transacional existente,
em tarefa específica, sem novas reservas, workers ou cancelamentos periódicos.

Outra observação preexistente: `finishExclusive()` decide retomar por
`enabled()`/`automaticSuppressed` e contexto, sem guardar explicitamente se o
monitor estava rodando antes. Com biometria habilitada e monitor nunca parado
explicitamente, existe caminho de retomada após uma conferência inicial. O teste
gráfico para explicitamente seu monitor simulado, como o teste anterior, isolando
o acompanhamento da UI. Isso não foi alterado nesta tarefa; deve ser conferido na
homologação de instalações que mantenham biometria habilitada e automação desativada.

Nenhum timeout, polling, cancelamento periódico, contrato de reserva ou algoritmo
de identificação/cadastro foi alterado para contornar essas observações.

## Preservação e arquivos

Permanecem sem alterações: StudentBiometricService, EnrollmentSession,
BiometricDeviceManager, BiometricAttendanceMonitor, AutomaticBiometricCoordinator,
BiometricReader/adaptadores/SDK, BuzzerPolicySdk, cifra, repositórios biométricos,
OperationFeedback, SoundService e arquivos de áudio. A mudança de notificações
é classificação de apresentação; não há migração ou alteração de persistência.

Arquivos principais modificados:

- `students.fxml`, `student-biometrics.fxml`, novo `biometric-enrollment.fxml`;
- StudentController, StudentBiometricController, novo EnrollmentDialogController;
- MainController: ajuste de altura limitado à página Alunos;
- `css/base.css`: contexto, estados e indicador, usando tokens dos temas;
- BiometricNotificationService: categorias sem reescrever registros;
- testes StudentBiometricUiTest, NavigationUiTest, BiometricNotificationServiceTest
  e caso específico de BiometricDeviceManagerTest.

A alteração preexistente de AGENTS.md foi lida, respeitada e preservada sem edição.
Sua cópia e patch estão em `verification/restore-points/20261205-student-biometric-ui`.
O JAR anterior também está nessa pasta, fora de target. SDK ZIP/diretório recebidos
continuam fora do commit. Bancos operacionais, chaves, templates, configurações,
firmware, relatórios e instrumentos anteriores não foram alterados.

## Validações e artefato

Java 21.0.3, Maven Wrapper do projeto, JavaFX 21.0.13. Foram aprovados 30 casos
não gráficos e dois testes gráficos abrangendo vários fluxos, em invocações
separadas. Retentativas não são somadas nas contagens.

### Regressões e investigação

```powershell
.\mvnw.cmd -B '-Dtest=BiometricNotificationServiceTest,ManagedEnrollmentTest,BiometricDeviceManagerTest#fingerFinishingIdentificationDuringHandoffDoesNotRecordAttendanceOrEmitItsResult' test
```

Sucesso: 27 casos do cadastro gerenciado existente, dois de notificações e um
caso de identificação durante handoff. Após o ajuste da prioridade de categoria
Pendências, apenas BiometricNotificationServiceTest foi repetido: dois aprovados.
SQLite, chaves e leitor são temporários/simulados. As execuções foram feitas fora
do sandbox para permitir as ACLs protetoras da chave temporária, sem enfraquecê-las
e sem usar banco/chave operacionais. Evidências em `target/student-ui-services.log`
e `target/student-ui-notifications-final.log`.

### Interface de alunos e biometria

```powershell
.\mvnw.cmd -B '-Dtest=StudentBiometricUiTest' '-Dwadahouse.biometricUiTest=true' test
```

Um teste aprovado. Cobertura: três abas; cabeçalho na mesma coordenada ao alternar;
nome/faixa/situação; rascunho conservado; troca de aluno recusada/descartada; rascunho preservado antes da inativação;
resposta local atrasada que não sobrescreve o novo aluno; ações por linha de
vínculo/desvínculo/exclusão; apenas uma notificação por mutação; consulta sem nova
ocorrência; detalhes, exclusão e limpeza do histórico preservando pendências;
reinício, rejeição sem avanço, quatro aceitações, fechamento durante persistência,
sucesso, modo convencional, cancelamento e pendência após falha de gravação.

Testados 1366×768, 1680×900 e 1920×1080, nos dois temas existentes (Kimura Wada e
Original), com a janela efetivamente redimensionada. Não existe um tema escuro
adicional implementado nesta entrega. Verificados rolagem interna, largura, posição
persistente do cabeçalho e foco com Tab/Shift+Tab entre Continuar e Cancelar.
Capturas com dados fictícios foram inspecionadas, incluindo a menor resolução,
ações do inventário e estados de gravação/pendência. Log: `target/student-ui-graphics.log`.

### Navegação e permissões

```powershell
.\mvnw.cmd -B '-Dtest=NavigationUiTest' '-Dwadahouse.uiTest=true' test
```

Um teste aprovado, em JVM separada: navegação do shell, edição/salvamento de aluno,
inativação, pesquisa e perfis sem escrita/gestão biométrica. Asserções de antigos
slots foram atualizadas para verificar as abas e a ausência das áreas restritas.
Log: `target/student-ui-navigation.log`.

Durante o desenvolvimento, o teste gráfico identificou restauração reentrante da
seleção, falta de nova seleção do dedo no cenário de teste e cancelamento convencional
encapsulado. A restauração e a classificação foram corrigidas; o cenário passou
a selecionar novamente o dedo após trocar de aluno, como exige a interface. Também
foi corrigida a altura do modal para não truncar a orientação inicial. As tentativas
anteriores malsucedidas não são declaradas como aprovação.

### Compilação, artefato e integridade

```powershell
.\mvnw.cmd -B -DskipTests compile
.\mvnw.cmd -B -DskipTests package
```

Sucesso. Executável padrão: `target/wadahouse-0.1.0-SNAPSHOT.jar`, 41.362.691 bytes.
SHA-256: `45f97aaed186307de71d92610bb43238fe0d24a62b8687df515a4f822aa54955`.

JAR anterior preservado: `verification/restore-points/20261205-student-biometric-ui/wadahouse-0.1.0-SNAPSHOT.jar`.
SHA-256 anterior: `7a069f1f17d06555abc4a7044901a4ef7f12e03197760b4b29ab3a1482244600`.

Foram comparadas 68 classes compiladas de serviços biométricos, adaptadores,
gerenciador, monitor, coordenação, OperationFeedback e SoundService: todas byte a
byte iguais às do JAR anterior. Os 14 arquivos de áudio/licenças também são idênticos.
O novo FXML modal está empacotado. Os links de imagens deste relatório foram
conferidos. AGENTS.md continua byte a byte igual ao backup do início da tarefa;
sua alteração anterior não foi incluída como mudança desta implementação.

`git diff --check` sem erros. A suíte geral verify não foi executada. Não houve
sessão com o SDK físico, testes de firmware ou nova homologação biométrica.

## Homologação manual

1. Selecionar aluno, alterar um campo sem salvar e alternar as três abas. O nome,
   faixa, situação, seleção e rascunho devem permanecer. Ao trocar de aluno, testar
   permanecer, descartar e salvar antes de continuar.
2. Conferir o leitor e distinguir vínculos do selecionado do inventário global.
   Verificar estado desconectado/reconectando e identificação da última conferência.
3. No ambiente isolado de homologação, iniciar apenas o cadastro experimental
   autorizado, escolhendo dedo e aluno. Durante a espera, não apresentar o dedo;
   aguardar a solicitação da captura. Conferir o indicador de cada aceitação.
4. Repetir uma captura rejeitada, reiniciar e cancelar; verificar liberação segura.
   Após as quatro, aguardar gravação/conferência. Cem por cento não é sucesso final.
5. Conferir resultados, pendências, filtros e ações do histórico global. Não apagar
   templates operacionais nem usar limpeza de notificações para esconder pendências.
6. Observar eventual leitura já em processamento ao solicitar a transferência e
   reportar horário/estado, sem modificar firmware, parâmetros ou timeout.

As imagens e testes desta entrega não homologam hardware, audibilidade ou
estabilidade prolongada do reconhecimento. A aplicação não é iniciada conectada
ao equipamento ao encerrar o trabalho.
