param([string]$Port = 'COM5', [switch]$SkipBuild, [switch]$ReadOnly)
$ErrorActionPreference = 'Stop'
$projectDirectory = Split-Path -Parent $PSScriptRoot
Push-Location $projectDirectory
try {
    if (-not $SkipBuild) {
        & ./mvnw.cmd -B -DskipTests package
        if ($LASTEXITCODE -ne 0) { throw 'Falha no empacotamento do diagnostico.' }
    }
    $java = if ($env:JAVA_HOME) { Join-Path $env:JAVA_HOME 'bin/java.exe' } else { 'java' }
    $diagnosticArgs = if ($ReadOnly) { @('--read-only', $Port) } else { @($Port) }
    $nativeDirectory = Join-Path $projectDirectory 'IDBIO_SDK/lib/C_C++/win64'
    & $java "-Djna.library.path=$nativeDirectory" '-Dloader.main=br.com.wadahouse.service.biometric.controlid.ControlIdDiagnostic' -cp target/wadahouse-0.1.0-SNAPSHOT.jar org.springframework.boot.loader.launch.PropertiesLauncher @diagnosticArgs
    if ($LASTEXITCODE -ne 0) { throw 'Diagnostico encerrado com erro; confira o codigo de retorno exibido.' }
} finally {
    Pop-Location
}
