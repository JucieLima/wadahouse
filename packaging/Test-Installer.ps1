param([Parameter(Mandatory)][string]$Msi,[Parameter(Mandatory)][string]$InstallerExe)
. "$PSScriptRoot/Common.ps1"
$windowsInstaller=New-Object -ComObject WindowsInstaller.Installer
$database=$windowsInstaller.OpenDatabase([IO.Path]::GetFullPath($Msi),0)
$view=$database.OpenView('SELECT `Property`, `Value` FROM `Property`');$view.Execute()
$properties=@{};while($row=$view.Fetch()){$properties[$row.StringData(1)]=$row.StringData(2)}
if($properties['ProductVersion'] -ne $script:ProductVersion){throw 'Versão MSI divergente.'}
if($properties['ALLUSERS'] -ne '1'){throw 'O instalador deve ser por máquina.'}
if(([string]$properties['UpgradeCode']).Trim('{}') -ne $script:Distribution.upgradeUuid){throw 'UUID de atualização divergente.'}
$view=$database.OpenView("SELECT ``Directory`` FROM ``Directory`` WHERE ``Directory``='ProgramFiles64Folder'");$view.Execute();if($null -eq $view.Fetch()){throw 'Destino Program Files x64 não confirmado.'}
$view=$database.OpenView("SELECT ``Action`` FROM ``CustomAction`` WHERE ``Action``='JpDisallowDowngrade'");$view.Execute();if($null -eq $view.Fetch()){throw 'Proteção contra downgrade não confirmada.'}
$view=$database.OpenView('SELECT `Name` FROM `Shortcut`');$view.Execute();$shortcuts=0;while($row=$view.Fetch()){$shortcuts++};if($shortcuts -lt 2){throw 'Atalhos de menu/desktop não confirmados.'}
$view=$database.OpenView("SELECT ``Directory`` FROM ``Directory`` WHERE ``Directory``='CommonAppDataFolder'");$view.Execute();if($null -ne $view.Fetch()){throw 'O MSI não deve gerenciar/remover o diretório de dados.'}
$view=$database.OpenView('SELECT `Action`, `Sequence` FROM `InstallExecuteSequence`');$view.Execute();$sequence=@{};while($row=$view.Fetch()){$sequence[$row.StringData(1)]=$row.IntegerData(2)}
foreach($name in @('InstallInitialize','WadaPreserveSdk','InstallExecute','RemoveExistingProducts','InstallFiles','InstallFinalize')){if(-not $sequence.ContainsKey($name)){throw "Ação MSI ausente: $name"}}
if(-not($sequence['InstallInitialize'] -lt $sequence['WadaPreserveSdk'] -and $sequence['WadaPreserveSdk'] -lt $sequence['InstallExecute'] -and $sequence['InstallExecute'] -lt $sequence['RemoveExistingProducts'] -and $sequence['RemoveExistingProducts'] -lt $sequence['InstallFiles'])){throw 'Migração do SDK deve ocorrer antes da remoção da versão anterior.'}
$view=$database.OpenView("SELECT ``Type`` FROM ``CustomAction`` WHERE ``Action``='WadaPreserveSdk'");$view.Execute();$action=$view.Fetch();if($null -eq $action -or (($action.IntegerData(1) -band 3072) -ne 3072)){throw 'Migração deve ser adiada e não personificada.'}
$view=$database.OpenView("SELECT ``Target`` FROM ``CustomAction`` WHERE ``Action``='WadaSdkCommand'");$view.Execute();$setter=$view.Fetch();if($null -eq $setter -or $setter.StringData(1).Length -gt 255 -or -not $setter.StringData(1).Contains('[WadaSdkMigrationPayload]')){throw 'Comando de migração excede o limite da tabela MSI.'}
$payload=[Text.Encoding]::Unicode.GetString([Convert]::FromBase64String($properties['WadaSdkMigrationPayload']));if(-not $payload.Contains('1792f3c8aa359c244ac45049f7838642eaba661c731d8e60b1d72b7b19eae474')){throw 'Payload de migração sem a verificação do SDK reconhecido.'}
[ordered]@{version=$properties['ProductVersion'];name=$properties['ProductName'];vendor=$properties['Manufacturer'];upgradeUuid=$properties['UpgradeCode'];allUsers=$properties['ALLUSERS'];language=$properties['ProductLanguage'];programFilesX64=$true;downgradeBlocked=$true;shortcuts=$shortcuts;programDataUnmanaged=$true;sdkMigrationBeforeRemoval=$true;signature=(Get-AuthenticodeSignature -LiteralPath $InstallerExe).Status.ToString();installerSha256=(Get-FileHash -LiteralPath $InstallerExe -Algorithm SHA256).Hash.ToLowerInvariant()} | ConvertTo-Json | Set-Content (Join-Path $script:ReleaseRoot 'installer-validation.json') -Encoding UTF8
$view=$null;$database=$null;$windowsInstaller=$null;[GC]::Collect();[GC]::WaitForPendingFinalizers()
Write-Output 'MSI metadata and preservation checks: OK (package inspected, not installed).'
