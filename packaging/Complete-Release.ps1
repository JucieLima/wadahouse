. "$PSScriptRoot/Common.ps1"
if(-not(Test-Path (Join-Path $script:ReleaseRoot 'installer-validation.json'))){throw 'Conclua a geração e validação do instalador antes de finalizar a entrega.'}
$validatedImage=Get-Content (Join-Path $script:ReleaseRoot 'app-image-validation.json') -Raw -Encoding UTF8 | ConvertFrom-Json
if($validatedImage.imageSha256 -ne (Get-ImageDigest (Join-Path $script:ReleaseRoot 'app-image/WadaHouse'))){throw 'A imagem foi alterada após a validação.'}
$validatedInstaller=Get-Content (Join-Path $script:ReleaseRoot 'installer-validation.json') -Raw -Encoding UTF8 | ConvertFrom-Json
if($validatedInstaller.installerSha256 -ne (Get-FileHash (Join-Path $script:ReleaseRoot "installer/WadaHouse-Setup-$script:ProductVersion-x64.exe") -Algorithm SHA256).Hash.ToLowerInvariant()){throw 'O instalador foi alterado após a validação.'}
$sources=Join-Path $script:ReleaseRoot 'sources';New-Item -ItemType Directory -Path $sources -Force | Out-Null
$sourceArchive=Join-Path $script:ToolRoot 'openjdk-sources.tar.gz'
Get-VerifiedDownload $script:Distribution.jdk.sourceUrl $sourceArchive $script:Distribution.jdk.sourceSha256
Copy-Item -LiteralPath $sourceArchive -Destination (Join-Path $sources 'OpenJDK21-Temurin-corresponding-sources.tar.gz') -Force
foreach($component in $script:Distribution.componentSources){
    $file=Join-Path $script:ToolRoot $component.name
    Get-VerifiedDownload $component.url $file $component.sha256
    Copy-Item -LiteralPath $file -Destination (Join-Path $sources $component.name) -Force
}
@'
Corresponding upstream sources accompany this distribution in this directory.
When redistributing the installer/app-image, preserve this sources directory,
THIRD-PARTY-NOTICES.txt, DEPENDENCIES.csv and the licenses included in the image.
No upstream libraries were modified. Replaceable nested JARs remain accessible
inside app/wadahouse-<version>.jar (ZIP); use the packaging scripts to relink an image.
Exact upstream URLs and archive checksums are pinned in packaging/distribution.json.
'@ | Set-Content (Join-Path $sources 'README.txt') -Encoding UTF8
Copy-Item -LiteralPath (Join-Path $PSScriptRoot 'biometric-inventory.json') -Destination $script:ReleaseRoot -Force
Copy-Item -LiteralPath (Join-Path $PSScriptRoot 'distribution.json') -Destination (Join-Path $script:ReleaseRoot 'build-toolchain.json') -Force
$image=Join-Path $script:ReleaseRoot 'app-image/WadaHouse'
$archive=Join-Path $script:ReleaseRoot "WadaHouse-AppImage-$script:ProductVersion-x64.zip"
if(Test-Path -LiteralPath $archive){[IO.File]::Delete($archive)}
Add-Type -AssemblyName System.IO.Compression
Add-Type -AssemblyName System.IO.Compression.FileSystem
[IO.Compression.ZipFile]::CreateFromDirectory($image,$archive,[IO.Compression.CompressionLevel]::Optimal,$true)
$root=[IO.Path]::GetFullPath($script:ReleaseRoot).TrimEnd('\')+'\'
Get-ChildItem -LiteralPath $script:ReleaseRoot -Recurse -File -Force | Where-Object { $_.Name -ne 'SHA256SUMS.txt' -and $_.Name -ne '.wadahouse-generated' } | Sort-Object FullName | ForEach-Object { (Get-FileHash -LiteralPath $_.FullName -Algorithm SHA256).Hash.ToLowerInvariant()+'  '+$_.FullName.Substring($root.Length).Replace('\','/') } | Set-Content -LiteralPath (Join-Path $script:ReleaseRoot 'SHA256SUMS.txt') -Encoding ASCII
Write-Output "Release: $script:ReleaseRoot"
