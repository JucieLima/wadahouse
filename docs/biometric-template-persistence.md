# Persistência e diagnóstico dos templates biométricos

O SQLite passa a guardar a cópia primária dos templates dos cadastros concluídos. O equipamento mantém a cópia operacional. Não há sincronização, restauração, exclusão ou importação automática de digitais antigas.

## Preparação da chave

Execute uma vez, na conta Windows que executa o WadaHouse:

```powershell
.\biometric-test\InitializeBiometricKey.ps1
```

O script cria 32 bytes aleatórios em Base64 em `%LOCALAPPDATA%\WadaHouseSecrets\biometric.key`, com ACL exclusiva do titular, e configura a variável de usuário `WADAHOUSE_BIOMETRIC_KEY_FILE`. Reinicie o WadaHouse e o terminal para carregar a variável. Na sessão do script ela já está disponível. Não execute como administrador usando outra conta. O diretório deve ser reservado para esse segredo. Não compartilhe a chave em mensagens, logs ou Git.

Faça backup protegido da chave separado do backup do banco. Perder a chave impede recuperar os templates do banco; substituir a chave não recupera o acesso. Não existe fallback para texto puro, chave fixa ou geração silenciosa. Para restauração de backup, recupere a mesma chave e a ACL do titular. Rotação de chave não faz parte desta entrega.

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
| `IDENTIFICAR` | `CaptureAndIdentify`, sem registrar frequência |
| `RESTAURAR 123` | Solicita confirmação exata `RESTAURAR <série> 123`; grava apenas esse ID e compara a leitura posterior |
| `SAIR` | Encerra a sessão SDK e libera a instalação |

A restauração exige metadados de compatibilidade iguais (modelo, firmware, formato e versão Java do SDK). Pode substituir o ID selecionado, após confirmação explícita. Não apaga previamente o ID. Qualquer falha ou divergência de leitura exige conferência manual; não há repetição automática. Não atualize firmware nem modifique limiar, rotação, timeout ou buzzer durante a investigação.

O relatório mostra horário com offset, modelo, firmware, série, versão do wrapper Java 1.7.0, retorno de cada consulta de parâmetro, IDs, hashes e resultados executados. A biblioteca Java não oferece `CaptureTemplate`: a assinatura disponível é `CaptureImageAndTemplate().getTemplate()`. A imagem não é persistida nem exibida. Também não há consulta de versão da biblioteca nativa neste JAR; a versão exibida corresponde ao wrapper Java distribuído no projeto. Códigos simbólicos do SDK e scores são registrados, incluindo falhas de reconhecimento; um score não é interpretado como limiar próprio da aplicação.

Para investigar o defeito: registre inventário e comparações/identificação antes de qualquer escrita; importe as cópias estáveis; repita inventário e as duas comparações após o período em que ocorre a falha. Só então, se necessário, restaure um único ID de teste com autorização explícita e repita os comandos. Hash idêntico comprova igualdade dos bytes exportados, não qualidade nem capacidade de reconhecimento. Capture tentativas adicionais explicitamente; nenhuma conclusão física é presumida pelos testes automatizados.

## Verificação automatizada

Os testes usam SQLite temporário, chave descartável protegida e leitor/SDK mockados. Execute a bateria direcionada e o teste JavaFX em invocação separada:

```powershell
.\mvnw.cmd -B '-Dtest=StudentBiometricServiceTest,BiometricDeviceManagerTest,BiometricAttendanceMonitorTest,ControlIdBiometricReaderTest,ControlIdDiagnosticTest,TemplateDiagnosticTest,BiometricTemplateSecurityTest' test
.\mvnw.cmd -B '-Dtest=StudentBiometricUiTest' '-Dwadahouse.biometricUiTest=true' test
.\mvnw.cmd -B -DskipTests package
```

Nenhum teste automatizado autoriza acesso a hardware real ou valida a causa da perda de reconhecimento. A aprovação física é assistida e permanece separada. Não houve alteração visual de FXML/CSS nesta entrega; a ferramenta nova é console, portanto as três resoluções desktop não se aplicam ao diagnóstico.

Validação da entrega em 30/11/2026: 132 testes distintos aprovados — serviço biométrico (39), monitor (34), coordenação exclusiva (8), adaptador SDK (35), diagnóstico legado (5), diagnóstico com banco (5), criptografia/ACL/bloqueio (5) e fluxo JavaFX de alunos (1, em invocação separada). Os testes direcionados foram corrigidos e repetidos somente nos componentes com falhas ou alterações. A criação das ACLs descartáveis exigiu execução fora do sandbox. O script de chave teve sintaxe e construção das regras ACL verificadas; não foi provisionada uma chave de produção. O executável padrão foi gerado com `-DskipTests package`. A suíte completa e a validação física não foram executadas.
