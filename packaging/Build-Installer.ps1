. "$PSScriptRoot/Common.ps1"
$jdk=Get-Toolchain -Installer
$image=Join-Path $script:ReleaseRoot 'app-image/WadaHouse'
$validationFile=Join-Path $script:ReleaseRoot 'app-image-validation.json'
if(-not(Test-Path -LiteralPath $validationFile)){throw 'Execute Test-AppImage.ps1 antes de gerar o instalador.'}
$validation=Get-Content -LiteralPath $validationFile -Raw -Encoding UTF8 | ConvertFrom-Json
if($validation.version -ne $script:ProductVersion -or $validation.imageSha256 -ne (Get-ImageDigest $image)){throw 'A app-image diverge da imagem testada. Execute novamente seu smoke test.'}
$work=New-BuildDirectory
$installer=Join-Path $script:ReleaseRoot 'installer';New-Item -ItemType Directory -Path $installer -Force | Out-Null
$resources=Join-Path $work 'installer-resources';New-Item -ItemType Directory -Path $resources | Out-Null
Copy-Item -LiteralPath (Join-Path $PSScriptRoot 'resources/overrides.wxi') -Destination $resources
$migration=Get-Content -LiteralPath (Join-Path $PSScriptRoot 'Enable-BiometricSdk.ps1') -Raw -Encoding UTF8
$migration=$migration.Substring($migration.IndexOf("`n")+1)
$migration='$SdkDirectory=Join-Path ([Environment]::GetFolderPath("ProgramFiles")) "WadaHouse/app/biometric"; $SdkArchive=""; $ConfirmLicensedLocalUse=$true; $MigrateLegacy=$true; $ValidateOnly=$false;' + "`n" + $migration
$encoded=[Convert]::ToBase64String([Text.Encoding]::Unicode.GetBytes($migration))
$template=Get-Content -LiteralPath (Join-Path $PSScriptRoot 'resources/main.wxs') -Raw -Encoding UTF8
$template.Replace('@WADA_SDK_MIGRATION@',$encoded) | Set-Content -LiteralPath (Join-Path $resources 'main.wxs') -Encoding UTF8
$oldPath=$env:PATH
try{
    $env:PATH=(Join-Path $script:ToolRoot $script:Distribution.wix.directory)+';'+$oldPath
    Invoke-Checked (Join-Path $jdk 'bin/jpackage.exe') @('--type','exe','--app-image',$image,'--name',$script:Distribution.product,'--app-version',$script:ProductVersion,'--vendor',$script:Distribution.vendor,'--description',$script:Distribution.description,'--icon',(Join-Path $script:ReleaseRoot 'WadaHouse.ico'),'--dest',$installer,'--install-dir','WadaHouse','--win-menu','--win-menu-group','WadaHouse','--win-shortcut','--win-upgrade-uuid',$script:Distribution.upgradeUuid,'--resource-dir',$resources,'--temp',(Join-Path $work 'installer-temp'),'--verbose')
    $built=Join-Path $installer "WadaHouse-$script:ProductVersion.exe"
    $final=Join-Path $installer "WadaHouse-Setup-$script:ProductVersion-x64.exe"
    Move-Item -LiteralPath $built -Destination $final -Force
    $msi=@(Get-ChildItem -LiteralPath $work -Recurse -File -Filter '*.msi') | Select-Object -First 1
    if($null -eq $msi){throw 'MSI intermediário não encontrado para conferir metadados.'}
    & "$PSScriptRoot/Test-Installer.ps1" -Msi $msi.FullName -InstallerExe $final
    Write-Output "Installer: $final"
}finally{$env:PATH=$oldPath}
