param([Parameter(Mandatory)][ValidateSet('SdkDirectory','SdkArchive','Permissions')][string]$Action,[Parameter(Mandatory)][string]$Path,[string]$WindowsAccount)
$ErrorActionPreference='Stop'
# Paths cannot contain quotes; passing literal -File arguments avoids evaluating operator-supplied code.
if($Path.Contains('"') -or ($WindowsAccount -and $WindowsAccount.Contains('"'))){throw 'Caminho ou conta inválidos.'}
$quoted='"'+[IO.Path]::GetFullPath($Path).TrimEnd('\')+'"'
if($Action -eq 'Permissions'){
 $script=Join-Path $PSScriptRoot 'Repair-DataPermissions.ps1'
 $arguments='-NoProfile -File "'+$script+'" -ConfirmRepair -DataDirectory '+$quoted+' -WindowsAccount "'+$WindowsAccount+'"'
}else{
 $script=Join-Path $PSScriptRoot 'Enable-BiometricSdk.ps1'
 $parameter=if($Action -eq 'SdkArchive'){'-SdkArchive'}else{'-SdkDirectory'}
 $arguments='-NoProfile -File "'+$script+'" -ConfirmLicensedLocalUse '+$parameter+' '+$quoted
}
$process=Start-Process -FilePath "$env:SystemRoot/System32/WindowsPowerShell/v1.0/powershell.exe" -ArgumentList $arguments -Verb RunAs -WindowStyle Hidden -PassThru -Wait
if($process.ExitCode -ne 0){throw 'Manutenção não concluída. Confira a seleção, feche o WadaHouse para corrigir permissões e tente novamente. Nenhum componente não validado será carregado.'}
Write-Output 'Manutenção concluída. Reinicie o WadaHouse sem elevação.'
