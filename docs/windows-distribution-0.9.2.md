# WadaHouse 0.9.2 — Consolidação da Integridade Biométrica, Segurança e Distribuição

Entrega de 07/12/2026. Referência preservada: `codex/windows-0.9.1` (`9452d47`). Desenvolvimento em `codex/integrity-security-0.9.2`, integrado localmente à `main` por avanço simples; checkpoint `codex/windows-0.9.2`; UUID de atualização preservado: `0eb56ae9-a665-4222-bafd-4beb011f49e1`. Não há migração destrutiva nem substituição de banco/chave existentes. As alterações de formato referem-se ao novo pacote de backup, não aos templates já criptografados no banco.

## Implementação e causas

A conferência anterior não garantia unicidade física global antes da gravação. O cadastro agora compara o candidato com todos os templates locais autenticados, inclusive de outros leitores, e com todos os IDs do leitor conectado, inclusive sem vínculo. A comparação usa o SDK; SHA-256 somente identifica cópias exatamente iguais e comprova integridade. Erros técnicos, referências inválidas, vínculos sem conteúdo verificável e mudanças de inventário interrompem a operação. Uma autoconferência SDK impede tratar referência inválida como simples ausência de correspondência. Nenhum limiar foi reduzido.

O fluxo efetivo exige três amostras mescladas e uma quarta independente. A antiga configuração CONVENTIONAL permanece legível, mas não permite gravar pelo fluxo inseguro anterior. A interface oferece somente o fluxo gerenciado; a assinatura legada sem interação recusa o cadastro com orientação. Vínculo/importação exige uma captura física correspondente ao ID selecionado e preserva o titular original do conteúdo local.

Configurações incorpora **Dispositivos biométricos**, diagnóstico interno, validação local sem leitor e auditoria de duplicidades somente leitura, com progresso, cancelamento e indicação de resultado parcial. A tabela identifica ambos os IDs, alunos, dedos e origens. Em Alunos, **Ver detalhes** mostra metadados reais, vínculo, origem registrada, estado da cópia local e conferências distintas: autenticação GCM/hash, presença por ID, igualdade de conteúdo e similaridade SDK. Datas de conferência são identificadas como atuais; não se inventa histórico ausente. Recuperação de template ausente é individual, confirmada, exige leitor/formato compatíveis e unicidade, sem sobrescrever IDs ou apagar templates desconhecidos.

Na transição do monitor havia uma janela entre verificar o pedido exclusivo e enfileirar a captura seguinte. A nova verificação é atômica com o pedido de passagem. O abandono de uma solicitação também limpa o estado corretamente. O timeout de 45 segundos foi mantido, assim como a espera pelo término natural da captura ociosa. Os logs registram tempo de aquisição e estado; não se atribui a falha à CPU/VirtualBox sem evidências. Capturas e cancelamentos nativos em andamento continuam aguardados antes de liberar o leitor.

### Backup e recuperação

**Configurações > Backup e recuperação** permite destino, senha própria, criação, verificação, exportação, histórico, último sucesso/desatualização, periodicidade e retenção. O snapshot usa a API de backup SQLite, incluindo commits no WAL. Somente a cópia é consolidada para journal DELETE; banco ativo e parâmetros de produção permanecem preservados. Uma barreira coordena conexões/transações e alterações dos arquivos essenciais durante a captura.

O pacote inclui banco, chave correspondente, marcador da instalação, preferências essenciais e uploads. Logotipo/dados institucionais são preservados pelo próprio banco. Exclui locks, logs, SDK, cópias recursivas, arquivos temporários e o segredo DPAPI/agendamento da máquina de origem. Banco, vínculos, identidade da instalação, chave, autenticação AES-GCM, hash e formato de todos os templates são conferidos antes de publicar a cópia.

Formato portátil `.wbackup`: cabeçalho `WADABAK2`, versão 1; PBKDF2-HMAC-SHA256 com 600.000 iterações, salt aleatório de 16 bytes e chave AES-256. Conteúdo em blocos AES-GCM de até 1 MiB, tags de 128 bits, nonce por bloco e cabeçalho/índice/tamanho autenticados; marcador final autenticado e rejeição de bytes excedentes. O manifesto fica dentro da área criptografada, com versão da aplicação, data, componentes, tamanhos e SHA-256. Limites de quantidade/tamanho e lista de componentes impedem extração arbitrária/Zip Slip. A senha exige ao menos 12 caracteres, é independente da senha administrativa e não acompanha o pacote. Perder essa senha impede a recuperação.

Agendamento em processo, a cada minuto, somente enquanto a aplicação estiver aberta; recupera atraso, tenta novamente após cinco minutos em caso de erro e informa a falha. A senha automática é protegida por DPAPI da conta Windows e arquivo privado. A retenção considera somente cópias criadas/autenticadas e ainda inalteradas, no diretório selecionado, e conserva pelo menos a última válida. Após recuperação, reconfigure o agendamento na conta de destino; use a senha original para abrir cópias de outra máquina.

O assistente independente não inicializa Spring nem provisiona banco/conta. Autentica e valida o pacote em diretório temporário privado antes de modificar o destino; exige exclusividade dos mesmos locks e confirmação. Preserva uma imagem anterior protegida em `.recovery-previous-*`, com hashes. Interrupção deixa marcador que impede abrir o banco; **Reverter recuperação interrompida** recupera a imagem anterior. O arquivo de lock raiz permanece no lugar durante a substituição. A chave recebe proteção da conta Windows de destino; ACLs da origem não são importadas. Se a conta de destino não puder ler o ambiente antigo, restaure em uma pasta nova/vazia sob a nova identidade, preservando o diretório original; não se toma posse da chave antiga automaticamente. Nenhuma operação de restauração acessa o leitor.

### Permissões, SDK e distribuição

O smoke com o runtime privado revelou que o logging do Spring podia criar o diretório de dados antes da configuração das ACLs. A preparação segura agora ocorre no EnvironmentPostProcessor, antes do logging, sem criar banco nem adquirir recursos do leitor.

Novos ambientes NTFS são restritos à conta operacional, SYSTEM e Administrators; chave e temporários criptográficos têm proteção exclusiva do titular. Ambientes existentes com grants genéricos são diagnosticados e não recebem reescrita silenciosa. A correção assistida, confirmada e elevada somente para o helper, restringe o ambiente à conta específica, conserva os locks e não transfere a chave de outra identidade. Nesse caso, use restauração assistida sob a nova conta.

O SDK deixou `Program Files\WadaHouse\app\biometric`, vulnerável à remoção da versão anterior, e passa a `Program Files\WadaHouse-SDK\ControlId\1.7.0`. O bootstrap verifica diretório/cadeia sem redirecionamentos, proprietário administrativo, ausência de escrita por usuários comuns, JAR conhecido, DLL conhecida e PE AMD64 **antes** de acrescentar o SDK ao classpath. SDK incompatível/inseguro não é executado; funcionalidades administrativas permanecem disponíveis.

O helper aceita pasta ou ZIP oficial, valida hashes sem executar o código e solicita UAC somente para a instalação dos componentes externos. O instalador agenda a preservação do SDK antigo reconhecido antes de remover o produto anterior. SDK, driver e BioUSB continuam fora do pacote; não há autorização presumida de redistribuição. BioUSB é apenas informado, sem instalação/início/parada automáticos. A [documentação C do fabricante](https://www.controlid.com.br/docs/idbio-pt/2_c_reference/) documenta comunicação direta pelo SDK; não comprova obrigatoriedade do serviço BioUSB.

Habilitação e COM são salvas pela interface. Prioridade: argumentos de inicialização, propriedades JVM/ambiente, configuração salva, padrões. A alteração exige recriação do adaptador; **Reiniciar com segurança** aguarda o fechamento normal. O diagnóstico interno reutiliza o acesso exclusivo da aplicação e não adquire novamente o lock da instalação. O diagnóstico independente usa runtime privado, exclusividade, códigos do fabricante e encerramento seguro. Relatórios UTF-8 não exportam templates, chaves ou senhas.

## Uso e atualização

1. Preserve banco e chave originais e uma cópia externa verificada; feche WadaHouse e diagnósticos.
2. Execute `dist/0.9.2/installer/WadaHouse-Setup-0.9.2-x64.exe`. Instalação por máquina, mesmo UUID, sem gestão/exclusão de ProgramData. Abra sob a conta operacional, sem elevação.
3. Se houver ACL antiga inadequada, use **Correção assistida de permissões** na contingência/assistente. Se a chave pertencer a outra conta, restaure um pacote autenticado sob a identidade de destino.
4. Em **Configurações > Dispositivos biométricos**, confira SDK/COM/habilitação. Para fornecer o SDK legítimo, selecione pasta ou ZIP e confirme a manutenção limitada. Salve e reinicie com segurança.
5. Crie e verifique um backup `.wbackup`; guarde a senha fora do computador e exporte uma cópia externa. A presença do arquivo no histórico e seu hash inalterado não substituem a autenticação com senha.

Recuperação sem abrir o banco, sob a conta operacional de destino:

```powershell
powershell -File "C:\Program Files\WadaHouse\app\Restore-WadaHouse.ps1"
```

Selecione pacote, senha, diretório e **Validar backup e templates** antes de confirmar. Instalação nova pode usar **Recuperar backup** sem cadastrar uma conta vazia. Em recuperação interrompida, use **Reverter recuperação interrompida**; não apague marcadores.

Diagnósticos independentes, com aplicativo fechado:

```powershell
powershell -File "C:\Program Files\WadaHouse\app\Verify-BiometricTemplates.ps1" -Report "$env:USERPROFILE\Documents\integridade-092.txt"
powershell -File "C:\Program Files\WadaHouse\app\Diagnose-Biometrics.ps1" -Port COM3 -Connect -Report "$env:USERPROFILE\Documents\biometria-092.txt"
```

O primeiro comprova descriptografia/integridade sem SDK/leitor; não comprova reconhecimento físico. O segundo executa comunicação básica não destrutiva. O SDK direto e os códigos SUCCESS/ERROR_MATCHING mantêm o contrato do fabricante; não se substitui comparação biométrica por igualdade de hashes.

## Verificações e artefatos

Foram verificados **287 cenários distintos em 20 classes**, em baterias direcionadas; os casos afetados por correções foram reexecutados. Não foi executada a suíte consolidada `verify`.

| Componentes | Cenários aprovados |
|---|---:|
| BackupCodecTest / BackupArchiveTest — autenticação, limites, corrupção, caminhos | 21 |
| BackupRecoveryTest / BackupSchedulerTest / SnapshotDataSourceTest — snapshot, restauração, falha/rollback, DPAPI, retenção | 11 |
| BiometricIntegrityPolicyTest — duplicidades, inventário parcial, erro técnico | 16 |
| ManagedEnrollmentTest — quatro capturas, falhas, importação/prova física, recuperação individual | 34 |
| StudentBiometricServiceTest — persistência, autorização, cancelamento e recuperação | 39 |
| BiometricDeviceManagerTest — exclusividade e corrida determinística entre consulta e captura | 13 |
| BiometricAttendanceMonitorTest / AttendanceAutomationTest / ControlIdBiometricReaderTest | 105 |
| SecureStorageTest / BiometricPreferencesEnvironmentTest / InstallationLockTest / ProductionSetupRecoveryTest | 23 |
| BiometricTemplateSecurityTest — chave e conteúdo criptografado | 5 |
| AccountProfileServiceTest / AcademySettingsServiceTest — serviços compartilhados afetados pela barreira do snapshot | 19 |
| MaintenanceUiTest — FXML, temas, tamanhos, rascunho, contingência e diálogo sem Spring | 1 |

Comandos principais: `./mvnw.cmd -B '-Dtest=<classes afetadas>' test`, UI em invocação separada com `-Dtest=MaintenanceUiTest -Dwadahouse.maintenanceUiTest=true`, construção `-DskipTests package`. Logs em `target/integrity-0.9.2-*.log`. A primeira execução encontrou problemas no fixture legado, consolidação WAL da cópia, logging anterior às ACLs e carregador FXML da contingência; foram corrigidos, sem flexibilizar a proteção de produção.

A app-image também passou no fluxo completo de produção com runtime privado: primeira configuração, login/reinício, PDF, serviços administrativos sem SDK, criação/autenticação de backup, restauração offline em destino novo, login recuperado, recusa de banco desaparecido e diagnóstico criptográfico instalado. O EXE nativo confirmou JVM privada e fechamento normal com PATH/JAVA_HOME isolados. O assistente independente abriu e fechou com o runtime privado sem inicializar Spring nem criar o diretório de destino.

`Enable-BiometricSdk.ps1 -ValidateOnly` foi executado em PowerShell 5.1 para pasta e ZIP oficial: hashes/JAR/PE AMD64 aprovados, sem instalar/executar o SDK. O diagnóstico da distribuição passou com runtime privado e DLL identificada como test double: SDK ausente, metadados, locks, códigos de retorno, término e inicialização administrativa com ERROR_NO_DEVICE. Nenhuma chamada automatizada usou a DLL do fabricante para comunicação física.

As telas reutilizam FXML, componentes do design system, PasswordInput, AsyncAction, AppDialog e temas existentes. Não houve redefinição de paletas, fontes ou dimensões dos diálogos. A manutenção usa a largura útil correspondente a janelas de 1366×768, 1680×900 e 1920×1080, descontadas navegação/decoração; rolagem vertical e ações em FlowPane. Evidências em `target/maintenance-0.9.2/`. O assistente também foi carregado sem criar o diretório de destino. Escalonamento real de Windows/DPI e outro monitor exigem conferência manual; capturas automatizadas não equivalem a essa homologação.

| Artefato | Caminho | SHA-256 |
|---|---|---|
| Instalador | `dist/0.9.2/installer/WadaHouse-Setup-0.9.2-x64.exe` | `cf998fbd91bb9142bc263129c5f5a46906f13da4acc532d1cb9a7de45c582771` |
| ZIP da app-image | `dist/0.9.2/WadaHouse-AppImage-0.9.2-x64.zip` | `db49edb05a706344fa0b004a263e472e54eff2747ffb630c47e9f0edf0e35cb3` |
| JAR da distribuição, sem SDK | `dist/0.9.2/app-image/WadaHouse/app/wadahouse-0.9.2.jar` | `1485024f735a1275c24206b9ae07812fcc94f0b1c4c2f67121388eede256d9eb` |

Manifesto conferido: `dist/0.9.2/SHA256SUMS.txt` (490 arquivos). JAR de compilação local também gerado em `target/wadahouse-0.9.2.jar`; o JAR distribuído exclui os componentes proprietários e o provisionamento de desenvolvedor. Utilize o EXE para operação com runtime/perfil de produção. Fontes correspondentes e licenças em `dist/0.9.2/sources` e na app-image. Os hashes dos instaladores 0.9.0/0.9.1 permaneceram inalterados.

A inspeção do MSI confirmou versão/x64, dois atalhos, UUID, downgrade bloqueado, ausência de gestão de ProgramData e execução da migração do SDK antes da remoção anterior. O payload de migração usa propriedade privada e o comando respeita o limite de tamanho da coluna MSI. Instalação real na VM continua pendente.

## Homologação física ainda pendente — checklist único

Os resultados físicos 11/11 relatados pelo operador pertencem à **0.9.1** e foram preservados como referência. Não houve acesso automatizado ao leitor real, banco operacional, templates reais ou VM nesta entrega. Conferir a 0.9.2 com banco isolado e assistência, preservando o template 900001:

1. Instalar/atualizar 0.9.1 para 0.9.2, confirmar SDK externo preservado, runtime privado e credenciais/dados existentes.
2. Criar instalação nova sob conta comum e conferir ACL de banco/config/chave, sem concessões a grupos genéricos.
3. Habilitar/COM pela interface, reiniciar, conectar/desconectar USB e confirmar administração disponível sem equipamento.
4. Cadastrar com quatro capturas; tentar a mesma digital no mesmo aluno com outro rótulo e em outro aluno: ambos bloqueados antes de gravar.
5. Repetir duplicidade existente somente no banco e somente no leitor/sem vínculo; conferir novo dedo distinto permitido.
6. Auditar inventário com duplicidade conhecida; conferir IDs/titulares/origens, progresso, cancelamento e resultado parcial sem alterações.
7. Conferir Ver detalhes, prova física para vínculo/importação e recuperação individual de ID ausente, sem sobrescrever divergentes nem excluir outros IDs.
8. Repetir monitor → cadastro/diagnóstico → monitor sob recursos limitados, cancelamentos e reinício; conferir tempos/estados nos logs e ausência de captura concorrente.
9. Criar/verificar/exportar backup com templates reais autorizados; comprovar descriptografia sem leitor, e conferir senha errada/pacote alterado recusados sem mudanças.
10. Restaurar em máquina/conta Windows diferente, sem banco/usuário previamente criado; conferir login, chave, dados e templates, retorno após interrupção e agendamento reconfigurado.
11. Conferir dois temas/resoluções/DPI e estabilidade após ociosidade prolongada, com leitura física e ausência de duplicação de frequência.

Instalador sem assinatura de código. Não declarar aprovação física ou de estabilidade ociosa antes dessas evidências. Não houve teste real de elevação UAC/MSI na VM nem transferência entre contas Windows nesta execução; a inspeção do pacote e os testes isolados verificam o código/caminhos correspondentes, com esses limites explícitos.
