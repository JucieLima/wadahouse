param(
    [Parameter(Mandatory=$true)][ValidateSet('EXTERNAL_WIN64','EXTERNAL_WIN32_X64','EMBEDDED_X64')][string]$Variant,
    [Parameter(Mandatory=$true)][string]$SdkDirectory,
    [string]$DestinationDirectory=(Join-Path ([IO.Path]::GetTempPath()) ('wadahouse-native-'+[guid]::NewGuid()))
)
$ErrorActionPreference='Stop'
$hashes=@{
    EXTERNAL_WIN64='e9ddfff1f7476fe4039f08ec501bc22f8d0b0d8fbb4357a5a23dbef67a336702'
    EXTERNAL_WIN32_X64='c3aa94c0552eaac441f4f815849f3f87e8de29ae7469562019abf64834b53f60'
    EMBEDDED_X64='76b4e5d43b69e5da3b7cfffc9ff3c575fc288f761fd00fe3abc89f1cd0333a5f'
}
if (Test-Path -LiteralPath $DestinationDirectory) { throw 'Escolha uma pasta de destino nova; nenhum arquivo existente será substituído.' }
$destination=New-Item -ItemType Directory -Path $DestinationDirectory
$dll=Join-Path $destination.FullName 'cidbio.dll'
if($Variant -eq 'EMBEDDED_X64') {
    Add-Type -AssemblyName System.IO.Compression.FileSystem
    $jar=[IO.Compression.ZipFile]::OpenRead((Join-Path $SdkDirectory 'lib/java/CIDBio.jar'))
    try {
        $entry=$jar.GetEntry('win32-x86-64/cidbio.dll')
        if(-not $entry){throw 'DLL embutida x64 ausente no JAR.'}
        $inputStream=$entry.Open();$outputStream=[IO.File]::Open($dll,[IO.FileMode]::CreateNew)
        try {$inputStream.CopyTo($outputStream)} finally {$outputStream.Dispose();$inputStream.Dispose()}
    } finally {$jar.Dispose()}
} else {
    $relative=if($Variant -eq 'EXTERNAL_WIN64'){'lib/C_C++/win64/libcidbio.dll'}else{'lib/C_C++/win32/libcidbio.dll'}
    Copy-Item -LiteralPath (Join-Path $SdkDirectory $relative) -Destination $dll
}
$hash=(Get-FileHash -LiteralPath $dll -Algorithm SHA256).Hash.ToLowerInvariant()
if($hash -ne $hashes[$Variant]){throw 'SHA-256 diverge da auditoria. Nenhuma biblioteca será executada.'}
$bytes=[IO.File]::ReadAllBytes($dll)
if($bytes.Length -lt 64 -or $bytes[0] -ne 77 -or $bytes[1] -ne 90){throw 'DLL PE inválida.'}
$offset=[BitConverter]::ToInt32($bytes,60)
if($offset -lt 0 -or $offset -gt ($bytes.Length-6) -or [BitConverter]::ToUInt32($bytes,$offset) -ne 17744 -or [BitConverter]::ToUInt16($bytes,$offset+4) -ne 34404){throw 'DLL precisa ser PE AMD64.'}
[pscustomobject]@{Variant=$Variant;Dll=$dll;SHA256=$hash}
