param([Parameter(Mandatory)][string]$WindowsAccount,[string]$DataDirectory=(Join-Path $env:ProgramData 'WadaHouse'))
$ErrorActionPreference='Stop'
$identity=[Security.Principal.WindowsIdentity]::GetCurrent()
if(-not (New-Object Security.Principal.WindowsPrincipal($identity)).IsInRole([Security.Principal.WindowsBuiltInRole]::Administrator)){throw 'Execute este provisionamento como administrador; a operação cotidiana usa a conta operacional sem elevação.'}
if(-not [IO.Path]::IsPathRooted($DataDirectory)){throw 'Informe um caminho absoluto.'}
$directory=[IO.Path]::GetFullPath($DataDirectory)
$account=(New-Object Security.Principal.NTAccount($WindowsAccount)).Translate([Security.Principal.SecurityIdentifier])
if($account.Value -in @('S-1-1-0','S-1-5-11','S-1-5-32-545','S-1-5-32-546')){throw 'Informe uma conta operacional específica, não um grupo global.'}
if(Test-Path -LiteralPath $directory){
    if(@(Get-ChildItem -LiteralPath $directory -Force).Count -gt 0){throw 'Diretório existente com dados: nenhuma permissão será alterada. Preserve o ambiente e solicite avaliação específica da conta autorizada.'}
}else{New-Item -ItemType Directory -Path $directory | Out-Null}
$acl=New-Object Security.AccessControl.DirectorySecurity
$acl.SetAccessRuleProtection($true,$false)
$inherit=[Security.AccessControl.InheritanceFlags]'ContainerInherit,ObjectInherit'
foreach($sid in @('S-1-5-18','S-1-5-32-544')){
    $rule=New-Object Security.AccessControl.FileSystemAccessRule((New-Object Security.Principal.SecurityIdentifier($sid)),'FullControl',$inherit,'None','Allow');$acl.AddAccessRule($rule)
}
$acl.AddAccessRule((New-Object Security.AccessControl.FileSystemAccessRule($account,'Modify',$inherit,'None','Allow')))
$acl.SetOwner((New-Object Security.Principal.SecurityIdentifier('S-1-5-32-544')))
Set-Acl -LiteralPath $directory -AclObject $acl
Write-Output "Diretório preparado para $WindowsAccount. A chave será criada exclusivamente pela primeira configuração, sob a conta operacional."
