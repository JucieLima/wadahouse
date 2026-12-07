param([string]$SdkDirectory,[string]$SdkArchive,[switch]$ConfirmLicensedLocalUse,[switch]$MigrateLegacy,[switch]$ValidateOnly)
$ErrorActionPreference='Stop'
if(-not $ConfirmLicensedLocalUse){throw 'Confirme o direito de uso local do SDK com -ConfirmLicensedLocalUse. Não há autorização de redistribuição.'}
$identity=[Security.Principal.WindowsIdentity]::GetCurrent()
$jarHash='1792f3c8aa359c244ac45049f7838642eaba661c731d8e60b1d72b7b19eae474'
$dllHash='76b4e5d43b69e5da3b7cfffc9ff3c575fc288f761fd00fe3abc89f1cd0333a5f'
Add-Type -AssemblyName System.IO.Compression
Add-Type -AssemblyName System.IO.Compression.FileSystem
if($SdkArchive){
 if($SdkDirectory -or $MigrateLegacy){throw 'Selecione somente um arquivo oficial ou uma pasta SDK.'}
 $official=[IO.Compression.ZipFile]::OpenRead([IO.Path]::GetFullPath($SdkArchive))
 try{
  $candidates=@($official.Entries | Where-Object { $_.FullName.Replace('\','/') -match '(^|/)lib/java/CIDBio\.jar$' })
  if($candidates.Count -ne 1 -or $candidates[0].Length -gt 16777216){throw 'Arquivo oficial não contém um único CIDBio.jar compatível.'}
  $stream=$candidates[0].Open();$memory=[IO.MemoryStream]::new();try{$buffer=[byte[]]::new(65536);while(($read=$stream.Read($buffer,0,$buffer.Length)) -gt 0){if($memory.Length+$read -gt 16777216){throw "SDK excedeu o limite permitido."};$memory.Write($buffer,0,$read)};$jarBytes=$memory.ToArray()}finally{$stream.Dispose();$memory.Dispose()}
 }finally{$official.Dispose()}
}else{
 if(-not $SdkDirectory){throw 'Informe a pasta SDK ou o ZIP oficial.'}
 $source=Join-Path $SdkDirectory $(if($MigrateLegacy){'CIDBio.jar'}else{'lib/java/CIDBio.jar'})
 if(-not(Test-Path -LiteralPath $source)){if($MigrateLegacy){return};throw 'CIDBio.jar não encontrado no SDK selecionado.'}
 if((Get-Item -LiteralPath $source).Length -gt 16777216){throw 'Tamanho do SDK inválido.'}
 $jarBytes=[IO.File]::ReadAllBytes($source)
}
$sha=[Security.Cryptography.SHA256]::Create()
try{$actualJar=([BitConverter]::ToString($sha.ComputeHash($jarBytes))).Replace('-','').ToLowerInvariant()}finally{$sha.Dispose()}
if($actualJar -ne $jarHash){throw 'SDK não corresponde à versão 1.7.0 auditada. Os componentes existentes foram preservados.'}
$jarMemory=[IO.MemoryStream]::new($jarBytes,$false);$zip=[IO.Compression.ZipArchive]::new($jarMemory,[IO.Compression.ZipArchiveMode]::Read)
try{
 $entry=$zip.GetEntry('win32-x86-64/cidbio.dll');if($null -eq $entry){throw 'Biblioteca x64 ausente.'}
 $memory=[IO.MemoryStream]::new();$stream=$entry.Open();try{$stream.CopyTo($memory)}finally{$stream.Dispose()};$native=$memory.ToArray();$memory.Dispose()
 $offset=[BitConverter]::ToInt32($native,60);if([BitConverter]::ToUInt16($native,$offset+4) -ne 0x8664){throw 'Biblioteca não é AMD64.'}
 $sha=[Security.Cryptography.SHA256]::Create();try{$hash=([BitConverter]::ToString($sha.ComputeHash($native))).Replace('-','').ToLowerInvariant()}finally{$sha.Dispose()};if($hash -ne $dllHash){throw 'Integridade da biblioteca nativa não confirmada.'}
}finally{$zip.Dispose();$jarMemory.Dispose()}
if($ValidateOnly){Write-Output 'SDK 1.7.0, JAR e DLL AMD64 validados por SHA-256. Nenhum componente instalado ou executado.';return}
if(-not ([Security.Principal.WindowsPrincipal]::new($identity)).IsInRole([Security.Principal.WindowsBuiltInRole]::Administrator)){throw 'Somente a instalação do SDK exige elevação. O WadaHouse deve operar sem privilégios administrativos.'}
$base=Join-Path ([Environment]::GetFolderPath('ProgramFiles')) 'WadaHouse-SDK'
$destination=Join-Path $base 'ControlId/1.7.0'
$acl=[Security.AccessControl.DirectorySecurity]::new();$acl.SetAccessRuleProtection($true,$false)
$inherit=[Security.AccessControl.InheritanceFlags]'ContainerInherit,ObjectInherit'
foreach($sid in @('S-1-5-18','S-1-5-32-544')){$acl.AddAccessRule([Security.AccessControl.FileSystemAccessRule]::new([Security.Principal.SecurityIdentifier]::new($sid),'FullControl',$inherit,'None','Allow'))}
$acl.AddAccessRule([Security.AccessControl.FileSystemAccessRule]::new([Security.Principal.SecurityIdentifier]::new('S-1-5-32-545'),'ReadAndExecute',$inherit,'None','Allow'))
$acl.SetOwner([Security.Principal.SecurityIdentifier]::new('S-1-5-32-544'))
$fileAcl=[Security.AccessControl.FileSecurity]::new();$fileAcl.SetAccessRuleProtection($true,$false);$fileAcl.SetOwner([Security.Principal.SecurityIdentifier]::new('S-1-5-32-544'))
foreach($sid in @('S-1-5-18','S-1-5-32-544')){$fileAcl.AddAccessRule([Security.AccessControl.FileSystemAccessRule]::new([Security.Principal.SecurityIdentifier]::new($sid),'FullControl','Allow'))}
$fileAcl.AddAccessRule([Security.AccessControl.FileSystemAccessRule]::new([Security.Principal.SecurityIdentifier]::new('S-1-5-32-545'),'ReadAndExecute','Allow'))

foreach($directory in @($base,(Join-Path $base 'ControlId'),$destination,(Join-Path $destination 'native'))){if((Test-Path -LiteralPath $directory) -and ((Get-Item -LiteralPath $directory -Force).Attributes -band [IO.FileAttributes]::ReparsePoint)){throw 'Diretório SDK não pode ser um link.'}}
New-Item -ItemType Directory -Path $base -Force | Out-Null
Set-Acl -LiteralPath $base -AclObject $acl
if(Test-Path -LiteralPath $destination){
 $existingJar=Join-Path $destination 'CIDBio.jar';$existingDll=Join-Path $destination 'native/cidbio.dll'
 if((Test-Path -LiteralPath $existingJar) -and (Test-Path -LiteralPath $existingDll) -and (Get-FileHash -LiteralPath $existingJar -Algorithm SHA256).Hash -eq $jarHash -and (Get-FileHash -LiteralPath $existingDll -Algorithm SHA256).Hash -eq $dllHash){foreach($folder in @((Join-Path $base 'ControlId'),$destination,(Join-Path $destination 'native'))){Set-Acl -LiteralPath $folder -AclObject $acl}
  foreach($file in @($existingJar,$existingDll)){if((Get-Item -LiteralPath $file -Force).Attributes -band [IO.FileAttributes]::ReparsePoint){throw 'Componentes SDK não podem ser links.'};Set-Acl -LiteralPath $file -AclObject $fileAcl}
  Write-Output 'SDK persistente íntegro; componentes preservados e permissões restritas conferidas.';return}
 throw 'Há componentes divergentes no destino persistente. Preserve-os e solicite conferência; não haverá sobrescrita automática.'
}
$parent=Join-Path $base 'ControlId';New-Item -ItemType Directory -Path $parent -Force | Out-Null;Set-Acl -LiteralPath $parent -AclObject $acl
$incoming=Join-Path $parent ('.incoming-'+[guid]::NewGuid().ToString('N'))
New-Item -ItemType Directory -Path (Join-Path $incoming 'native') | Out-Null
Set-Acl -LiteralPath $incoming -AclObject $acl
[IO.File]::WriteAllBytes((Join-Path $incoming 'CIDBio.jar'),$jarBytes)
[IO.File]::WriteAllBytes((Join-Path $incoming 'native/cidbio.dll'),$native)
Set-Acl -LiteralPath (Join-Path $incoming 'native') -AclObject $acl
Set-Acl -LiteralPath (Join-Path $incoming 'CIDBio.jar') -AclObject $fileAcl
Set-Acl -LiteralPath (Join-Path $incoming 'native/cidbio.dll') -AclObject $fileAcl
Move-Item -LiteralPath $incoming -Destination $destination
Write-Output "SDK 1.7.0 x64 instalado em $destination. Ele será preservado em atualizações. Configure a porta e habilite a biometria em Configurações. Nenhuma comunicação com o leitor foi iniciada."
