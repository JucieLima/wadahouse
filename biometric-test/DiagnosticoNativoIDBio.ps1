param(
    [Parameter(Mandatory=$true)][ValidateSet('EXTERNAL_WIN64','EXTERNAL_WIN32_X64','EMBEDDED_X64')][string]$Variant,
    [Parameter(Mandatory=$true)][string]$SdkDirectory,
    [string]$Port='COM5',
    [string]$Executable=(Join-Path $PSScriptRoot '../target/idbio-native/idbio-diagnostic.exe')
)
$ErrorActionPreference='Stop'
if(-not (Test-Path -LiteralPath $Executable)){throw 'Executável C++ ausente. Compile antes da sessão ou informe -Executable.'}
$selection=& (Join-Path $PSScriptRoot 'PrepararVarianteIDBio.ps1') -Variant $Variant -SdkDirectory $SdkDirectory
Write-Output "Variante selecionada=$($selection.Variant); cópia privada=$($selection.Dll); hash=$($selection.SHA256)"
& $Executable --dll $selection.Dll --variant $selection.Variant --sha256 $selection.SHA256 --port $Port
if($LASTEXITCODE -ne 0){throw 'Diagnóstico nativo interrompido. Nenhuma recuperação automática será executada.'}
