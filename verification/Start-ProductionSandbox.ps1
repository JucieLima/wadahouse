param(
    [string]$DataDirectory,
    [switch]$Resume
)
$ErrorActionPreference = 'Stop'
$projectDirectory = Split-Path -Parent $PSScriptRoot
[xml]$projectPom = Get-Content (Join-Path $projectDirectory 'pom.xml')
$jarPath = Join-Path $projectDirectory ('target\wadahouse-' + $projectPom.project.version + '.jar')
if (-not (Test-Path -LiteralPath $jarPath -PathType Leaf)) {
    throw 'Gere o executável antes: .\mvnw.cmd -B -DskipTests package'
}
if ([string]::IsNullOrWhiteSpace($DataDirectory)) {
    if ($Resume) { throw 'Para retomar, informe -DataDirectory com o caminho exibido na primeira execução.' }
    $DataDirectory = Join-Path ([IO.Path]::GetTempPath()) ('WadaHouse-Homologacao-' + [guid]::NewGuid().ToString('N'))
}
if (-not [IO.Path]::IsPathRooted($DataDirectory)) { throw 'Informe um diretório absoluto.' }
$sandboxDirectory = [IO.Path]::GetFullPath($DataDirectory)
if ((Test-Path -LiteralPath $sandboxDirectory) -and -not $Resume) {
    throw 'O diretório já existe. Escolha outro para uma instalação nova ou use -Resume para continuar a mesma homologação. Nada foi removido.'
}
Write-Output "Dados isolados: $sandboxDirectory"
Write-Output 'O banco de desenvolvimento será preservado. Leitor e automação estão desabilitados nesta homologação.'
# An inherited development key must never be reused by a clean production installation.
& java '-Dwadahouse.biometric.key-file=' -jar $jarPath '--spring.profiles.active=production' "--wadahouse.data-dir=$sandboxDirectory" '--wadahouse.biometric.enabled=false' '--wadahouse.automation.enabled=false'
exit $LASTEXITCODE
