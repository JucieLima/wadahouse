param(
    [Parameter(Mandatory=$true)][ValidateSet('EXTERNAL_WIN64','EXTERNAL_WIN32_X64','EMBEDDED_X64')][string]$Variant,
    [Parameter(Mandatory=$true)][string]$SdkDirectory,
    [string]$Port='COM5',
    [string]$Executable,
    [string]$LogPath
)
$ErrorActionPreference='Stop'
$previousInput=[Console]::InputEncoding;$previousConsole=[Console]::OutputEncoding;$previousOutput=$OutputEncoding
try {
    $utf8=New-Object Text.UTF8Encoding($false)
    [Console]::InputEncoding=$utf8;[Console]::OutputEncoding=$utf8;$OutputEncoding=$utf8

if([string]::IsNullOrWhiteSpace($Executable)) {
    $local=Join-Path $PSScriptRoot 'idbio-diagnostic.exe'
    $Executable=if(Test-Path -LiteralPath $local){$local}else{Join-Path $PSScriptRoot '../target/idbio-native/idbio-diagnostic.exe'}
}
if(-not (Test-Path -LiteralPath $Executable -PathType Leaf)){throw 'Executável C++ ausente. Compile antes da sessão ou informe -Executable.'}
$selection=& (Join-Path $PSScriptRoot 'PrepararVarianteIDBio.ps1') -Variant $Variant -SdkDirectory $SdkDirectory
Write-Output "Variante selecionada=$($selection.Variant); cópia privada=$($selection.Dll); hash=$($selection.SHA256)"
    $nativeArgs=@('--dll',$selection.Dll,'--variant',$selection.Variant,'--sha256',$selection.SHA256,'--port',$Port)
    if($LogPath){$nativeArgs+=@('--log',$ExecutionContext.SessionState.Path.GetUnresolvedProviderPathFromPSPath($LogPath))}
    & $Executable @nativeArgs
    if($LASTEXITCODE -ne 0){throw 'Diagnóstico nativo interrompido. Nenhuma recuperação automática será executada.'}
} finally {[Console]::InputEncoding=$previousInput;[Console]::OutputEncoding=$previousConsole;$OutputEncoding=$previousOutput}
