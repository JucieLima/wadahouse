param([string]$DestinationDirectory=(Join-Path $PSScriptRoot '../target/idbio-portable-2026-12-04'))
$ErrorActionPreference='Stop'
$exe=Join-Path $PSScriptRoot '../target/idbio-native/idbio-diagnostic.exe'
if(-not (Test-Path -LiteralPath $exe)){throw 'Compile o executável C++ antes de empacotar.'}
if(Test-Path -LiteralPath $DestinationDirectory){throw 'Destino existente; informe uma pasta nova. Nenhum arquivo será removido ou substituído.'}
$directory=New-Item -ItemType Directory -Path $DestinationDirectory
Copy-Item -LiteralPath $exe -Destination $directory.FullName
foreach($name in @('DiagnosticoNativoIDBio.ps1','PrepararVarianteIDBio.ps1','ObservarBibliotecasIDBio.ps1','DiagnosticoSerialIDBio.ps1','IDBioSerialProtocol.psm1')) {
    Copy-Item -LiteralPath (Join-Path $PSScriptRoot $name) -Destination $directory.FullName
}
Copy-Item -LiteralPath (Join-Path $PSScriptRoot 'native/PORTABLE.txt') -Destination (Join-Path $directory.FullName 'LEIA-ME.txt')
$manifest=Get-ChildItem -LiteralPath $directory.FullName -File | Get-FileHash -Algorithm SHA256 | ForEach-Object { "$($_.Hash.ToLowerInvariant())  $([IO.Path]::GetFileName($_.Path))" }
$manifest | Set-Content -LiteralPath (Join-Path $directory.FullName 'SHA256SUMS.txt') -Encoding utf8
Compress-Archive -Path (Join-Path $directory.FullName '*') -DestinationPath ($directory.FullName+'.zip')
Write-Output "Distribuição local portátil=$($directory.FullName).zip. Sem DLL/JAR/driver/firmware do fornecedor ou biblioteca simulada."
