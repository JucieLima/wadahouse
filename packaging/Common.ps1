$ErrorActionPreference = 'Stop'
Set-StrictMode -Version Latest
$script:ProjectRoot = Split-Path -Parent $PSScriptRoot
$script:Distribution = Get-Content (Join-Path $PSScriptRoot 'distribution.json') -Raw -Encoding UTF8 | ConvertFrom-Json
[xml]$script:ProjectPom = Get-Content (Join-Path $script:ProjectRoot 'pom.xml')
$script:ProductVersion = [string]$script:ProjectPom.project.version
if ($env:OS -ne 'Windows_NT' -or -not [Environment]::Is64BitProcess) { throw 'Use PowerShell Windows x64.' }
if ($script:ProductVersion -notmatch '^\d+\.\d+\.\d+$') { throw 'A versão Maven de distribuição deve ser numérica, sem SNAPSHOT.' }
$script:ToolRoot = Join-Path $script:ProjectRoot 'target/packaging-tools'
$script:ReleaseRoot = Join-Path $script:ProjectRoot ('dist/' + $script:ProductVersion)

function Invoke-Checked([string]$Executable, [string[]]$Arguments) {
    & $Executable @Arguments | ForEach-Object { Write-Host $_ }
    if ($LASTEXITCODE -ne 0) { throw "Falha em $Executable (código $LASTEXITCODE)." }
}
function Get-VerifiedDownload([string]$Url,[string]$File,[string]$Sha256) {
    if (-not (Test-Path -LiteralPath $File)) { Invoke-WebRequest -Uri $Url -OutFile $File }
    if ((Get-FileHash -LiteralPath $File -Algorithm SHA256).Hash.ToLowerInvariant() -ne $Sha256.ToLowerInvariant()) { throw "Checksum divergente: $File" }
}
function Get-Toolchain([switch]$Installer) {
    New-Item -ItemType Directory -Force $script:ToolRoot | Out-Null
    $jdk = Join-Path $script:ToolRoot $script:Distribution.jdk.directory
    if (-not (Test-Path -LiteralPath (Join-Path $jdk 'bin/jpackage.exe'))) {
        $archive = Join-Path $script:ToolRoot 'temurin-pinned.zip'
        Get-VerifiedDownload $script:Distribution.jdk.url $archive $script:Distribution.jdk.sha256
        Expand-Archive -LiteralPath $archive -DestinationPath (Join-Path $script:ToolRoot 'temurin') -Force
    }
    $release = Get-Content (Join-Path $jdk 'release') -Raw
    if ($release -notmatch 'IMPLEMENTOR="Eclipse Adoptium"' -or $release -notmatch 'OS_ARCH="x86_64"' -or $release -notmatch 'JAVA_VERSION="21\.') { throw 'O runtime exige Temurin 21 x64 verificado.' }
    foreach ($tool in @('java','javac','jar','jdeps','jlink','jpackage')) {
        if (-not (Test-Path -LiteralPath (Join-Path $jdk "bin/$tool.exe"))) { throw "Ferramenta ausente: $tool" }
    }
    if ($Installer) {
        $wix = Join-Path $script:ToolRoot $script:Distribution.wix.directory
        if (-not (Test-Path -LiteralPath (Join-Path $wix 'light.exe'))) {
            $archive = Join-Path $script:ToolRoot 'wix314-binaries.zip'
            Get-VerifiedDownload $script:Distribution.wix.url $archive $script:Distribution.wix.sha256
            Expand-Archive -LiteralPath $archive -DestinationPath $wix -Force
        }
    }
    return $jdk
}
function New-BuildDirectory {
    $path = Join-Path $script:ProjectRoot ('target/packaging-build/' + [guid]::NewGuid().ToString('N'))
    New-Item -ItemType Directory -Path $path -Force | Out-Null
    return $path
}
function Reset-GeneratedDirectory([string]$Path) {
    $full = [IO.Path]::GetFullPath($Path)
    $allowed = [IO.Path]::GetFullPath((Join-Path $script:ProjectRoot 'dist')) + [IO.Path]::DirectorySeparatorChar
    if (-not $full.StartsWith($allowed,[StringComparison]::OrdinalIgnoreCase)) { throw 'Destino fora de dist.' }
    if (Test-Path -LiteralPath $full) {
        if (-not (Test-Path -LiteralPath (Join-Path $full '.wadahouse-generated'))) { throw "Destino existente sem marcador de build: $full" }
        if (@(Get-ChildItem -LiteralPath $full -Recurse -File -Force | Where-Object { $_.Name -like '*.db' -or $_.Name -like '*.key' -or $_.Name -eq 'installation.properties' }).Count -gt 0) { throw 'Há evidência de dados no destino: a limpeza foi recusada.' }
        Remove-Item -LiteralPath $full -Recurse -Force
    }
    New-Item -ItemType Directory -Path $full -Force | Out-Null
    Set-Content -LiteralPath (Join-Path $full '.wadahouse-generated') -Value 'Generated application artifacts only.'
}
function Get-ImageDigest([string]$Directory) {
    $root=[IO.Path]::GetFullPath($Directory).TrimEnd('\')+'\'
    $lines=@(Get-ChildItem -LiteralPath $Directory -Recurse -File -Force | Sort-Object FullName | ForEach-Object { (Get-FileHash -LiteralPath $_.FullName -Algorithm SHA256).Hash.ToLowerInvariant()+'  '+$_.FullName.Substring($root.Length).Replace('\','/') })
    $sha=[Security.Cryptography.SHA256]::Create()
    try{return ([BitConverter]::ToString($sha.ComputeHash([Text.Encoding]::UTF8.GetBytes(($lines -join "`n"))))).Replace('-','').ToLowerInvariant()}finally{$sha.Dispose()}
}
