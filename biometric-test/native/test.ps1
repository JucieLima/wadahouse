param([string]$BuildDirectory=(Join-Path $PSScriptRoot '../../target/idbio-native'))
$ErrorActionPreference='Stop'
$build=(Resolve-Path -LiteralPath $BuildDirectory).Path
$exe=Join-Path $build 'idbio-diagnostic-test.exe'
$dll=Join-Path $build 'idbio-fake.dll'
$hash=(Get-FileHash -LiteralPath $dll -Algorithm SHA256).Hash.ToLowerInvariant()
$previousCase=$env:IDBIO_MOCK_CASE
function Run-Case([string]$Name,[string]$Commands,[string[]]$Contains,[string[]]$Excludes,[int]$ExpectedExit=0,[string]$SelectedHash=$hash) {
    $env:IDBIO_MOCK_CASE=$Name
    $output=($Commands | & $exe --dll $dll --variant TEST_DOUBLE --sha256 $SelectedHash --port COM_TEST 2>&1 | Out-String)
    if ($LASTEXITCODE -ne $ExpectedExit) { throw "Caso $Name terminou $LASTEXITCODE, esperado $ExpectedExit : $output" }
    foreach($value in $Contains){if(-not $output.Contains($value)){throw "Caso $Name sem '$value': $output"}}
    foreach($value in ($Excludes+@('MOCK_SECRET_REFERENCE','MOCK_SECRET_CAPTURE','MOCK_UNAUTHORIZED'))){if($output.Contains($value)){throw "Caso $Name expôs conteúdo ou chamada indevida: $value"}}
    if($output -match 'MOCK allocated=(\d+) freed=(\d+) outstanding=(\d+)') {
        if($Matches[1] -ne $Matches[2] -or $Matches[3] -ne '0'){throw "Buffers não liberados no caso $Name"}
    } elseif($Name -ne 'init_error' -and $SelectedHash -eq $hash){throw "Caso $Name sem auditoria de liberação"}
    if($output -match 'MOCK ' -and -not $output.Contains('overlap=0')){throw 'Operações nativas concorrentes detectadas'}
    $script:passed++
    Write-Output "PASS $Name - $($Contains[0])"
}
$script:passed=0
try {
    $auth="900001`n"
    $inv="INVENTARIO`n1`n"
    $self="AUTOCOMPARAR`n900001`n1`n"
    $compare="COMPARAR`n2`n900001`n1`n`n"
    $identify="IDENTIFICAR`n2`n900001`n1`n`n"
    $pair="TESTAR_CAPTURA`n2`n1`n`n`n"
    $negative="TESTAR_DISTINTOS`n2`n7`n1`n`n`n"
    Run-Case success ($auth+$inv+$self+$compare+$identify+$pair+$negative+"SAIR`n") @('DLL OBSERVADA=','outstanding=0','captures=5 matches=6 byId=2 identifies=1 templates=3','INDIVIDUAL comando=IDENTIFICAR') @()
    foreach($entry in @(@('timeout','-6','ERROR_CAPTURE_TIMEOUT'),@('cancel','-20','ERROR_CAPTURE_CANCELED'),@('capture_error','-5','ERROR_CAPTURE'),@('empty','0','SUCCESS'))) {
        Run-Case $entry[0] ($auth+"COMPARAR`n2`n900001`n2`n`n`nSAIR`n") @("código=$($entry[1]) símbolo=$($entry[2])",'capturas inválidas=2','captures=2 matches=0 byId=0','programadas=2 realizadas=2 sucessos=0 falhas=2') @()
    }
    Run-Case unknown ($auth+"COMPARAR`n2`n900001`n3`n`n`n`nSAIR`n") @('código=-1234 símbolo=CODIGO_NAO_MAPEADO','situação=interrompida por erro crítico','não realizadas=2','captures=1 matches=0') @() 1
    Run-Case success ($auth+"IDENTIFICAR`n2`n900001`n2`nSAIR`nSAIR`n") @('realizadas=0 sucessos=0','taxa=0/0 (N/A)','situação=cancelada','identifies=0') @()
    Run-Case template_error ($auth+$self+$compare+"SAIR`n") @('código=-14','matches=0 byId=0','falhas=1') @()
    Run-Case ids_error ($auth+$inv+"SAIR`n") @('GetTemplateIDs: código=-8','situação=interrompida por erro crítico','outstanding=0') @() 1
    Run-Case info_error ($auth+"SAIR`n") @('GetDeviceInfo: código=-7','outstanding=0') @() 1
    Run-Case parameter_error ($auth+"SAIR`n") @('GetParameter: código=-7','outstanding=0') @() 1
    Run-Case free_error ($auth+"SAIR`n") @('FreeString: código=-8','outstanding=0') @() 1
    Run-Case init_error ($auth+"SAIR`n") @('Init: código=-2') @('Terminate:') 1
    Run-Case terminate_error ($auth+"SAIR`n") @('Terminate: código=-8','outstanding=0') @() 1
    Run-Case success ($auth+"SAIR`n") @('SHA-256 diverge') @('Init:','DLL OBSERVADA=') 1 ('0'*64)
    Run-Case success ($auth+"IDENTIFICAR`n0`n11`nabc`n2`n999`n900001`n0`n-1`n1.5`n2147483648`n2`n`n`nSAIR`n") @('Entrada inválida','programadas=2 realizadas=2 sucessos=2','identifies=2') @()
    $invalid='Entrada inválida. Existe uma bateria de testes em andamento. Pressione Enter para continuar ou digite SAIR para cancelar.'
    Run-Case success ($auth+"IDENTIFICAR`n2`n900001`n2`nINVENTARIO`nCADASTRAR 2`n `n`nAUTOCOMPARAR`n`nSAIR`n") @($invalid,'programadas=2 realizadas=2 sucessos=2','identifies=2 templates=0') @()
    Run-Case success ($auth+"IDENTIFICAR`n2`n900001`n3`n`nSAIR`nSAIR`n") @('programadas=3 realizadas=1 sucessos=1 falhas=0','não realizadas=2 taxa=1/1','situação=cancelada','identifies=1') @()
    Run-Case negative_reject ($auth+"TESTAR_DISTINTOS`n2`n2`n7`n1`n`n`nSAIR`n") @('Escolha outro dedo','sucessoNativo=false','realizadas=1 sucessos=1','Scores de correspondências nativas SUCCESS: n=0 mínimo=N/A') @()
    Run-Case success ($auth+$negative+"SAIR`n") @('sucessoNativo=true','sucessoExperimental=false','realizadas=1 sucessos=0 falhas=1') @()
    Run-Case mixed_identify ($auth+"IDENTIFICAR`n2`n900001`n3`n`n`n`nSAIR`n") @('realizadas=3 sucessos=1 falhas=2','mínimo=14000 máximo=16000 média=15000.00','mínimo=60 máximo=80 média=70.00','IDs incorretamente identificados=[900002 ') @()
    Run-Case communication ($auth+"COMPARAR`n2`n900001`n3`n`n`n`nSAIR`n") @('código=-7 símbolo=ERROR_COMM_USB','realizadas=1 sucessos=0 falhas=1','não realizadas=2','captures=1 matches=0') @() 1
    Run-Case second_timeout ($auth+$pair+"SAIR`n") @('capturas inválidas=1','realizadas=1 sucessos=0 falhas=1','captures=2 matches=1') @()
    Run-Case success ($auth+"INVENTARIO`n3`nSAIR`n") @('programadas=3 realizadas=3 sucessos=3','templates=3') @('Selecione o número do dedo','Informe o ID esperado')
    Run-Case success ($auth+"CADASTRAR`nRESTAURAR`nIMPORTAR`nTESTAR_INTERFERENCIA`nSAIR`n") @('Comando inválido','captures=0 matches=0 byId=0 identifies=0 templates=0') @('Número de execuções')
    Run-Case success ($auth+"TESTAR_CAPTURA`n2`n2`n`nSAIR`nSAIR`n") @('programadas=2 realizadas=1 sucessos=0 falhas=1 capturas inválidas=0 não realizadas=1','situação=cancelada','captures=1 matches=1') @()
    Run-Case capture_free_error ($auth+"TESTAR_DISTINTOS`n2`n7`n2`n`n") @('FreeByteArray: código=-8','situação=interrompida por erro crítico','captures=1 matches=0','não realizadas=1') @("APRESENTE AGORA 'Indicador esquerdo'") 1
    Write-Output "Total: $script:passed cenários C++ com idbio-fake.dll, sem hardware."
} finally { $env:IDBIO_MOCK_CASE=$previousCase }
exit 0
