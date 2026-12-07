# Correção da Inicialização Biométrica e Diagnóstico da Distribuição Windows 0.9.1

## Investigação e correções

A versão anterior descartava todas as exceções de abertura/bloqueio de
`config/biometric-installation.lock` e apresentava sempre “instalação em uso”.
A causa na VM foi confirmada pelo operador: o bloqueio principal abria
normalmente, mas a abertura do arquivo biométrico era negada pelo Windows.
O arquivo não possuía atributo somente leitura (`Archive, NotContentIndexed`).
Sua ACL concedia FullControl a Administradores/SYSTEM e somente ReadAndExecute
à conta comum via grupo Usuários. A conta operacional `DOMINIO\operador` não
tinha permissão de escrita. Portanto não era concorrência, arquivo de lock
remanescente nem dupla aquisição pelo launcher. A origem histórica dessa ACL
não foi determinada; não se atribui sua criação a um componente sem evidências.

Nos exemplos, substitua `DOMINIO\operador` pela conta operacional confirmada.
Com o aplicativo fechado, execute na VM, em PowerShell elevado, a correção
restrita ao arquivo (não executar recursivamente):

```powershell
icacls "C:\ProgramData\WadaHouse\config\biometric-installation.lock" /grant "DOMINIO\operador:(M)"
```

Depois use a conta operacional sem elevação e repita o diagnóstico. O instalador
não altera automaticamente ACLs do ambiente existente; a correção do código
melhora a ordem e a distinção de falhas, mas não substitui essa reparação de
permissão na instalação afetada. Banco, chave, templates e suas ACLs não são
modificados. Em outras instalações, use a conta específica autorizada.

O launcher nativo do jpackage utiliza processos pai/filho; a JVM pertence ao
filho. Isso, isoladamente, não indica duas instâncias Spring. Os bloqueios de
produção (`installation.lock`) e biométrico (`config/biometric-installation.lock`)
são arquivos distintos. Arquivos remanescentes não mantêm um bloqueio do SO após
encerramento/reinicialização.

- `StoragePaths` agora possui os dois bloqueios e os adquire antes do preflight
  SQLite e dos serviços. O leitor depende explicitamente desse ambiente.
  Elimina-se a aquisição tardia como componente independente do Spring.
- Preservados os caminhos e a exclusividade entre processos e diagnósticos.
  Nenhum arquivo de lock é excluído. Fechamento é idempotente e falha de
  inicialização libera os recursos já adquiridos.
- Concorrência, permissão e falha de armazenamento são distinguidas; as causas
  originais são mantidas nos logs. A contingência distingue também banco e acesso.
- SDK Java ausente/incompatível disponibiliza um adaptador indisponível, mantendo
  a administração. Falhas nativas continuam assíncronas, agora com causa no log.
  Falhas de comunicação orientam conferir USB, driver, porta COM e concorrentes.
- `TemplateDiagnostic` reutiliza a mesma posse antecipada do bloqueio.

## SDK e BioUSB

Mantidos PropertiesLauncher, `loader.path=app/biometric` e
`jna.library.path=app/biometric/native`. O SDK é externo e não redistribuído.
O script de habilitação continua extraindo a DLL AMD64 do CIDBio.jar fornecido
legitimamente pelo operador. Não são modificados PATH/Java globais.

A [documentação do SDK do fabricante](https://www.controlid.com.br/docs/idbio-pt/1_sdk/)
descreve a comunicação pela biblioteca C; a [referência oficial](https://www.controlid.com.br/docs/idbio-pt/2_c_reference/)
descreve seleção COM, Init e Terminate. Essas fontes não estabelecem BioUSB como
pré-requisito para SDK direto. Não se presume que ele seja obrigatório nem que
cause o erro observado. O estado do serviço é registrado; nenhuma ação automática
é executada sobre ele. Concorrência de outro programa/serviço pela COM requer
verificação assistida. O driver USB/COM e o encaminhamento USB do VirtualBox
continuam sujeitos à homologação física.

## Diagnóstico na instalação

Feche o WadaHouse e outros programas que usam o leitor. Execute com a mesma conta
Windows operacional, no PowerShell x64, sem Maven ou Java global:

```powershell
powershell -File "C:\Program Files\WadaHouse\app\Diagnose-Biometrics.ps1" -Port COM3
powershell -File "C:\Program Files\WadaHouse\app\Diagnose-Biometrics.ps1" -Port COM3 -Connect
```

A primeira modalidade verifica metadados sem carregar a DLL. `-Connect` também
carrega a DLL absoluta, confirma sua resolução e os módulos JNA, seleciona a COM,
inicializa, consulta modelo/firmware e encerra a sessão que adquiriu. Não assume
posse de sessão já inicializada. Os códigos do fabricante são registrados por
nome e número. SDK/DLL ausentes, falhas de carregamento ou bloqueio recusam a
operação e produzem relatório de falha.

O script consulta portas seriais e presença/estado de BioUSB. O relatório UTF-8
fica em Documentos; `-Report C:\caminho\relatorio.txt` escolhe outro destino novo.
Ele identifica JVM privada, arquitetura e localização/hash da DLL. Não consulta
nem altera templates, parâmetros, firmware, banco ou chave; não captura digitais
nem inclui credenciais ou número de série do equipamento. O relatório inclui
caminhos locais, que podem identificar a conta Windows; revise-os antes de
compartilhá-lo. O modo básico é separado dos diagnósticos legados com escrita.

## Atualização e retorno

1. Feche aplicativo/diagnósticos e preserve backup íntegro do diretório de dados
   completo. Não copie apenas o banco esquecendo chave e configuração.
2. Execute `dist/0.9.1/installer/WadaHouse-Setup-0.9.1-x64.exe` na VM. O UpgradeCode
   permanece `0eb56ae9-a665-4222-bafd-4beb011f49e1`.
3. Mantenha `C:\ProgramData\WadaHouse` e a mesma conta Windows operacional.
   Não execute o preparador de diretório vazio sobre a instalação existente.
4. Confira o SDK externo e reaplique `Enable-BiometricSdk.ps1` caso necessário.
   Faça o diagnóstico e depois execute com as opções de biometria/COM3 desejadas.

A referência Git `codex/windows-0.9.0` e os artefatos `dist/0.9.0` são preservados.
Downgrade automático é bloqueado; retorno exige procedimento assistido e backup,
sem apagar os dados. Nenhuma migração de esquema é introduzida nesta correção.
O instalador permanece sem assinatura digital, como a referência 0.9.0.

## Validação

101 cenários direcionados validados em `InstallationLockTest`,
`BiometricTemplateSecurityTest`, `ProductionSetupRecoveryTest`,
`BiometricAttendanceMonitorTest`, `ControlIdBiometricReaderTest`,
`DistributionDiagnosticTest` e `NativeLibraryEvidenceTest`. Houve uma falha de
compatibilidade no texto esperado do monitor; a mensagem foi ajustada e o cenário
passou na reexecução individual. Sem suíte Maven completa. Geração do JAR com
`-DskipTests`.

Na imagem distribuída, com JAVA_HOME vazio e PATH limitado ao Windows:

- Setup, persistência/reabertura, login, serviços administrativos, FXML dos dois
  temas, PDF e recusa de banco ausente passaram com dados fictícios isolados.
- Biometria habilitada sem SDK manteve a administração disponível.
- O diagnóstico executou no PowerShell 5.1 e runtime privado: SDK ausente,
  SDK externo presente, arquitetura AMD64, exclusividade e consulta/encerramento
  nativos com DLL simulada. Buffers liberados e zero consultas de templates.
- SDK externo com `ERROR_NO_DEVICE` simulado permitiu inicialização administrativa,
  recusou um segundo contexto e reiniciou após encerramento.
- O launcher nativo exibiu o login, confirmou a JVM da imagem e encerrou normalmente.
  A primeira tentativa ultrapassou os 45 s do harness durante a inicialização;
  repetiu-se somente a abertura, com tolerância de 120 s, sem falha funcional.
- Corrigido o carregamento explícito da biblioteca ZIP nos scripts de geração
  para PowerShell 5.1 em processo novo.
- Metadados MSI conferidos: versão 0.9.1, mesmo UpgradeCode, instalação por
  máquina em Program Files x64, dois atalhos, downgrade bloqueado e diretório
  ProgramData fora do gerenciamento do instalador. Assinatura: NotSigned.

Evidências locais, sem dados operacionais:
`target/biometric-0.9.1-final-tests.log`,
`target/biometric-0.9.1-message-test.log`,
`target/biometric-0.9.1-image-smoke.log`,
`target/biometric-0.9.1-native-final.log`,
`target/biometric-0.9.1-diagnostic-final.log` e os diretórios referenciados em
`dist/0.9.1/app-image-validation.json` e
`dist/0.9.1/biometric-diagnostic-validation.json`.

Artefatos: JAR local `target/wadahouse-0.9.1.jar`, imagem com runtime em
`dist/0.9.1/app-image/WadaHouse`, instalador
`dist/0.9.1/installer/WadaHouse-Setup-0.9.1-x64.exe` e ZIP portátil
`dist/0.9.1/WadaHouse-AppImage-0.9.1-x64.zip`. Hashes em
`dist/0.9.1/SHA256SUMS.txt`. Fontes/licenças acompanham a distribuição;
o SDK proprietário está excluído. Foram conferidos os 483 checksums, a presença
dos metadados ocultos no ZIP e a integridade do instalador 0.9.0 preservado.

SHA-256 do instalador:
`6f03657fe1ee487035f4a4e4643b97752c9dce7baa8fddc68c33c1d6d71afb2b`.

A comunicação física com o iDBio Pro na VM, incluindo o efeito do driver/BioUSB,
e a atualização efetiva da instalação Windows 10 permanecem pendentes de teste
manual assistido. Não há aprovação física presumida. Os testes automatizados
não acessaram banco, chave ou templates operacionais nem alteraram a VM.
