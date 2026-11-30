param([string]$KeyFile = (Join-Path $env:LOCALAPPDATA 'WadaHouseSecrets/biometric.key'),
      [string]$DataDirectory = $(if ($env:WADAHOUSE_DATA_DIR) { $env:WADAHOUSE_DATA_DIR } else { Join-Path $env:LOCALAPPDATA 'WadaHouse' }))
$ErrorActionPreference = 'Stop'
# Run once, as the Windows account that runs the application. Never writes the key to stdout.
if ((Test-Path -LiteralPath (Join-Path $DataDirectory 'wadahouse.db')) -or
    (Test-Path -LiteralPath (Join-Path $DataDirectory 'biometric-key-location.properties'))) {
    throw 'Instalação existente: utilize Configurações > Segurança biométrica para validar o banco e localizar a chave original. Este script só pré-configura instalações novas.'
}
if ($env:WADAHOUSE_BIOMETRIC_KEY_FILE -or [Environment]::GetEnvironmentVariable('WADAHOUSE_BIOMETRIC_KEY_FILE', 'User')) {
    throw 'Já há uma localização de chave configurada. Não crie outra; localize a chave original em Configurações.'
}
if (Test-Path -LiteralPath $KeyFile) { throw 'Chave já existe. Não substitua a chave de um banco existente.' }
$directory = Split-Path -Parent ([IO.Path]::GetFullPath($KeyFile))
$identity = [Security.Principal.WindowsIdentity]::GetCurrent().User
if (Test-Path -LiteralPath $directory) {
    throw 'O diretório de segredos já existe. Preserve essa evidência e localize a chave original; nenhuma ACL foi alterada.'
} else { New-Item -ItemType Directory -Path $directory | Out-Null }
$acl = New-Object Security.AccessControl.DirectorySecurity
$acl.SetOwner($identity)
$acl.SetAccessRuleProtection($true, $false)
$acl.AddAccessRule((New-Object Security.AccessControl.FileSystemAccessRule($identity, 'FullControl', 'ContainerInherit,ObjectInherit', 'None', 'Allow')))
Set-Acl -LiteralPath $directory -AclObject $acl
$bytes = New-Object byte[] 32
$rng = [Security.Cryptography.RandomNumberGenerator]::Create()
try {
    $rng.GetBytes($bytes)
    $stream = [IO.File]::Open($KeyFile, [IO.FileMode]::CreateNew, [IO.FileAccess]::Write, [IO.FileShare]::None)
    try { $encoded = [Text.Encoding]::ASCII.GetBytes([Convert]::ToBase64String($bytes)); $stream.Write($encoded, 0, $encoded.Length) }
    finally { $stream.Dispose(); if ($encoded) { [Array]::Clear($encoded, 0, $encoded.Length) } }
} finally { [Array]::Clear($bytes, 0, $bytes.Length); $rng.Dispose() }
$fileAcl = New-Object Security.AccessControl.FileSecurity
$fileAcl.SetOwner($identity)
$fileAcl.SetAccessRuleProtection($true, $false)
$fileAcl.AddAccessRule((New-Object Security.AccessControl.FileSystemAccessRule($identity, 'FullControl', 'Allow')))
Set-Acl -LiteralPath $KeyFile -AclObject $fileAcl
[Environment]::SetEnvironmentVariable('WADAHOUSE_BIOMETRIC_KEY_FILE', [IO.Path]::GetFullPath($KeyFile), 'User')
$env:WADAHOUSE_BIOMETRIC_KEY_FILE = [IO.Path]::GetFullPath($KeyFile)
Write-Host 'Chave criada com ACL exclusiva do titular. Reinicie o WadaHouse para carregar a configuração. Faça backup seguro da chave separado do banco.'
