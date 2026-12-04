param(
    [Parameter(Mandatory=$true)][ValidateSet('EXTERNAL_WIN64','EXTERNAL_WIN32_X64','EMBEDDED_X64')][string]$Variant,
    [string]$Port='COM5',
    [string]$SdkDirectory=(Join-Path (Split-Path -Parent $PSScriptRoot) 'IDBIO_SDK'),
    [string]$JavaExecutable='C:/Program Files/Java/jdk-21/bin/java.exe'
)
$ErrorActionPreference='Stop'
$root=Split-Path -Parent $PSScriptRoot
$jar=Join-Path $root 'target/wadahouse-0.1.0-SNAPSHOT.jar'
if (-not (Test-Path -LiteralPath $jar)) { throw 'Executável ausente. Execute .\mvnw.cmd -B -DskipTests package antes da sessão.' }
if (-not (Test-Path -LiteralPath $JavaExecutable)) { throw 'Informe -JavaExecutable com caminho absoluto para o Java 21 x64 instalado.' }
# This script never builds, changes operational configuration or starts a second SDK process.
& $JavaExecutable '-Dfile.encoding=UTF-8' '-Dsun.stdout.encoding=UTF-8' '-Dsun.stderr.encoding=UTF-8' '-Dloader.main=br.com.wadahouse.service.biometric.controlid.IsolationDiagnostic' -cp $jar org.springframework.boot.loader.launch.PropertiesLauncher $Variant $SdkDirectory $Port
if ($LASTEXITCODE -ne 0) { throw 'Experimento interrompido. Confira a evidência de módulos e os retornos; nenhuma recuperação automática será executada.' }
