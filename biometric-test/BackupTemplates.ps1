#requires -Version 7.0
param([string]$Port = 'COM5')
$ErrorActionPreference = 'Stop'
$projectDirectory = Split-Path -Parent $PSScriptRoot
$directory = Join-Path $PSScriptRoot 'private-backups'
New-Item -ItemType Directory -Force $directory | Out-Null
$identity = [Security.Principal.WindowsIdentity]::GetCurrent().Name
$existingAcl = Get-Acl -LiteralPath $directory
$currentSid = [Security.Principal.WindowsIdentity]::GetCurrent().User
$rules = @($existingAcl.GetAccessRules($true,$true,[Security.Principal.SecurityIdentifier]))
$alreadyPrivate = $existingAcl.AreAccessRulesProtected -and $rules.Count -eq 1 -and $rules[0].IdentityReference -eq $currentSid -and $rules[0].AccessControlType -eq 'Allow' -and ($rules[0].FileSystemRights -band [Security.AccessControl.FileSystemRights]::FullControl) -eq [Security.AccessControl.FileSystemRights]::FullControl
if (-not $alreadyPrivate) {
    $acl = [Security.AccessControl.DirectorySecurity]::new()
    $acl.SetAccessRuleProtection($true, $false)
    $rule = [Security.AccessControl.FileSystemAccessRule]::new($identity,'FullControl','ContainerInherit,ObjectInherit','None','Allow')
    $acl.SetAccessRule($rule)
    Set-Acl -LiteralPath $directory -AclObject $acl
}
$destination = Join-Path $directory ('templates-' + (Get-Date -Format 'yyyyMMdd-HHmmss-fff') + '.dpapi')
$start = [Diagnostics.ProcessStartInfo]::new()
$start.FileName = if ($env:JAVA_HOME) { Join-Path $env:JAVA_HOME 'bin/java.exe' } else { 'java' }
$start.WorkingDirectory = $projectDirectory
$start.UseShellExecute = $false
$start.CreateNoWindow = $true
$start.RedirectStandardOutput = $true
$start.RedirectStandardError = $true
foreach ($argument in @(( '-Djna.library.path=' + (Join-Path $projectDirectory 'IDBIO_SDK/lib/C_C++/win64')),'-Dloader.main=br.com.wadahouse.service.biometric.controlid.ControlIdDiagnostic','-cp',(Join-Path $projectDirectory 'target/wadahouse-0.1.0-SNAPSHOT.jar'),'org.springframework.boot.loader.launch.PropertiesLauncher','--backup-export',$Port)) { $start.ArgumentList.Add($argument) }
$process = [Diagnostics.Process]::new()
$process.StartInfo = $start
$memory = [IO.MemoryStream]::new()
$plain = $null
$check = $null
try {
    $process.Start() | Out-Null
    $process.StandardOutput.BaseStream.CopyTo($memory)
    $failure = $process.StandardError.ReadToEnd()
    $process.WaitForExit()
    if ($process.ExitCode -ne 0 -or $memory.Length -eq 0) { throw 'Backup abortado; libere o leitor e confira a instalação do SDK. Nenhum conteúdo biométrico será exibido.' }
    $plain = $memory.ToArray()
    $protected = [Security.Cryptography.ProtectedData]::Protect($plain,$null,[Security.Cryptography.DataProtectionScope]::CurrentUser)
    [IO.File]::WriteAllBytes($destination,$protected)
    $check = [Security.Cryptography.ProtectedData]::Unprotect([IO.File]::ReadAllBytes($destination),$null,[Security.Cryptography.DataProtectionScope]::CurrentUser)
    if ([Convert]::ToBase64String($plain) -cne [Convert]::ToBase64String($check)) { throw 'Verificação do backup falhou; não iniciar validação física.' }
    Write-Output "Backup cifrado e releitura verificados: $destination"
    Write-Output 'Proteção DPAPI: somente esta conta Windows. Não é restauração homologada; não há importação automática.'
} finally {
    if ($plain) { [Array]::Clear($plain,0,$plain.Length) }
    if ($check) { [Array]::Clear($check,0,$check.Length) }
    $buffer = [ArraySegment[byte]]::new([byte[]]::new(0))
    if ($memory.TryGetBuffer([ref]$buffer)) { [Array]::Clear($buffer.Array,0,$buffer.Array.Length) }
    $memory.Dispose()
    $process.Dispose()
}
