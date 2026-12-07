param([string]$DataDirectory=(Join-Path $env:ProgramData 'WadaHouse'),[string]$Backup)
$ErrorActionPreference='Stop'
$app=$PSScriptRoot
$java=Join-Path (Split-Path -Parent $app) 'runtime/bin/java.exe'
if(-not(Test-Path -LiteralPath $java)){throw 'Execute o assistente a partir da instalação com runtime privado.'}
& $java '-Dloader.main=br.com.wadahouse.RecoveryLauncher' '-cp' (Join-Path $app 'wadahouse-bootstrap.jar') 'br.com.wadahouse.bootstrap.DistributionBootstrap' '--data-dir' $DataDirectory '--backup' $Backup
if($LASTEXITCODE -ne 0){throw 'Assistente encerrado sem confirmar a recuperação. Preserve os arquivos e consulte as mensagens apresentadas.'}
