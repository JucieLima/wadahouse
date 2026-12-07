param([Parameter(Mandatory)][string]$SdkDirectory,[switch]$ConfirmLicensedLocalUse)
$ErrorActionPreference='Stop'
if(-not $ConfirmLicensedLocalUse){throw 'Confirme o direito de uso local do SDK obtido legitimamente com -ConfirmLicensedLocalUse. Isto não concede autorização de redistribuição.'}
$source=Join-Path $SdkDirectory 'lib/java/CIDBio.jar'
if(-not(Test-Path -LiteralPath $source)){throw 'CIDBio.jar não encontrado no SDK fornecido.'}
Add-Type -AssemblyName System.IO.Compression.FileSystem
$zip=[IO.Compression.ZipFile]::OpenRead($source)
try{
    $entry=$zip.GetEntry('win32-x86-64/cidbio.dll');if($null -eq $entry){throw 'SDK sem biblioteca Windows x64 esperada.'}
    $memory=New-Object IO.MemoryStream;$stream=$entry.Open();try{$stream.CopyTo($memory)}finally{$stream.Dispose()}
    $native=$memory.ToArray();$memory.Dispose();$offset=[BitConverter]::ToInt32($native,60)
    if([BitConverter]::ToUInt16($native,$offset+4) -ne 0x8664){throw 'A biblioteca não é Windows x64.'}
}finally{$zip.Dispose()}
$destination=Join-Path $PSScriptRoot 'biometric';New-Item -ItemType Directory -Path (Join-Path $destination 'native') -Force | Out-Null
Copy-Item -LiteralPath $source -Destination (Join-Path $destination 'CIDBio.jar')
[IO.File]::WriteAllBytes((Join-Path $destination 'native/cidbio.dll'),$native)
Write-Output 'SDK local instalado. Instale o driver oficial e inicie WadaHouse.exe --wadahouse.biometric.enabled=true --wadahouse.biometric.serial-port=COMx, usando a porta correta. Nenhuma comunicação com o leitor foi iniciada pelo script.'
