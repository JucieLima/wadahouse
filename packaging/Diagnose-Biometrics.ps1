param(
    [string]$DataDirectory = "$env:ProgramData\WadaHouse",
    [ValidatePattern('^COM[0-9]+$')][string]$Port = 'COM3',
    [switch]$Connect,
    [string]$Report = (Join-Path ([Environment]::GetFolderPath('MyDocuments')) ("WadaHouse-biometria-"+(Get-Date -Format 'yyyyMMdd-HHmmss')+'.txt'))
)
$ErrorActionPreference='Stop'
$app=Split-Path -Parent $PSCommandPath
$java=Join-Path (Split-Path -Parent $app) 'runtime/bin/java.exe'
$jars=@(Get-ChildItem -LiteralPath $app -Filter 'wadahouse-*.jar' -File | Where-Object { $_.Name -match '^wadahouse-[0-9]+\.[0-9]+\.[0-9]+\.jar$' })
if($jars.Count -ne 1){throw 'JAR principal ausente ou ambíguo na instalação.'}
$jar=$jars[0].FullName
$native=Join-Path $env:ProgramFiles 'WadaHouse-SDK/ControlId/1.7.0/native'
if(-not (Test-Path -LiteralPath $java)){throw 'Runtime privado ausente. Execute o script na pasta app da instalação.'}
$reportPath=[IO.Path]::GetFullPath($Report)
if(Test-Path -LiteralPath $reportPath){throw 'O relatório já existe. Escolha outro nome.'}
$mode=if($Connect){'connect'}else{'metadata'}
# No service/device changes; standard-user metadata only. No Win32_Product queries.
"WadaHouse - diagnóstico básico $mode - $(Get-Date -Format o)" | Out-File -LiteralPath $reportPath -Encoding utf8
try {
    'Portas seriais reconhecidas pelo Windows:' | Out-File -LiteralPath $reportPath -Append -Encoding utf8
    [IO.Ports.SerialPort]::GetPortNames() | Sort-Object | Out-File -LiteralPath $reportPath -Append -Encoding utf8
    'Serviços BioUSB/iDBio (informativo; não é iniciado/parado pelo diagnóstico):' | Out-File -LiteralPath $reportPath -Append -Encoding utf8
    $services=@(Get-CimInstance Win32_Service | Where-Object { $_.Name -match 'BioUSB|iDBio' -or $_.DisplayName -match 'BioUSB|iDBio' })
    if($services.Count -eq 0){'Não encontrado.' | Out-File -LiteralPath $reportPath -Append -Encoding utf8}
    $services | Select-Object Name,DisplayName,State | Format-Table -AutoSize | Out-String | Out-File -LiteralPath $reportPath -Append -Encoding utf8
} catch { "Consulta Windows indisponível: $($_.Exception.GetType().Name)" | Out-File -LiteralPath $reportPath -Append -Encoding utf8 }
[Console]::OutputEncoding=[Text.UTF8Encoding]::new($false)
$OutputEncoding=[Text.UTF8Encoding]::new($false)
$oldPreference=$ErrorActionPreference
try {
$ErrorActionPreference='Continue'
& $java '-Dloader.main=br.com.wadahouse.service.biometric.controlid.DistributionDiagnostic' '-cp' (Join-Path $app 'wadahouse-bootstrap.jar') 'br.com.wadahouse.bootstrap.DistributionBootstrap' $DataDirectory $Port (Join-Path $native 'cidbio.dll') $mode 2>&1 | ForEach-Object { $line=$_.ToString(); $line | Out-File -LiteralPath $reportPath -Append -Encoding utf8; Write-Output $line }
$result=$LASTEXITCODE
} finally { $ErrorActionPreference=$oldPreference }
Write-Output "Relatório: $reportPath"
if($result -ne 0){throw 'Diagnóstico não concluído. Consulte o relatório; nenhum dado operacional foi modificado.'}
