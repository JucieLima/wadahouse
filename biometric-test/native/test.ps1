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
    Write-Output "PASS $Name"
}
try {
    $context="900001`nCONTEXTO 900001 indicador direito`n"
    Run-Case success ($context+"INVENTARIO`nAUTOCOMPARAR`nCOMPARAR`n`nIDENTIFICAR`n`nTESTAR_CAPTURA`n`n`nTESTAR_DISTINTOS`n`nindicador esquerdo`n`nSAIR`n") @('DLL OBSERVADA=','código=0 símbolo=SUCCESS','outstanding=0','captures=5 matches=4 byId=2 identifies=1 templates=3') @()
    foreach($entry in @(@('timeout','-6','ERROR_CAPTURE_TIMEOUT'),@('cancel','-20','ERROR_CAPTURE_CANCELED'),@('capture_error','-5','ERROR_CAPTURE'),@('unknown','-1234','CODIGO_NAO_MAPEADO'),@('empty','0','SUCCESS'))) {
        Run-Case $entry[0] ($context+"COMPARAR`n`nTESTAR_CAPTURA`n`nSAIR`n") @("código=$($entry[1]) símbolo=$($entry[2])",'comparações dependentes não executadas','captures=2 matches=0 byId=0') @()
    }
    Run-Case success ($context+"IDENTIFICAR`nSAIR`nTESTAR_CAPTURA`nSAIR`nSAIR`n") @('captures=0 matches=0 byId=0 identifies=0','Captura cancelada') @()
    Run-Case template_error ($context+"AUTOCOMPARAR`nCOMPARAR`nSAIR`n") @('código=-14','matches=0 byId=0') @()
    Run-Case ids_error ($context+"INVENTARIO`nSAIR`n") @('GetTemplateIDs: código=-8','outstanding=0') @()
    Run-Case info_error "900001`nSAIR`n" @('GetDeviceInfo: código=-7','outstanding=0') @() 1
    Run-Case parameter_error ($context+"SAIR`n") @('GetParameter: código=-7','outstanding=0') @()
    Run-Case free_error "900001`nSAIR`n" @('FreeString: código=-8','outstanding=0') @() 1
    Run-Case init_error "900001`nSAIR`n" @('Init: código=-2') @('Terminate:') 1
    Run-Case terminate_error "900001`nSAIR`n" @('Terminate: código=-8','outstanding=0') @() 1
    Run-Case success "900001`nSAIR`n" @('SHA-256 diverge') @('Init:','DLL OBSERVADA=') 1 ('0'*64)
    Write-Output 'Todos os testes C++ usaram exclusivamente idbio-fake.dll e COM_TEST; nenhum hardware.'
} finally { $env:IDBIO_MOCK_CASE=$previousCase }
