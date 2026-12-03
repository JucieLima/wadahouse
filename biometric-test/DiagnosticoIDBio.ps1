param([string]$Port = 'COM5', [switch]$SkipBuild, [switch]$ReadOnly, [switch]$Templates, [string]$DataDirectory, [switch]$Buzzer)
$ErrorActionPreference = 'Stop'
if (([int]$ReadOnly.IsPresent + [int]$Templates.IsPresent + [int]$Buzzer.IsPresent) -gt 1) { throw 'Escolha somente um modo: -ReadOnly, -Templates ou -Buzzer.' }
$previousInputEncoding = [Console]::InputEncoding
$previousConsoleEncoding = [Console]::OutputEncoding
$previousOutputEncoding = $OutputEncoding
$projectDirectory = Split-Path -Parent $PSScriptRoot
Push-Location $projectDirectory
try {
    $utf8 = New-Object System.Text.UTF8Encoding($false)
    [Console]::InputEncoding = $utf8
    [Console]::OutputEncoding = $utf8
    $OutputEncoding = $utf8
    if (-not $SkipBuild) {
        & ./mvnw.cmd -B -DskipTests package
        if ($LASTEXITCODE -ne 0) { throw 'Falha no empacotamento do diagnostico.' }
    }
    $java = if ($env:JAVA_HOME) { Join-Path $env:JAVA_HOME 'bin/java.exe' } else { 'java' }
    if ($Templates -and [string]::IsNullOrWhiteSpace($DataDirectory)) { throw 'Informe -DataDirectory com o diretório do banco existente da instalação.' }
    $diagnosticArgs = if ($Templates) { @($DataDirectory, $Port) } elseif ($ReadOnly) { @('--read-only', $Port) } elseif ($Buzzer) { @('--buzzer-console', $Port) } else { @($Port) }
    $mainClass = if ($Templates) { 'br.com.wadahouse.service.biometric.controlid.TemplateDiagnostic' } else { 'br.com.wadahouse.service.biometric.controlid.ControlIdDiagnostic' }
    $nativeDirectory = Join-Path $projectDirectory 'IDBIO_SDK/lib/C_C++/win64'
    & $java '-Dfile.encoding=UTF-8' '-Dsun.stdout.encoding=UTF-8' '-Dsun.stderr.encoding=UTF-8' "-Djna.library.path=$nativeDirectory" "-Dloader.main=$mainClass" -cp target/wadahouse-0.1.0-SNAPSHOT.jar org.springframework.boot.loader.launch.PropertiesLauncher @diagnosticArgs
    if ($LASTEXITCODE -ne 0) { throw 'Diagnostico encerrado com erro; confira o codigo de retorno exibido.' }
} finally {
    [Console]::InputEncoding = $previousInputEncoding
    [Console]::OutputEncoding = $previousConsoleEncoding
    $OutputEncoding = $previousOutputEncoding
    Pop-Location
}
