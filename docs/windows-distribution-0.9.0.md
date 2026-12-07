# WadaHouse — Empacotamento autossuficiente e distribuição Windows 0.9.0.

## Resultado e escopo

Distribuição Windows x64 para **homologação operacional**, com app-image, runtime
privado e instalador EXE. Não é a versão estável 1.0.0. O funcionamento acadêmico e
administrativo não depende de Java/JavaFX/Maven/Studio externos. A biometria exige
SDK e driver obtidos legitimamente em separado; **não é declarada autossuficiente**.

Base preservada: `ae23b89`, checkpoint `codex/pre-packaging-0.9.0`, após a homologação
`b27f7f3`. Branch: `codex/windows-distribution-0.9.0`. Referência final do código:
tag `codex/windows-0.9.0` (`git rev-parse codex/windows-0.9.0`). Nenhum banco operacional,
chave, template ou ambiente anterior foi alterado. SDK ZIP/pasta continuam fora do
Git. Artefatos de `dist/` e ferramentas baixadas em `target/` não são versionados.

## Estratégia técnica e versões

- **Maven 0.9.0 é a fonte da versão**: nome do JAR, build-info/Sobre, launcher,
  ProductVersion do Windows, MSI e scripts usam esse valor. Para 0.9.1/1.0.0, alterar
  a versão do POM e regenerar, mantendo o UUID. Não há atualizador automático.
- JDK de distribuição: **Eclipse Temurin 21.0.13.1+2, Windows x64**, portátil,
  GPLv2 com Classpath Exception. O Oracle 21.0.3 local não foi redistribuído.
  URLs e SHA-256 estão em [distribution.json](../packaging/distribution.json).
- `jlink`: conjunto conservador `java.se`, `java.desktop` (incluído em java.se),
  `jdk.localedata`/pt-BR, charsets, criptografia, acesso nativo e provedores com
  `--bind-services`. Reflexão, SPI e carregamento dinâmico complementam o resultado
  estático registrado em `dist/0.9.0/jdeps.txt`; não se buscou redução extrema.
- JavaFX **21.0.13** vem dos JARs Maven OpenJFX, com nativos Windows; Spring Boot
  **3.5.16**, SQLite JDBC **3.54.1.0**, JasperReports **7.1.1**, OpenPDF
  **1.3.43.jaspersoft.2** e fontes DejaVu foram preservados. Inventário completo:
  `dist/0.9.0/DEPENDENCIES.csv` (**70 JARs**, licenças e hashes).
- `jpackage` do Temurin 21; **WiX 3.14.1.8722** portátil. A documentação do
  [JDK 21](https://docs.oracle.com/en/java/javase/21/jpackage/packaging-overview.html)
  exige WiX 3.x; o suporte a WiX 4/5 surgiu no JDK 24. Foi usado o
  [release oficial 3.14.1](https://github.com/wixtoolset/wix3/releases/tag/wix3141rtm),
  sem instalação global, alteração de PATH global ou interferência em outros projetos.
- O ícone ICO é renderizado do **mesmo glifo FXML oficial** usado pelo WadaHouse,
  com a identidade original; não foi inventada uma marca ou identidade empresarial.
  Fabricante nos metadados: WadaHouse, nome já existente do projeto.

O launcher gráfico não abre console. Usa caminhos `$APPDIR`, runtime privado e
PropertiesLauncher para permitir uma biblioteca biométrica local autorizada em
`app/biometric`. `production` é selecionado na configuração do launcher. A cópia
distribuída do JAR exclui CIDBio, jarmode-tools (ferramenta de desenvolvimento) e
DeveloperProvisioning; o JAR Maven original permanece disponível para desenvolvimento.
Não há bancos, credenciais, dados fictícios, chave ou fixtures de smoke no pacote.

Única alteração de configuração de execução: em `application-production.properties`,
a biometria passou a exigir habilitação explícita, para a distribuição funcionar sem
o SDK proprietário. As rotinas de negócio, captura e reconhecimento não mudaram.

## Instalação, permissões e atualização

Destino padrão: `%ProgramFiles%\WadaHouse`. Dados: `%ProgramData%\WadaHouse`, pela
estrutura `StoragePaths` existente: database, config, security, uploads, backups e
logs. A execução cotidiana usa a conta operacional **sem elevação**. O instalador
é por máquina, registra o produto e a desinstalação e cria atalhos de menu e desktop.

Antes da primeira execução, o administrador precisa definir explicitamente a conta
Windows operacional autorizada, que pode ser diferente da conta instaladora:

```powershell
# Executar em PowerShell elevado; substituir pela conta real autorizada.
powershell -File 'C:\Program Files\WadaHouse\app\Prepare-DataDirectory.ps1' -WindowsAccount 'DOMINIO\operador'
```

O script aceita somente diretório novo/vazio. Preserva ambientes com dados e não
amplia silenciosamente ACLs existentes. Remove a herança no diretório preparado,
autoriza Modify à conta indicada e FullControl a SYSTEM/Administrators; não concede
acesso a Everyone/Users. **Não cria a chave.** A primeira configuração deve ser
executada pela conta operacional, para manter a ACL de proprietário da chave.
Várias contas internas do aplicativo podem usar essa identidade Windows; compartilhar
a chave entre identidades Windows distintas exige avaliação específica, não ACL global.

O provisionamento da conta é um **passo administrativo separado**, pois o instalador
não deve adivinhar qual usuário de outra conta Windows estará autorizado. O aplicativo
não deve ser iniciado antes de concluir esse passo. O cenário instalado com outra conta
operacional permanece para homologação assistida.

UUID estável: **`0eb56ae9-a665-4222-bafd-4beb011f49e1`**. Não regenerar em cada build.
O override nativo [overrides.wxi](../packaging/resources/overrides.wxi) mantém upgrades
e **bloqueia downgrades**, que o jpackage 21 permite por padrão. O MSI não gerencia
ProgramData, portanto não contém instruções para removê-lo ou repovoá-lo. Sua
desinstalação remove aplicativo/runtime/atalhos, preservando os dados. A reinstalação
deve localizar a mesma instalação persistente; nunca apagar marcadores para forçar setup.
Fechar o aplicativo antes de atualizar; permanecem os mecanismos nativos de arquivos
em uso do Windows Installer. Upgrade real e ciclo desinstalar/reinstalar ainda não
foram executados em VM limpa.

## Biometria e licenças

Inspeção estática do SDK fornecido: wrapper CIDBio 1.7.0 contém DLLs x64/x86 e Linux.
`lib/C_C++/win64/libcidbio.dll` tem PE **0x8664**, importando ADVAPI32, KERNEL32,
msvcrt e SETUPAPI do Windows. O driver INF/CAT fornecido é Virtual COM 2.0.0.1,
usa `usbser.sys`, VID_3036/PID_0002. Não foi executado nem atualizado SDK, firmware,
driver ou leitor. Detalhes: [biometric-inventory.json](../packaging/biometric-inventory.json).

Não foi encontrada concessão explícita de redistribuição na documentação/local SDK
ou na [referência pública Control iD](https://www.controlid.com.br/docs/idbio-pt/).
CIDBio.jar, DLLs proprietárias e drivers **não foram incluídos**. O procedimento
`app/Enable-BiometricSdk.ps1` exige SDK legítimo fornecido pelo operador e confirmação
de direito de uso local; isso não equivale a uma licença de redistribuição. Driver
oficial é instalado separadamente. Depois, habilitar explicitamente:

```powershell
WadaHouse.exe --wadahouse.biometric.enabled=true --wadahouse.biometric.serial-port=COM5
```

Substituir pela porta efetiva. JNA 4.5.1 foi incluído sob a opção Apache-2.0; o SHA-1
do JAR fornecido coincide com o Maven Central oficial. A integração física e o
comportamento com SDK instalado ficam para a próxima homologação assistida.

Avisos de cada JAR, licenças documentais/fontes/SecLists e avisos originais Temurin
estão na imagem (`app/licenses`, `app/THIRD-PARTY-NOTICES.txt`, `runtime/legal`,
`runtime/NOTICE`). O runtime conserva suas bibliotecas nativas como fornecidas,
incluindo o CRT Windows. OpenJFX usa GPLv2+Classpath Exception; Jasper LGPLv3;
OpenPDF LGPLv2.1/MPL2.0; DejaVu Bitstream/Arev; SecLists MIT. Fontes correspondentes
de OpenJDK, OpenJFX, Jasper e OpenPDF acompanham `dist/0.9.0/sources/`.
Ao redistribuir os binários, **acompanhar também sources, avisos e licenças**;
as bibliotecas não foram modificadas e os JARs aninhados continuam substituíveis.

Não há certificado legítimo de assinatura de código fornecido: executável e instalador
estão **sem assinatura**. SmartScreen/editor desconhecido pode ser exibido. Nenhuma
proteção do Windows foi desabilitada ou recebeu exclusões para gerar os artefatos.

## Validação realizada e limites

- Build Maven com `-DskipTests package`: sucesso. Não foi executada a suíte consolidada.
- Fluxo reproduzível completo: build → jlink → app-image → smoke → EXE → inspeção MSI → hashes.
- Runtime privado: JAVA_HOME removido e PATH limitado a System32; `jvm.dll` carregada
  da própria imagem, cwd arbitrário e operação com token Windows sem elevação.
- Perfil production, ausência de CIDBio/developer/demo, SQLite, setup inicial, dois
  temas, chave protegida, PDF fictício de recuperação, reinício e login persistente.
- Instalação concluída com banco ausente foi recusada, sem recriação silenciosa.
- EXE nativo abre o login da instalação isolada e encerra normalmente. O assistente
  de instalação nova também foi exercitado pelo fixture JavaFX usando os mesmos
  JARs e runtime da imagem. Fixtures e dados de teste não são redistribuídos.
- MSI inspecionado sem instalação: versão 0.9.0, Program Files x64, UUID correto,
  dois atalhos, bloqueio de downgrade e ausência de componentes de dados ProgramData.
  Avisos ICE69 de atalhos provêm do template nativo; build concluído com sucesso.

As telas FXML de Alunos e Usuários e seus serviços acadêmicos/administrativos também
foram carregados com autenticação válida e sem CIDBio. A criação de PrinterJob
confirmou a infraestrutura AWT/Windows no runtime privado; nenhum documento foi
enviado a impressora. Log adicional: `ACADEMIC_ADMIN_FXML_NO_SDK_OK` e
`AWT_PRINT_INFRASTRUCTURE_OK`.

Não foi instalada/desinstalada uma aplicação sobre o computador operacional ou a VM
Windows 10 existente. Não havia VM Windows limpa previamente identificada/preparada;
as VMs existentes foram apenas listadas e preservadas. **Permanecem pendentes**:
instalação e atalhos reais em Windows limpo sem ferramentas, UAC e conta operacional
distinta, desinstalação/reinstalação/upgrade real preservando dados, impressão em
driver/dispositivo e homologação física do leitor. O MSI foi inspecionado, não
executado; esses cenários não são declarados aprovados.

O instalador mantém o idioma nativo en-US: os recursos padrão do jpackage 21 têm
en/de/ja/zh-CN, sem pt-BR. Não se criou um instalador próprio nem personalização
extensa; o aplicativo permanece em português brasileiro.

## Reprodução e artefatos

Em PowerShell Windows x64 autorizado a executar scripts locais, a partir do projeto:

```powershell
powershell -File .\packaging\Build-Distribution.ps1
# Operações separadas:
powershell -File .\packaging\Build-AppImage.ps1
powershell -File .\packaging\Test-AppImage.ps1
powershell -File .\packaging\Build-Installer.ps1
powershell -File .\packaging\Complete-Release.ps1
```

Os scripts obtêm ferramentas oficiais portáteis com hashes fixados, sem instalação
global. É necessário acesso à Internet no primeiro build; caches ficam em target.
Não usar `-SkipBuild` após alterações de código. O instalador recusa imagem cujo hash
não corresponda à imagem aprovada pelo smoke test. Limpeza de artefatos limita-se
ao diretório gerado em dist e recusa evidência de banco/chave.

| Artefato | Bytes | SHA-256 |
| --- | ---: | --- |
| [app-image/WadaHouse/WadaHouse.exe](../dist/0.9.0/app-image/WadaHouse/WadaHouse.exe) | 436,224 | `23ec880ddaa9c78ffed680126d7f444f413d79c19a12a203b8cf60c4bfdfd0c8` |
| [WadaHouse-AppImage-0.9.0-x64.zip](../dist/0.9.0/WadaHouse-AppImage-0.9.0-x64.zip) | 104,822,119 | `22a8a632b5875d15613b75bcfbd1780a52b0b7a61c01e15d9355278c7bc237e1` |
| [installer/WadaHouse-Setup-0.9.0-x64.exe](../dist/0.9.0/installer/WadaHouse-Setup-0.9.0-x64.exe) | 105,771,008 | `c82faf004331699bae5e0ff66656ed2f36ddfb5b00940d9d4c0937e0c724f09f` |

App-image completa: **190,311,994 bytes**.
[Manifesto de todos os arquivos](../dist/0.9.0/SHA256SUMS.txt),
[avisos](../dist/0.9.0/THIRD-PARTY-NOTICES.txt),
[inventário](../dist/0.9.0/DEPENDENCIES.csv) e [fontes correspondentes](../dist/0.9.0/sources/README.txt).

Evidências fictícias: [setup Kimura](../target/distribution-smoke/d0004f3e716e4b82b8e6d26ff69fe929/evidence/setup-KIMURA_WADA.png), [tema original](../target/distribution-smoke/d0004f3e716e4b82b8e6d26ff69fe929/evidence/setup-ORIGINAL.png), [login existente](../target/distribution-smoke/d0004f3e716e4b82b8e6d26ff69fe929/evidence/existing-login.png) e [PDF fictício](../target/distribution-smoke/d0004f3e716e4b82b8e6d26ff69fe929/evidence/recovery-fictitious.pdf).


Logs locais: `target/distribution-final.log` e `target/distribution-smoke-final.log`.
Metadados verificáveis: `app-image-validation.json`, `installer-validation.json`,
`build-toolchain.json`, inventários e `SHA256SUMS.txt` na pasta da versão.
