param([Parameter(Mandatory)][string]$WindowsAccount,[string]$DataDirectory=(Join-Path $env:ProgramData 'WadaHouse'),[Parameter(Mandatory)][switch]$ConfirmRepair)
$ErrorActionPreference='Stop'
if(-not $ConfirmRepair){throw 'Confirme a correção assistida das permissões do ambiente existente.'}
$identity=[Security.Principal.WindowsIdentity]::GetCurrent()
if(-not ([Security.Principal.WindowsPrincipal]::new($identity)).IsInRole([Security.Principal.WindowsBuiltInRole]::Administrator)){throw 'Execute somente esta manutenção como administrador.'}
$root=[IO.Path]::GetFullPath($DataDirectory).TrimEnd('\');if($root.Length -le 3 -or -not(Test-Path -LiteralPath (Join-Path $root 'config/installation.properties'))){throw 'Ambiente existente WadaHouse não reconhecido.'}
$forbidden=@([Environment]::GetFolderPath('UserProfile'),[Environment]::GetFolderPath('CommonApplicationData'),[Environment]::GetFolderPath('ProgramFiles'),[Environment]::GetFolderPath('System'),[Environment]::GetFolderPath('Windows'),(Split-Path -Parent ([Environment]::GetFolderPath('UserProfile'))))
if($root -in $forbidden){throw 'Diretório geral do computador não pode ser tratado como ambiente de dados.'}
$account=[Security.Principal.NTAccount]::new($WindowsAccount).Translate([Security.Principal.SecurityIdentifier])
if($account.Value -in @('S-1-1-0','S-1-5-11','S-1-5-32-545','S-1-5-32-546','S-1-5-32-544','S-1-5-18')){throw 'Informe a conta operacional específica.'}
$entries=[Collections.Generic.List[object]]::new();$pending=[Collections.Generic.Stack[string]]::new();$pending.Push($root)
while($pending.Count -gt 0){
 $path=$pending.Pop();$item=Get-Item -LiteralPath $path -Force
 if($item.Attributes -band [IO.FileAttributes]::ReparsePoint){throw 'Link encontrado. Nenhuma ACL será modificada.'}
 $entries.Add($item)
 if($item.PSIsContainer){foreach($child in Get-ChildItem -LiteralPath $path -Force){
  $relative=$child.FullName.Substring($root.Length).TrimStart('\')
  if($relative -match '(^|\\)security(\\|$)' -or $relative.StartsWith('.recovery-previous-') -or $relative -match '(^|\\)\.backup-work-' -or $relative -eq 'config\automatic-backup.secret'){continue}
  $pending.Push($child.FullName)
 }}
}
# The installation lock is never removed. Refuse a running application even during an elevated repair.
$stream=[IO.File]::Open((Join-Path $root 'installation.lock'),[IO.FileMode]::OpenOrCreate,[IO.FileAccess]::Write,[IO.FileShare]::ReadWrite)
$lockPath=Join-Path $root 'installation.lock';if(-not($entries | Where-Object FullName -eq $lockPath)){$entries.Add((Get-Item -LiteralPath $lockPath -Force))}
$locked=$false
try{
 $stream.Lock(0,[long]::MaxValue);$locked=$true
 foreach($entry in $entries){
  $relative=$entry.FullName.Substring($root.Length).TrimStart('\')
  # Key and security directory remain individually protected. Moving/restoring a key is a separate operation.
  if($relative -match '(^|\\)security(\\|$)' -or $relative.StartsWith('.recovery-previous-') -or $relative -match '(^|\\)\.backup-work-' -or $relative -eq 'config\automatic-backup.secret'){continue}
  $acl=if($entry.PSIsContainer){[Security.AccessControl.DirectorySecurity]::new()}else{[Security.AccessControl.FileSecurity]::new()}
  $acl.SetAccessRuleProtection($true,$false);$acl.SetOwner([Security.Principal.SecurityIdentifier]::new('S-1-5-32-544'))
  $inherit=if($entry.PSIsContainer){[Security.AccessControl.InheritanceFlags]'ContainerInherit,ObjectInherit'}else{[Security.AccessControl.InheritanceFlags]::None}
  foreach($sid in @('S-1-5-18','S-1-5-32-544')){$acl.AddAccessRule([Security.AccessControl.FileSystemAccessRule]::new([Security.Principal.SecurityIdentifier]::new($sid),'FullControl',$inherit,'None','Allow'))}
  $acl.AddAccessRule([Security.AccessControl.FileSystemAccessRule]::new($account,'Modify',$inherit,'None','Allow'))
  Set-Acl -LiteralPath $entry.FullName -AclObject $acl
 }
 $security=Join-Path $root 'security'
 if(Test-Path -LiteralPath $security){
  try{
   $securityAcl=Get-Acl -LiteralPath $security
   $securityOwner=$securityAcl.GetOwner([Security.Principal.SecurityIdentifier])
   $grants=@($securityAcl.GetAccessRules($true,$true,[Security.Principal.SecurityIdentifier]) | Where-Object { $_.AccessControlType -eq 'Allow' -and $_.IdentityReference.Value -ne $securityOwner.Value })
   if($grants.Count -gt 0){
    if($securityOwner.Value -ne $account.Value){throw 'A área de segurança pertence a outra conta. Use a restauração assistida para transferir o ambiente.'}
    $private=[Security.AccessControl.DirectorySecurity]::new();$private.SetAccessRuleProtection($true,$false);$private.AddAccessRule([Security.AccessControl.FileSystemAccessRule]::new($account,'FullControl','Allow'));Set-Acl -LiteralPath $security -AclObject $private
   }
  }catch [UnauthorizedAccessException]{Write-Output 'Área de segurança privada preservada sem alterações. O aplicativo verificará o acesso da conta operacional.'}
 }
 Write-Output 'Permissões do ambiente corrigidas para a conta operacional. Banco, conteúdo dos arquivos, chave e ACLs da área de segurança foram preservados. Reinicie sem elevação.'
}finally{if($locked){$stream.Unlock(0,[long]::MaxValue)};$stream.Dispose()}
