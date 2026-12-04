param([string]$BuildDirectory=(Join-Path $PSScriptRoot '../../target/idbio-native'))
$ErrorActionPreference='Stop'
$build=(Resolve-Path -LiteralPath $BuildDirectory).Path
$exe=Join-Path $build 'idbio-diagnostic-test.exe';$dll=Join-Path $build 'idbio-fake.dll'
$hash=(Get-FileHash -LiteralPath $dll -Algorithm SHA256).Hash.ToLowerInvariant()
$previous=$env:IDBIO_MOCK_CASE;$script:passed=0
function Check([string]$Scenario,[string]$Commands,[string[]]$Contains,[string[]]$Excludes=@(),[int]$Exit=0) {
    $env:IDBIO_MOCK_CASE=$Scenario
    $output=($Commands | & $exe --dll $dll --variant TEST_DOUBLE --sha256 $hash --port COM_TEST 2>&1 | Out-String)
    if($LASTEXITCODE -ne $Exit){throw "Caso $Scenario terminou $LASTEXITCODE esperado $Exit : $output"}
    foreach($value in $Contains){if(-not $output.Contains($value)){throw "Caso $Scenario sem '$value': $output"}}
    foreach($value in ($Excludes+@('MOCK_SECRET_'))){if($output.Contains($value)){throw "Caso $Scenario expôs conteúdo/chamada indevida '$value'"}}
    if($output -notmatch 'MOCK allocated=(\d+) freed=(\d+) outstanding=(\d+)'){throw 'Ausência de auditoria de memória'}
    if($Matches[1] -ne $Matches[2] -or $Matches[3] -ne '0' -or -not $output.Contains('overlap=0')){throw 'Recursos pendentes/operações concorrentes'}
    $script:passed++;Write-Output "PASS M7/M8 $Scenario - $($Contains[0])"
}
try {
    $auth="900001,900002`n"
    Check success ($auth+"VERIFICAR`n1`n2`n900001`n2`n`n`nSAIR`n") @('realizadas=2 sucessos=2','CaptureAndMatch: código=0','verifies=2','checks=2','duraçãoNativaMs=')
    foreach($case in @('verify_reject','verify_not_identified')) {Check $case ($auth+"VERIFICAR`n2`n2`n900001`n1`n`nSAIR`n") @('realizadas=1 sucessos=1','mediçãoEfetiva=false','SUCCESS: n=0 mínimo=N/A')}
    Check verify_timeout ($auth+"VERIFICAR`n2`n2`n900001`n1`n`nSAIR`n") @('ERROR_CAPTURE_TIMEOUT','realizadas=1 sucessos=0 falhas=1','capturas inválidas=1')
    Check verify_communication ($auth+"VERIFICAR`n1`n2`n900001`n3`n`nSAIR`n") @('ERROR_COMM_USB','interrompida por erro crítico','verifies=1') @() 1
    Check preflight_busy_once ($auth+"VERIFICAR`n1`n2`n900001`n1`n`n`nSAIR`n") @('Sensor livre não confirmado','checks=2','verifies=1')
    Check success ($auth+"TESTAR_SENSOR`n1`n2`n`n`nSAIR`n") @('realizadas=2 sucessos=2','ERROR_NO_FINGER_DETECTED','intervaloDesdeSondagemMs=')
    Check sensor_present ($auth+"TESTAR_SENSOR`n2`n2`n1`n`nSAIR`n") @('realizadas=1 sucessos=1','cenário=Indicador direito')
    Check sensor_sequence ($auth+"TESTAR_SENSOR`n3`n2`n1`n`n`nSAIR`n") @('realizadas=1 sucessos=1','após retirada de Indicador direito','checks=2')
    Check sensor_sequence ($auth+"TESTAR_SENSOR`n4`n2`n7`n1`n`n`n`n`nSAIR`n") @('realizadas=1 sucessos=1','checks=4','Indicador esquerdo')
    Check sensor_communication ($auth+"TESTAR_SENSOR`n1`n1`n`nSAIR`n") @('ERROR_COMM_USB','interrompida por erro crítico') @() 1
    Check success ($auth+"ANALISAR_IMAGEM`n2`n2`n1`n`nSAIR`n") @('Métricas próprias NÃO oficiais','dimensões=4x4','Histograma intensidade:contagem=','Contato aparente HEURÍSTICO','images=1')
    Check image_timeout ($auth+"ANALISAR_IMAGEM`n2`n2`n1`n`nSAIR`n") @('ERROR_CAPTURE_TIMEOUT','capturas inválidas=1') @('Histograma intensidade:contagem=')
    Check image_oversize ($auth+"ANALISAR_IMAGEM`n2`n2`n1`n`nSAIR`n") @('interrompida por erro crítico') @('Histograma intensidade:contagem=') 1
    Check extract_variation ($auth+"TESTAR_EXTRACAO`n1`n2`n900001`n3`n`nSAIR`n") @('realizadas=3 sucessos=3','hashIgual=false','images=1','extracts=3','mesma imagem A->B','mesma imagem B->A')
    Check extract_variation ($auth+"TESTAR_EXTRACAO`n2`n2`n900001`n2`n`nSAIR`n") @('realizadas=2 sucessos=2','ICAT original','reextração -> ICAT','captures=1','extracts=2')
    Check extract_error ($auth+"TESTAR_EXTRACAO`n1`n2`n900001`n2`n`nSAIR`n") @('realizadas=2 sucessos=0 falhas=2','images=1','extracts=2','matches=0')
    Check extract_mutation ($auth+"TESTAR_EXTRACAO`n1`n2`n900001`n3`n`nSAIR`n") @('interrompida por erro crítico','extracts=1','matches=0') @() 1
    Check advanced_match ($auth+"TESTAR_MERGE`n2`n7`n900001`n1`n"+"`n"*5+"SAIR`n") @('realizadas=1 sucessos=1','merges=1','captures=5','M versus treino A/B/C','M versus nova captura','M versus controle negativo','Merge sem cadastro')
    Check merge_precondition ($auth+"TESTAR_MERGE`n2`n7`n900001`n3`n`n`n`nSAIR`n") @('Pré-condição do merge não atendida','merges=0','captures=3','não realizadas=2')
    foreach($case in @('merge_error','merge_empty')){Check $case ($auth+"TESTAR_MERGE`n2`n7`n900001`n2`n`n`n`nSAIR`n") @('MergeTemplates sem composto confirmado','merges=1','captures=3','não realizadas=1')}
    Check matrix_reject ($auth+"COMPARAR_CADASTRADOS`n1`n900001`n900002`n1`nSAIR`n") @('realizadas=1 sucessos=1','MatchTemplates A->B','MatchTemplates B->A','A versus ID de B','B versus ID de A','captures=0')
    Check matrix_reject ($auth+"COMPARAR_CADASTRADOS`n2`n1`nSAIR`n") @('realizadas=1 sucessos=1','autocomparação de cadastro','byId=4')
    Check matrix_unexpected ($auth+"COMPARAR_CADASTRADOS`n2`n1`nSAIR`n") @('Correspondência inesperada','não comprova falsa aceitação','realizadas=1 sucessos=0 falhas=1')
    Check success ($auth+"VERIFICAR`n1`n2`n900001`n2`nINVENTARIO`nSAIR`nSAIR`n") @('Existe uma bateria de testes em andamento','realizadas=0 sucessos=0','verifies=0')
    & (Join-Path $build 'idbio-analysis-test.exe');if($LASTEXITCODE -ne 0){throw 'Métricas sintéticas falharam'}
    Write-Output "Total M7/M8: $script:passed cenários de SDK simulado e análise de imagem sintética; nenhuma janela ou hardware aberto."
}finally{$env:IDBIO_MOCK_CASE=$previous}
exit 0
