param([string]$DataDirectory=(Join-Path $env:ProgramData 'WadaHouse'),[string]$Report=(Join-Path ([Environment]::GetFolderPath('MyDocuments')) ('WadaHouse-integridade-'+(Get-Date -Format 'yyyyMMdd-HHmmss')+'.txt')))
$ErrorActionPreference='Stop'
[Console]::OutputEncoding=[Text.UTF8Encoding]::new($false);$OutputEncoding=[Text.UTF8Encoding]::new($false)
$java=Join-Path (Split-Path -Parent $PSScriptRoot) 'runtime/bin/java.exe'
if(-not(Test-Path -LiteralPath $java)){throw 'Runtime privado ausente. Execute na instalação.'}
if(Test-Path -LiteralPath $Report){throw 'O relatório já existe. Escolha outro nome.'}
$ErrorActionPreference='Continue'
& $java '-Dloader.main=br.com.wadahouse.service.biometric.TemplateIntegrityDiagnostic' '-cp' (Join-Path $PSScriptRoot 'wadahouse-bootstrap.jar') 'br.com.wadahouse.bootstrap.DistributionBootstrap' $DataDirectory 2>&1 | ForEach-Object { $line=$_.ToString();$line | Out-File -LiteralPath $Report -Encoding utf8 -Append;Write-Output $line }
$code=$LASTEXITCODE
Write-Output "Relatório: $Report"
if($code -ne 0){throw 'Verificação não concluída. Consulte o relatório; não substitua a chave original.'}
