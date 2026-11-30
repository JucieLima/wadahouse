> Atualização da fase 4.1: o simulador operacional e seus menus foram removidos. Referências à simulação neste guia descrevem o histórico do projeto, não um recurso disponível. A biometria real continua disponível em Alunos.

# Fase 3 — Associação biométrica aos alunos

> Persistência atual: templates de novos cadastros e vínculos são guardados com AES-256-GCM no SQLite, além dos metadados. Templates legados exigem importação explícita; o leitor é cópia operacional. Consulte [chave externa, diagnóstico e recuperação](biometric-template-persistence.md), que substitui as descrições históricas de armazenamento exclusivamente no equipamento.

## Funcionalidades

A página **Alunos** possui a seção **Biometria real • Control iD**, disponível somente para administradores e desenvolvedores. O cadastro simulado foi removido. O simulador legado de acesso e seu histórico permanecem independentes da biometria real.

- Conexão manual ao leitor configurado, com modelo, firmware e número de série.
- Consulta local de várias digitais por aluno, mesmo com o hardware desabilitado.
- Cadastro de nova digital para aluno ativo, com confirmação, ID independente e verificação de conflitos no SQLite e no leitor.
- Vínculo de uma digital já presente no equipamento, com confirmação explícita do operador. Esse caminho também atende à reconciliação de falhas parciais.
- Identificação 1:N e apresentação do nome, faixa e situação do aluno.
- Resultados específicos para digital não reconhecida, reconhecida sem vínculo local e aluno inativo.
- Conferência de vínculos ausentes no leitor e IDs do leitor sem associação local.
- Desvinculação local mediante confirmação, preservando a digital no equipamento.
- Inventário completo das digitais presentes no aparelho, com vínculo a aluno ativo e exclusão individual confirmada.
- Cancelamento em uma tarefa separada, enquanto a interface permanece responsiva.

Não são criados registros de presença, histórico de acesso real, pontos ou comandos de abertura. A identificação não representa autorização de entrada.

## Arquitetura

Foram reutilizados `StudentRepository`, `StudentService`, `SessionService`, `AuthorizationService`, a inicialização JDBC com `@PostConstruct`, a página FXML de alunos e a infraestrutura `BiometricReader` da fase 2. Não há uma nova janela principal.

`StudentBiometricService` coordena as operações e aplica `MANAGE_BIOMETRICS` no serviço, incluindo consultas, identificação, vínculo, cadastro, remoção e cancelamento. Essa permissão é concedida pelos perfis ADMIN e DEVELOPER existentes; TEACHER e STUDENT não a possuem. Não é necessário alterar os papéis persistidos.

O serviço tem métodos bloqueantes, usados exclusivamente em `javafx.concurrent.Task` pela nova seção. O `BiometricReader` continua executando o SDK em seu executor próprio. Eventos de sucesso e falha de `Task` atualizam os controles na JavaFX Application Thread. Botões incompatíveis e a edição do aluno ficam desabilitados durante a operação; Cancelar captura permanece disponível nas capturas.

Uma reserva no serviço impede a interposição de outro fluxo entre consulta, captura e persistência. A exclusão mútua e a propriedade global do SDK da fase 2 continuam ativas. Não se mantém transação SQLite aberta enquanto se aguarda uma captura USB.

O operador e a geração da sessão são revalidados após capturas e antes de gravar associações. Logout, novo login do mesmo usuário, revogação de permissão e desativação do aluno durante a captura impedem a conclusão local. Nesses casos pode ser necessário reconciliar uma digital já gravada no equipamento. A seção descarta resultados quando sua sessão muda ou a página é removida.

## Persistência

As tabelas são criadas de maneira idempotente no padrão já utilizado pelo projeto, sem recriar ou modificar os dados de alunos e da simulação. A dependência dos repositórios garante a criação prévia das tabelas referenciadas.

### `student_biometrics`

| Campo | Tipo / regra |
| --- | --- |
| `id` | TEXT, UUID, chave primária independente |
| `student_id` | INTEGER, obrigatório, FK para `student(id)`, `ON DELETE RESTRICT` |
| `device_serial` | TEXT não vazio, identidade do dispositivo |
| `template_id` | INTEGER positivo, identificador mantido no leitor |
| `finger_label` | TEXT opcional, até 60 caracteres |
| `created_at` | TEXT, instante UTC em formato ISO |

Há unicidade em `(device_serial, template_id)` e índice por `student_id`. Não há unicidade por aluno: várias digitais são permitidas. Não há `updated_at` porque vínculos são imutáveis nesta fase; uma mudança exige remoção e novo vínculo explícitos.

Novos IDs são escolhidos aleatoriamente entre 1.000.000 e 1.000.999.999, sem relação com a PK do aluno. São excluídos os IDs presentes no leitor, os já associados e todos os reservados por tentativas anteriores. O ID de teste **900001 está fora dessa faixa** e não é reutilizado automaticamente. O adaptador ainda executa sua checagem imediatamente antes do cadastro. Programas externos que alteram o mesmo leitor devem ser fechados.

### `biometric_operation`

Diário administrativo com UUID da operação, aluno, operador, série, ID do leitor, ação, estado, código resumido e datas de criação/atualização. Não contém amostras, nomes de alunos ou mensagens arbitrárias do SDK.

- Ações: `ENROLL`, `LINK`, `UNLINK`.
- Estados: `RESERVED`, `CAPTURE_REQUESTED`, `LINKED`, `REVIEW_REQUIRED`, `ABORTED`, `COMPLETED`, `RESOLVED`.
- Uma reserva de cadastro é única por `(device_serial, template_id)` por índice parcial. IDs de tentativas anteriores não são reutilizados automaticamente.
- As referências ao aluno e operador usam `ON DELETE SET NULL`, mantendo o histórico da operação após uma exclusão permitida.

## Falhas parciais e reconciliação

1. Antes da captura, uma operação `RESERVED` é gravada. Se a reserva falhar, o SDK não é chamado.
2. A operação passa para `CAPTURE_REQUESTED` antes de solicitar o cadastro.
3. Após sucesso do SDK, o vínculo e o estado `LINKED` são gravados em uma transação curta.
4. Se a gravação local falhar, a transação é revertida e tenta-se marcar `REVIEW_REQUIRED` em outra gravação. Se o banco também estiver indisponível nessa tentativa, o estado durável anterior permanece como sinal de pendência.
5. A interface informa a referência da operação, série e ID para recuperação. **Não há exclusão compensatória de digital nem tentativa automática de recadastro.**

Uma falha ou cancelamento após solicitar a captura é tratado conservadoramente: o estado real do equipamento deve ser conferido. Um cadastro concluído no hardware pode permanecer sem associação local. A leitura do inventário exibe IDs órfãos e a conferência exibe as pendências do diário.

Para recuperar, conferir o equipamento e usar **Vincular ID existente** para o aluno correto, com confirmação. O serviço verifica a presença do ID e a inexistência de vínculo conflitante, grava a associação e resolve as pendências desse ID. Essa operação não captura, sobrescreve ou exclui a digital.

Uma associação cujo ID desapareceu do leitor é exibida como **Ausente no leitor**, sem exclusão automática. Vínculos de outro dispositivo permanecem **Não conferidos**. Uma digital reconhecida no equipamento sem associação retorna resultado específico, sem tentar interpretar o ID como PK do aluno.

Se a captura nunca começou, a tentativa pode ficar `ABORTED`; seu ID continua reservado. Não há rotina automática para reutilizar IDs ou apagar pendências antigas. Ausência do template deve ser investigada antes de qualquer manutenção manual do diário.

## Desativação, exclusão e privacidade

- Aluno inativo mantém seus vínculos para consulta, mas não pode receber novos cadastros ou vínculos. Sua identificação informa explicitamente **Inativo**.
- Exclusão física de aluno é bloqueada pela FK enquanto existirem associações. O fluxo atual do projeto só oferece desativação. Uma futura exclusão deverá exigir desvinculação explícita prévia e observar a política da academia para as digitais remanescentes no leitor.
- Desvincular é permitido sem hardware conectado e não exclui a digital. Exclusão de templates pelo SDK não foi adicionada nesta fase.
- SQLite e diário armazenam apenas referências e metadados administrativos. Não há imagens, templates, scores, envio externo ou logs automáticos das identificações.
- Informação ao titular, fundamento do tratamento, proteção dos backups, prazos de retenção e tratamento de exclusão no equipamento devem ser definidos pela academia antes de uso com alunos reais. O aviso na tela não equivale a uma gestão de consentimento ou política de retenção implementada.

## Configuração e execução

O padrão permanece:

```properties
wadahouse.biometric.enabled=false
wadahouse.biometric.serial-port=COM5
```

Para executar a versão empacotada com biometria disponível:

```powershell
./mvnw.cmd clean verify
java -jar ./target/wadahouse-0.1.0-SNAPSHOT.jar --wadahouse.biometric.enabled=true --wadahouse.biometric.serial-port=COM5
```

Habilitar a opção não inicializa o equipamento. O operador deve selecionar **Conectar leitor**. Sem leitor ou com integração desabilitada, a aplicação e a simulação continuam funcionando. A opção desabilitada impede cadastro/captura real, mas os administradores ainda podem consultar ou remover vínculos locais mediante confirmação.

As variáveis `WADAHOUSE_BIOMETRIC_ENABLED` e `WADAHOUSE_BIOMETRIC_PORT` também continuam disponíveis. O encerramento do bean e o cancelamento nativo seguem o contrato da fase 2. Confira a série exibida antes de vincular uma digital existente.

## Testes

Executar na raiz do projeto com Java 21:

```powershell
./mvnw.cmd test
./mvnw.cmd clean verify
```

Os testes do serviço usam SQLite real em diretório temporário e `BiometricReader` simulado. Nenhuma captura, exclusão ou cadastro é executado no equipamento real.

Para executar apenas o serviço:

```powershell
./mvnw.cmd '-Dtest=StudentBiometricServiceTest' test
```

O teste JavaFX novo é opt-in e deve ser executado em uma invocação separada, pois o toolkit não pode reiniciar após `Platform.exit()`:

```powershell
./mvnw.cmd '-Dtest=StudentBiometricUiTest' '-Dwadahouse.biometricUiTest=true' test
```

O teste gráfico preexistente da navegação também pode ser executado separadamente:

```powershell
./mvnw.cmd '-Dtest=NavigationUiTest' '-Dwadahouse.uiTest=true' test
```

Resultados obtidos nesta execução:

| Verificação | Resultado |
| --- | --- |
| Serviço novo + adaptador da fase 2 | 46 cenários, sem falhas (24 do serviço e 22 do adaptador) |
| Suíte geral `test` | 79 casos: 77 aprovados e 2 gráficos opt-in ignorados nessa invocação |
| Build final `clean verify` | BUILD SUCCESS; 79 casos, 0 falhas, 0 erros, 2 gráficos opt-in ignorados; JAR Spring Boot gerado |
| `StudentBiometricUiTest`, em execução separada | 1 cenário completo aprovado: vínculo, identificação, desvínculo e cancelamento |
| `NavigationUiTest`, em execução separada | 1 cenário aprovado, incluindo o fluxo da simulação preexistente |

O teste gráfico usa somente um leitor simulado e um banco temporário, com alunos fictícios. A seção foi inspecionada visualmente a partir de uma captura gerada pelo JavaFX. Foram preservados os testes existentes. Avisos do JavaFX no classpath e de autoanexação do Mockito no JDK 21 não impediram a execução.

Neste ambiente, onde o cache padrão está somente para leitura, os comandos incluem `"-Dmaven.repo.local=$testRepo"`, sendo `$testRepo = Join-Path $env:TEMP 'wadahouse-maven-repository'`. Não é uma exigência da aplicação instalada.

## Roteiro manual — iDBio Pro

### Quando os botões de cadastro ou vínculo estiverem desabilitados

Confira a linha **Aluno selecionado** na própria seção de biometria. Se não houver aluno, selecione uma linha na lista de alunos acima ou salve um novo cadastro. A seleção agora é preservada ao salvar e atualizar a lista, desde que o aluno continue visível nos filtros. **Novo aluno / Cancelar edição** limpa explicitamente a seleção. Alunos inativos precisam ser ativados e salvos antes de receber novas digitais.

Com um aluno ativo selecionado, use **Conectar leitor** para habilitar cadastro e vínculo. As consultas de identificação não exigem aluno previamente selecionado: elas procuram o aluno correspondente à digital reconhecida.

Uma pendência significa que uma tentativa de cadastro precisa de conferência; ela não prova que a digital foi gravada. **Conferir leitor e vínculos** apresenta o motivo registrado, incluindo cancelamento, timeout e falha de comunicação. Se o leitor reconhecer uma digital já cadastrada, vincule seu ID existente em vez de tentar cadastrá-la novamente. Não limpe o diário ou as digitais para tentar corrigir um bloqueio da interface.

Use dados fictícios e uma conta administrativa. Para isolar a validação, é possível iniciar com `--wadahouse.data-dir=<diretório exclusivo de validação>` e provisionar a conta conforme o README principal. Não use dados reais sem autorização do operador e do titular.

1. Feche os exemplos do SDK e inicie com biometria habilitada em COM5. A aplicação deve abrir sem conectar automaticamente.
2. Abra **Alunos**, cadastre/salve um aluno fictício ativo e selecione-o. A seção deve listar as associações locais.
3. Clique em **Conectar leitor**. Confira modelo, firmware e série do iDBio Pro. O ID **900001** é a digital de teste existente: não o apague, sobrescreva ou use para um novo cadastro.
4. Selecione a linha de ID `900001` na tabela **Digitais cadastradas no aparelho** e escolha o dedo no ComboBox. Clique em **Vincular ID existente**, confira o nome do aluno e confirme somente se a digital realmente lhe corresponde no contexto do teste. Cancelar a confirmação não deve criar vínculo.
5. Clique em **Identificar aluno**, apresente o dedo de teste e confira nome, faixa e situação. Não deve ser registrado acesso ou presença.
6. Se desejar uma segunda digital, informe o dedo, clique em **Cadastrar nova digital** e confirme conscientemente a gravação no dispositivo. O sistema deve escolher outro ID livre, sem relação com o ID do aluno. Siga as instruções do leitor.
7. Use **Conferir leitor e vínculos**. As duas digitais devem estar associadas ao mesmo aluno e presentes no leitor. Teste a identificação de cada uma.
8. Inicie uma captura e clique em **Cancelar captura**. A edição do aluno deve permanecer bloqueada até o retorno do SDK; a tela continua responsiva. Confira o inventário antes de repetir um cadastro cancelado.
9. Selecione a associação do ID `900001` e escolha **Desvincular selecionada**. Confirme que a remoção é apenas local. A digital deve permanecer no dispositivo. Ao identificar novamente esse dedo, a tela deve informar que a digital foi reconhecida, mas não possui aluno associado. O vínculo pode ser recuperado explicitamente como no passo 4.
10. Desative o aluno fictício. Os vínculos permanecem; identificação deve mostrar **Inativo**, sem conceder entrada. Novo cadastro para esse aluno deve ser recusado.
11. Feche e reabra a aplicação para conferir a persistência. Depois execute com `--wadahouse.biometric.enabled=false`: navegação e simulação devem funcionar, e as associações locais devem continuar consultáveis por administrador.
12. Como professor ou aluno, a seção real não deve estar disponível. Os testes automatizados também verificam que chamadas diretas ao serviço são negadas.

Não são realizados automaticamente os passos de cadastro, vínculo ou remoção deste roteiro. Digitais adicionais de teste permanecem no equipamento após a validação; planeje sua retenção e eventual limpeza explícita com o responsável, sem usar exclusão em massa.

## Arquivos desta fase

Criados:

- `src/main/java/br/com/wadahouse/model/StudentBiometric.java`
- `src/main/java/br/com/wadahouse/repository/StudentBiometricRepository.java`
- `src/main/java/br/com/wadahouse/service/StudentBiometricService.java`
- `src/main/java/br/com/wadahouse/view/StudentBiometricView.java`
- `src/test/java/br/com/wadahouse/StudentBiometricServiceTest.java`
- `src/test/java/br/com/wadahouse/StudentBiometricUiTest.java`
- `docs/phase3-biometrics.md`

Modificados:

- `src/main/java/br/com/wadahouse/model/Permission.java`
- `src/main/java/br/com/wadahouse/service/SessionService.java`
- `src/main/java/br/com/wadahouse/controller/StudentController.java`
- `src/main/resources/fxml/students.fxml`
- `README.md`

## Executar a versão com a correção de seleção

### Seleção do dedo e avisos de resultado

Selecione um dos dez dedos no campo **Dedo a cadastrar ou vincular** antes de iniciar **Cadastrar nova digital** ou **Vincular ID existente**. A escolha é obrigatória na tela, aparece na confirmação e é salva na associação local, na coluna **Dedo**. O equipamento não determina automaticamente qual dedo foi apresentado: a escolha deve corresponder ao dedo usado na captura. Os vínculos antigos permanecem preservados.

Ao concluir cadastro, vínculo ou desvinculação, a tela exibe um aviso modal de sucesso. Falhas de validação, comunicação, captura e consulta exibem um alerta modal com uma explicação e orientação em português. Os códigos e a referência para reconciliação ficam disponíveis em **Mostrar detalhes**. A janela pertence ao WadaHouse e bloqueia a interação com ele até ser fechada; as capturas continuam executadas fora da thread gráfica.

### Erro ERROR_MERGING durante o cadastro

O SDK documenta que `CaptureAndEnroll` captura três imagens do mesmo dedo e tenta combiná-las. `ERROR_MERGING` indica falha nessa combinação; não determina sozinho a causa física. A interface mostra as instruções antes e durante o cadastro e descreve esse erro nas pendências. A API usada retorna apenas o resultado final, sem eventos de progresso por amostra.

Use o mesmo dedo nas três leituras, apoiando a parte central em posição semelhante, retirando e reapresentando entre as leituras conforme os sinais do dispositivo. Aguarde a confirmação final na tela. Antes de repetir após um erro, use **Conferir leitor e vínculos** para verificar se o ID da tentativa foi gravado. Se existir, confira a titularidade antes de usar **Vincular ID existente**. O sistema não repete capturas nem apaga digitais automaticamente.

O ID `900001` exibido como não associado já existe no leitor. Vincule-o somente se a digital pertencer ao aluno selecionado; a listagem de IDs não identifica seu titular.

Referência do fabricante: https://www.controlid.com.br/docs/idbio-pt/4_csharp_reference/ (mesma operação nativa do SDK).

O teste gráfico reproduz `ERROR_MERGING`, confere a ausência de associação local, verifica a orientação e as pendências e conclui uma nova tentativa com leitor simulado. Isso não substitui validação no equipamento físico.

Feche a janela antiga e, na raiz do projeto, execute:

```powershell
java -jar .\target\wadahouse-0.1.0-SNAPSHOT.jar --wadahouse.biometric.enabled=true --wadahouse.biometric.serial-port=COM5
```

Feche o aplicativo antes de compilar, pois o Windows pode manter o JAR em uso. O nome do pacote permanece o padrão. Se a execução anterior usava `--wadahouse.data-dir`, mantenha esse mesmo argumento.

Para gerar novamente esse pacote e executar os testes gerais:

```powershell
.\mvnw.cmd -B verify
```

O teste gráfico `StudentBiometricUiTest` também valida salvar o aluno, manter a seleção e concluir o cadastro de uma nova digital com leitor simulado:

```powershell
.\mvnw.cmd -B "-Dtest=StudentBiometricUiTest" "-Dwadahouse.biometricUiTest=true" test
```

## Limitações e próximos passos

O modelo atual de aluno não possui foto; a identificação exibe os dados já existentes (nome, faixa, situação). Não foi ampliado o cadastro para incluir fotografia.

A validação automatizada cobre o fluxo local completo com SDK simulado. O roteiro com hardware deve ser realizado pelo operador, incluindo confirmação do vínculo de `900001`. O sucesso físico da fase 2 foi informado nas instruções desta fase e não substitui a validação acompanhada da nova interface.

Há exclusão individual de digitais no aparelho, mediante confirmação. Não há exclusão em massa, retenção automática, edição de vínculo, liberação de reservas antigas, sincronização entre computadores ou detecção de uma troca de pessoa por trás de um ID alterado por outro software. O leitor deve ser administrado por um único sistema por vez. A limpeza e a revisão de retenção ficam para uma etapa própria.

## Gestão do inventário do aparelho

O cadastro simulado e sua coluna na lista de alunos foram removidos. O simulador legado de acesso conserva somente o uso de referências antigas e o histórico; os testes usam dados fictícios previamente inseridos, sem oferecer novo cadastro simulado.

Após **Conectar leitor** ou **Conferir leitor e vínculos**, a nova tabela mostra todas as digitais presentes nesse leitor, incluindo as sem vínculo local. Para vincular uma linha disponível, selecione um aluno ativo na lista de alunos, escolha o dedo e confirme a titularidade. A interface atualiza o inventário após cadastro, vínculo, desvinculação e exclusão bem-sucedidos.

Para excluir, selecione a linha e use **Excluir digital do aparelho**. A confirmação mostra ID, série e aluno vinculado quando houver. A exclusão é permanente: a digital sai do dispositivo e sua associação local é removida após confirmar a ausência no leitor. Cancelar a confirmação não envia comando ao aparelho. Não é necessário selecionar um aluno para excluir uma digital sem vínculo. Não há comando de exclusão em massa.

O serviço exige MANAGE_BIOMETRICS, revalida sessão, leitor e associação, evita operações simultâneas e mantém o diário `biometric_deletion`, criado sem alterar as tabelas anteriores. O SDK oferece `DeleteTemplate(long)`, confirmado nas assinaturas do JAR. Os testes simulam o leitor e cobrem falhas nativas, falha do SQLite após exclusão física, sessão alterada e inventário desatualizado. Nenhuma exclusão física é executada automaticamente durante a validação.

Se ocorrer falha parcial, o alerta mostra uma referência e o inventário apresenta exclusões pendentes. Confira a existência do ID e o vínculo local. Se o ID já estiver ausente e o vínculo local persistir, o gestor pode remover explicitamente esse vínculo com **Desvincular selecionada**. O diário conserva o registro da falha para revisão; não há reparação automática de exclusões incertas.

Validação física opcional: use uma digital de teste cuja exclusão esteja autorizada, confira titular e série, cancele primeiro a confirmação e verifique que o ID permanece. Depois confirme apenas a exclusão desse ID e verifique sua ausência no aparelho e no vínculo local. Outros IDs devem permanecer. Não use a digital `900001` para esse teste sem autorização específica para apagá-la.

### Arquivos alterados na gestão do inventário

- `controller/StudentController.java` e `resources/fxml/students.fxml`: retirada do cadastro e da coluna simulados.
- `service/BiometricSimulationService.java`, `service/biometric/BiometricDevice.java`, `service/biometric/SimulatedBiometricDevice.java` e `repository/BiometricRepository.java`: retirada das rotinas de novo cadastro simulado; leitura dos registros antigos preservada.
- `service/biometric/BiometricReader.java`, `service/biometric/controlid/ControlIdSdk.java`, `NativeControlIdSdk.java` e `ControlIdBiometricReader.java`: exclusão individual assíncrona via SDK.
- `repository/StudentBiometricRepository.java` e `service/StudentBiometricService.java`: inventário com titularidade local, validação da confirmação e diário de exclusão.
- `view/StudentBiometricView.java`: tabela do aparelho, seleção para vínculo, confirmação de exclusão e atualização automática do inventário após alterações.
- Testes `BiometricSimulationTest`, `NavigationUiTest`, `StudentBiometricServiceTest`, `StudentBiometricUiTest` e `ControlIdBiometricReaderTest`.
- `README.md`, `biometric-test/README.md` e este guia.

Os caminhos Java acima são relativos a `src/main/java/br/com/wadahouse/`; os testes estão em `src/test/java/br/com/wadahouse/`. Não foram adicionadas dependências Maven.
