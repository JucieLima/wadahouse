# Persistência e diagnóstico dos templates biométricos

O SQLite passa a guardar a cópia primária dos templates dos cadastros concluídos. O equipamento mantém a cópia operacional. Não há sincronização, restauração, exclusão ou importação automática de digitais antigas.

## Preparação da chave

Na página **Configurações > Segurança biométrica**, administradores e desenvolvedores podem verificar a chave, inicializar a primeira chave de uma instalação inédita ou localizar uma chave já existente. A seção exige `MANAGE_ACADEMY_SETTINGS` e `MANAGE_BIOMETRICS`, também nos serviços. Não depende de conexão com o leitor.

A aplicação usa, nesta ordem: o parâmetro JVM legado `wadahouse.biometric.key-file` quando fornecido, a variável `WADAHOUSE_BIOMETRIC_KEY_FILE` quando configurada, uma localização escolhida explicitamente pela interface e, na ausência dessas configurações, `%LOCALAPPDATA%\WadaHouseSecrets\biometric.key`. Uma localização externa ausente, inválida ou incompatível não é ignorada para tentar outra chave. Quando não há variável configurada nem seleção anterior, a chave padrão existente é reutilizada sem alteração. O diagnóstico independente usa a mesma resolução, incluindo a localização salva no diretório de dados informado.

O estado aparece por texto: **Disponível**, **Ausente**, **Inválida** ou **Permissões inadequadas**. Disponível significa arquivo válido, acesso restrito e compatibilidade com todos os templates locais, quando existentes. Um erro de autenticação não distingue sozinho chave incorreta de corrupção do banco: a interface informa que a compatibilidade não foi confirmada. O conteúdo da chave nunca é apresentado.

**Inicializar chave** exige confirmação e nova verificação no serviço. Só é permitido se não há templates criptografados, histórico de uso/inicialização, arquivo ou diretório de segredos anterior, configuração externa ou localização já registrada. A primeira chave usa 32 bytes aleatórios, arquivo criado sem sobrescrita e ACL exclusiva da conta Windows, identificada por domínio e usuário completos. A reserva da inicialização é durável antes da criação: uma falha parcial bloqueia uma nova geração e exige conferência, sem excluir arquivos para tentar de novo.

**Localizar chave existente** abre um seletor de arquivo. A aplicação verifica formato, permissões, autenticação AES-GCM e SHA-256 de **todos** os templates armazenados, além do verificador criptográfico da instalação quando disponível. Uma chave incompatível não é ativada. A seleção salva apenas o caminho em `biometric-key-location.properties`, no diretório de dados; não copia nem altera o arquivo de chave, não recriptografa templates e não muda os dados institucionais em edição. Se não há templates ou verificador anterior, a mensagem deixa explícito que não foi possível comprovar compatibilidade com dados antigos. Uma configuração externa continua tendo prioridade; a interface não finge trocar uma variável de ambiente e orienta solicitar seu ajuste ao responsável.

A tabela `biometric_key_history` mantém a evidência e um verificador autenticado, sem armazenar a chave. O histórico sobrevive à exclusão dos templates. Templates anteriores à melhoria já marcam evidência na migração idempotente, sem modificá-los. Operações biométricas legadas sem criptografia, isoladamente, não provam que existiu uma chave. Não há reset, rotação ou geração substituta automática. A chave só é criada pelo comando explícito de primeira inicialização.

O script PowerShell permanece como alternativa de **pré-configuração de instalações novas, antes de existir banco de dados**, na conta Windows que executará a aplicação:

```powershell
.\biometric-test\InitializeBiometricKey.ps1
```

O script cria 32 bytes aleatórios em Base64 no caminho padrão, com ACL exclusiva do titular, e configura a variável de usuário `WADAHOUSE_BIOMETRIC_KEY_FILE`. Ele recusa banco existente, localização registrada, variável já configurada, arquivo ou diretório de segredos anterior. Em instalação com banco, utilize a interface, que consegue avaliar a evidência criptográfica. Se o diretório de dados for personalizado, informe também `-DataDirectory` com esse diretório; o padrão usa `WADAHOUSE_DATA_DIR` ou `%LOCALAPPDATA%\WadaHouse`. Não execute como outra conta e não use o script para recuperar uma chave perdida. Na criação pela interface, a variável é desnecessária. O diretório deve ser reservado para esse segredo. Não compartilhe a chave em mensagens, logs ou Git.

Faça backup protegido da chave separado do backup do banco. Perder a chave impede recuperar os templates do banco; substituir a chave não recupera o acesso. Não existe fallback para texto puro, chave fixa ou geração silenciosa. Para restauração de backup, recupere a mesma chave e a ACL do titular. Rotação de chave não faz parte desta entrega.

### Backup e recuperação seguros

1. Consulte o caminho em **Configurações > Segurança biométrica**. Não abra o arquivo para copiar seu texto nem o envie por mensagem.
2. Mantenha uma cópia byte a byte da chave em armazenamento separado e protegido, por exemplo um volume ou arquivo de backup criptografado acessível somente ao responsável. Não deixe a única cópia junto do banco nem em pasta compartilhada. Registrar apenas o caminho não é backup da chave.
3. Faça backup consistente do SQLite com a aplicação encerrada de forma segura ou pelo mecanismo de backup SQLite adotado na instalação. Preserve também `biometric_key_history`. O arquivo de localização pode acompanhar as configurações, mas contém somente um caminho e pode precisar ser selecionado novamente em outro computador.
4. Para recuperar, restaure a **mesma chave original** em um arquivo local com permissões exclusivas da conta que executa o WadaHouse. Mídias sem ACL não devem ser usadas como local ativo: restaure o arquivo em armazenamento protegido antes da seleção. Não enfraqueça permissões para contornar a validação.
5. Use **Localizar chave existente** e aguarde a verificação integral. Se houver variável externa, ela continua prioritária e deve apontar para a mesma chave. Se a compatibilidade falhar, preserve tanto o banco quanto a chave e confira o backup; não inicialize outra nem altere os templates como tentativa de recuperação.
6. Valide periodicamente a recuperação em uma instalação isolada, com cópia do banco e biometria desabilitada (`WADAHOUSE_BIOMETRIC_ENABLED=false`), sem conectar ao equipamento. Uma chave válida pode ser conferida inteiramente pelo banco e pelo verificador, sem testes físicos.

O armazenamento usa AES-256-GCM (nonce aleatório de 96 bits, tag de 128 bits), versão de envelope 1 e SHA-256 sobre a representação UTF-8 exata devolvida pelo SDK. Identificador do aparelho, ID, aluno, dedo, data cadastral, compatibilidade e hash são autenticados como AAD. A chave é lida do arquivo externo apenas quando necessária. Arquivos com permissões de outros usuários são recusados. Não se usa criptografia do banco inteiro: IDs, associação, hashes e metadados permanecem consultáveis; templates são BLOBs criptografados.

## Cadastro, importação e exclusão

- O cadastro habitual preserva `CaptureAndEnroll` e o comportamento existente do buzzer. Antes da captura, verifica a chave e consulta o formato. Após cadastro no aparelho, extrai o template duas vezes; somente confirma sucesso após gravar vínculo e template na mesma transação SQLite.
- Falha após iniciar captura mantém a reserva e o diário de operação para conferência; não apaga a digital para tentar compensar. Use a manutenção para conferir o ID e **Vincular ID existente** para concluir a associação e persistir a cópia, sem recapturar.
- **Vincular ID existente** também extrai e persiste o template. Não sobrescreve uma cópia divergente nem muda silenciosamente o titular ou dedo registrados na cópia primária.
- `IMPORTAR` no diagnóstico importa os templates que já possuem vínculo local. Confere duas leituras e trata cada ID separadamente. Uma falha não apaga importações concluídas. Cópias iguais são preservadas; divergentes, ilegíveis ou com titular diferente são recusadas. IDs sem vínculo precisam de associação explícita a aluno e dedo na aplicação; o diagnóstico não infere propriedade.
- Excluir exige a confirmação já existente e o ID selecionado. O diário é persistido antes da operação nativa. Depois de confirmar a ausência no aparelho, remove vínculo e cópia criptografada na mesma transação. Em falha parcial, preserva a cópia e o diário; repetir a exclusão reconcilia a ausência confirmada sem enviar nova exclusão ao equipamento. Excluir uma cópia local já ausente do aparelho também exige a ação explícita do operador.
- **Desvincular** continua sendo operação apenas do vínculo: preserva a cópia primária e seus metadados para não perder a digital. Uma tentativa posterior de associar a outro titular/dedo é recusada; mudanças de titularidade exigem análise e exclusão explícita do registro anterior. A chave estrangeira da cópia primária impede também apagar diretamente o aluno enquanto houver template preservado; desativar o aluno continua disponível.

A tabela nova é criada de forma idempotente, sem recriar bancos, remover registros legados ou importar digitais automaticamente. A data cadastral dos templates antigos vem do vínculo local; o SDK não fornece a data original do cadastro no equipamento. A data de importação é registrada separadamente.

## Diagnóstico físico independente

Feche o WadaHouse e qualquer outro programa do leitor. A ferramenta utiliza o mesmo bloqueio de instalação da aplicação durante toda a sessão: não é possível executá-las simultaneamente no mesmo diretório de dados. Não inicie outra instalação apontada ao mesmo equipamento. O modo console usa permissões da conta Windows e acesso local ao banco/chave, sem abrir login nem iniciar serviços acadêmicos. Preserve esses acessos para operadores autorizados.

Use inicialmente **banco isolado**, cópia dos vínculos e configuração de chave apropriada. Não apague nem restaure o template reservado `900001`. Para testar escrita física, use apenas um ID de teste autorizado pelo operador. O diagnóstico não cancela capturas ociosas: aguarda o timeout nativo.

```powershell
.\biometric-test\DiagnosticoIDBio.ps1 -Templates -DataDirectory 'C:\caminho\dados-isolados' -Port COM5 -SkipBuild |
    Tee-Object -FilePath 'relatorio-biometrico.txt'
```

O arquivo de relatório contém IDs e metadados operacionais: guarde-o com acesso restrito. Não contém templates, imagens nem chaves. O modo `-Templates` não carrega a aplicação, não altera parâmetros e não chama rotinas de configuração de buzzer. Os modos legados do script continuam disponíveis; para esta investigação use `-Templates`.

Comandos disponíveis:

| Comando | Resultado |
|---|---|
| `INVENTARIO` | IDs locais e do aparelho, extração, hashes, igualdade, ausência e erros de integridade |
| `IMPORTAR` | Importação manual dos IDs já associados, sem substituir cópias divergentes |
| `COMPARAR 123` | Captura sem cadastro, `MatchTemplates` contra o banco e `MatchTemplateByID` contra o aparelho, usando a mesma amostra |
| `AUTOCOMPARAR 123` | Extrai o template, compara com ele mesmo, com seu ID no aparelho e com a cópia SQLite; não captura |
| `TESTAR_CAPTURA` | Duas capturas do mesmo dedo, autocomparação de cada uma e comparação entre ambas |
| `TESTAR_DISTINTOS` | Duas capturas de dedos diferentes e comparação entre elas como controle negativo |
| `IDENTIFICAR` | `CaptureAndIdentify`, sem registrar frequência |
| `RESTAURAR 123` | Solicita confirmação exata `RESTAURAR <série> 123`; grava apenas esse ID e compara a leitura posterior |
| `SAIR` | Encerra a sessão SDK e libera a instalação |

A restauração exige metadados de compatibilidade iguais (modelo, firmware, formato e versão Java do SDK). Pode substituir o ID selecionado, após confirmação explícita. Não apaga previamente o ID. Qualquer falha ou divergência de leitura exige conferência manual; não há repetição automática. Não atualize firmware nem modifique limiar, rotação, timeout ou buzzer durante a investigação.

O relatório mostra horário com offset, modelo, firmware, série, versão do wrapper Java 1.7.0, retorno de cada consulta de parâmetro, IDs, hashes e resultados executados. A biblioteca Java não oferece `CaptureTemplate`: a assinatura disponível é `CaptureImageAndTemplate().getTemplate()`. A imagem não é persistida nem exibida. Também não há consulta de versão da biblioteca nativa neste JAR; a versão exibida corresponde ao wrapper Java distribuído no projeto. Códigos simbólicos do SDK e scores são registrados, incluindo falhas de reconhecimento; um score não é interpretado como limiar próprio da aplicação.

Para investigar o defeito: registre inventário e comparações/identificação antes de qualquer escrita; importe as cópias estáveis; repita inventário e as duas comparações após o período em que ocorre a falha. Só então, se necessário, restaure um único ID de teste com autorização explícita e repita os comandos. Hash idêntico comprova igualdade dos bytes exportados, não qualidade nem capacidade de reconhecimento. Capture tentativas adicionais explicitamente; nenhuma conclusão física é presumida pelos testes automatizados.

## Controles de comparação sem escrita

O complemento acrescenta três comandos sem cadastro, exclusão, restauração, mudança de parâmetros ou persistência de amostras. Não execute a nova versão nem substitua o executável enquanto houver uma sessão de diagnóstico em andamento. A sessão já aberta continua usando a versão anterior; os comandos novos estarão disponíveis apenas em uma sessão futura com o executável atualizado.

Após encerrar a sessão anterior, execute `./mvnw.cmd -B -DskipTests package` para atualizar o JAR padrão usado pelo script; só então abra a próxima sessão `-Templates`. Durante esta entrega o empacotamento foi feito em diretório separado, preservando o JAR padrão em uso.

- `AUTOCOMPARAR <ID>` chama `GetTemplate(ID)`, `MatchTemplates(extraído, extraído)`, `MatchTemplateByID(ID, extraído)` e, após recuperar a cópia local, `MatchTemplates(extraído, SQLite)`, nessa ordem. Registra retornos e scores, ausência da cópia local e igualdade exata das representações. Não solicita captura. Se a cópia local estiver ausente ou ilegível, os resultados das comparações anteriores permanecem no relatório.
- `TESTAR_CAPTURA` captura uma primeira amostra e faz sua autocomparação. Solicita retirar o dedo e pressionar Enter antes de reapresentar o **mesmo dedo**. Após a segunda captura, compara primeira versus segunda e segunda versus ela mesma. Um retorno `ERROR_MATCHING` não interrompe as demais comparações; uma captura malsucedida impede comparações dependentes dela. Digitar `SAIR` no intervalo cancela somente a segunda captura; o console volta a aceitar comandos. EOF também cancela.
- `TESTAR_DISTINTOS` solicita **outro dedo** na segunda captura e compara primeira versus segunda, sem autocomparações adicionais. A escolha efetiva de dedos distintos depende do operador. O resultado é um controle negativo, não uma aprovação automática do equipamento.

As duas capturas registram qualidade, tamanho em caracteres, tamanho da representação UTF-8, validade Base64 pelo decodificador básico Java e tamanho decodificado. A validação Base64 também é feita nas comparações com templates extraídos e locais. O decodificador rejeita caracteres fora do alfabeto básico, espaços e quebras de linha; aceita padding omitido quando permitido pela API Java. Nenhuma string é aparada, normalizada ou substituída por bytes decodificados. Uma representação inválida é sinalizada, mas seu conteúdo original não vazio continua sendo enviado ao SDK para permitir investigar o erro de comparação. Templates ausentes/vazios não são enviados. Os bytes usados apenas para validar Base64 são zerados após a verificação; as strings exigidas pelo SDK ficam exclusivamente na memória da operação, sem campos persistentes, arquivos ou logs de conteúdo.

Base64 válida não comprova estrutura biométrica válida, compatibilidade ou reconhecimento. Qualidade e scores são exibidos como retornados, sem alterar limiares ou inferir a causa da falha. As assinaturas e a ordem de argumentos foram verificadas com `javap -c` no JAR Java 1.7.0 distribuído no projeto, sem carregar a biblioteca nativa.

A saída padrão e a saída de erro dos dois entrypoints console usam UTF-8 explícito. O script configura temporariamente as codificações de entrada/saída do PowerShell e as propriedades de codificação da JVM, restaurando as preferências do terminal ao terminar. Para relatórios de sessões futuras, use `Tee-Object` em PowerShell 7 ou grave explicitamente em UTF-8; arquivos já gerados com codificação incorreta não são convertidos por esta mudança.

Evidência informada pelo operador antes deste complemento: três templates acessíveis com hashes estáveis e importação concluída; nove identificações com `ERROR_NOT_IDENTIFIED`; nove capturas com `SUCCESS` e qualidade de 38 a 83; nove comparações por cada método (`MatchTemplates` e `MatchTemplateByID`) com `ERROR_MATCHING`, score zero. Esses resultados motivam os novos controles e não demonstram, isoladamente, falha de persistência, firmware ou SDK. Nenhum teste físico adicional foi realizado durante a implementação.

## Verificação automatizada

Os testes usam SQLite temporário, chave descartável protegida e leitor/SDK mockados. Execute a bateria direcionada e o teste JavaFX em invocação separada:

```powershell
.\mvnw.cmd -B '-Dtest=StudentBiometricServiceTest,BiometricDeviceManagerTest,BiometricAttendanceMonitorTest,ControlIdBiometricReaderTest,ControlIdDiagnosticTest,TemplateDiagnosticTest,BiometricTemplateSecurityTest' test
.\mvnw.cmd -B '-Dtest=StudentBiometricUiTest' '-Dwadahouse.biometricUiTest=true' test
.\mvnw.cmd -B -DskipTests package
```

Nenhum teste automatizado autoriza acesso a hardware real ou valida a causa da perda de reconhecimento. A aprovação física é assistida e permanece separada. Não houve alteração visual de FXML/CSS nesta entrega; a ferramenta nova é console, portanto as três resoluções desktop não se aplicam ao diagnóstico.

Validação da entrega em 30/11/2026: 132 testes distintos aprovados — serviço biométrico (39), monitor (34), coordenação exclusiva (8), adaptador SDK (35), diagnóstico legado (5), diagnóstico com banco (5), criptografia/ACL/bloqueio (5) e fluxo JavaFX de alunos (1, em invocação separada). Os testes direcionados foram corrigidos e repetidos somente nos componentes com falhas ou alterações. A criação das ACLs descartáveis exigiu execução fora do sandbox. O script de chave teve sintaxe e construção das regras ACL verificadas; não foi provisionada uma chave de produção. O executável padrão foi gerado com `-DskipTests package`. A suíte completa e a validação física não foram executadas.

Validação do complemento: 26 testes direcionados aprovados, apenas com SDK/repositórios mockados, cobrindo ordem dos argumentos, ausência de capturas em `AUTOCOMPARAR`, controles positivo/negativo, falhas e cancelamento de capturas, Base64 sem normalização, ausência de escrita e saída UTF-8 sobre streams Windows-1252. Comando: `./mvnw.cmd -B '-Dtest=TemplateDiagnosticTest,DiagnosticConsoleTest,ControlIdDiagnosticTest' test`. Sintaxe do script PowerShell verificada sem executá-lo. O JAR em uso foi preservado; a cópia executável do complemento foi empacotada isoladamente em `target/diagnostic-controls-build-20261130/target/wadahouse-0.1.0-SNAPSHOT.jar`, sem executar testes físicos ou abrir qualquer porta serial.

Validação do gerenciamento de chave: 65 testes distintos aprovados — `BiometricKeyServiceTest` (11), `BiometricTemplateSecurityTest` (5), `StudentBiometricServiceTest` (39), `AcademySettingsServiceTest` (9) e `AcademySettingsUiTest` (1). A suíte de serviços usou `./mvnw.cmd -B '-Dtest=BiometricKeyServiceTest,BiometricTemplateSecurityTest,StudentBiometricServiceTest,AcademySettingsServiceTest' test`; após corrigir a resolução da conta Windows na criação da ACL, repetiu-se apenas o teste do novo serviço e a interface em invocação separada: `./mvnw.cmd -B '-Dtest=AcademySettingsUiTest' '-Dwadahouse.settingsUiTest=true' test`. Foram verificados cancelamento da inicialização, reuso sem alterar bytes, seleção compatível, rascunho institucional preservado, rolagem, teclado e limites visuais em 1366×768, 1680×900 e 1920×1080. Corrigiram-se também os índices de linha dos rótulos do cartão do leitor, que estavam sobrepostos, sem alterar seu comportamento. O seletor nativo de arquivo foi exercitado pelo callback com caminhos temporários; não houve leitura de chave de produção nem acesso a hardware. A sintaxe do script foi validada sem executá-lo. O pacote foi gerado com `-DskipTests` em `target/biometric-key-management-build-20261130/target/wadahouse-0.1.0-SNAPSHOT.jar`, preservando o JAR da sessão em andamento. A suíte completa e a validação física continuam separadas.
