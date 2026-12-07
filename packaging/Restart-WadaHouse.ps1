param([Parameter(Mandatory)][string]$DataDirectory,[Parameter(Mandatory)][int]$WaitForPid)
$ErrorActionPreference='Stop'
$exe=Join-Path (Split-Path -Parent $PSScriptRoot) 'WadaHouse.exe'
$process=Get-Process -Id $WaitForPid -ErrorAction SilentlyContinue
if($null -eq $process){throw 'Processo de origem não confirmado. Reinicie pelo atalho.'}
if($process.Path -ne $exe){throw 'O reinício assistido se aplica somente ao executável instalado.'}
if(-not $process.WaitForExit(120000)){return} # Leaving was canceled or native shutdown is still pending; never force it.
if($DataDirectory.Contains('"')){throw 'Diretório inválido.'}
$argument='--wadahouse.data-dir="'+[IO.Path]::GetFullPath($DataDirectory)+'"'
Start-Process -FilePath $exe -ArgumentList $argument -WindowStyle Hidden | Out-Null
