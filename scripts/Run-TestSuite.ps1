<#
.SYNOPSIS
    Executa testes do WadaHouse, com evidencias locais por bateria.
.DESCRIPTION
    Instalar em scripts/Run-TestSuite.ps1. Windows PowerShell 5.1 ou PowerShell 7.
    All: suite geral e cada *UiTest em uma invocacao Maven separada.
    General: somente verify. Ui: somente testes graficos.
    Nao altera Git, nao envia logs e nao habilita testes fisicos.
    A descoberta de opt-in usa convencoes do codigo; confira o inventario e os skips.
.PARAMETER Mode
    All (padrao), General ou Ui.
.PARAMETER Clean
    Limpa target antes da primeira bateria. Feche o aplicativo antes de executar.
.PARAMETER ProjectRoot
    Raiz do projeto. Por padrao, a pasta acima de scripts.
.PARAMETER LogRoot
    Pasta fora do repositorio. Padrao: WadaHouse-test-logs no perfil do usuario.
.EXAMPLE
    .\scripts\Run-TestSuite.ps1 -Mode All -Clean
.EXAMPLE
    .\scripts\Run-TestSuite.ps1 -Mode General
.EXAMPLE
    .\scripts\Run-TestSuite.ps1 -Mode Ui
#>
[CmdletBinding()]
param(
    [ValidateSet('All','General','Ui')][string]$Mode = 'All',
    [switch]$Clean,
    [string]$ProjectRoot = (Split-Path -Parent $PSScriptRoot),
    [string]$LogRoot = (Join-Path $HOME 'WadaHouse-test-logs')
)
$ErrorActionPreference = 'Stop'
if (Test-Path Variable:PSNativeCommandUseErrorActionPreference) {
    $PSNativeCommandUseErrorActionPreference = $false
}
$utf8 = New-Object System.Text.UTF8Encoding($false)
$overall = 1
$pushed = $false
$summaryPath = $null
$summary = New-Object 'System.Collections.Generic.List[string]'

function Add-Summary([string]$Line) {
    $summary.Add($Line)
    Write-Host $Line
}
function Read-Git([string[]]$Arguments) {
    $output = @(& git @Arguments 2>&1)
    $code = $LASTEXITCODE
    if ($code -ne 0) { throw "Git falhou ($code): git $($Arguments -join ' ')" }
    $output | ForEach-Object { $_.ToString() }
}
function Read-TestXml([string]$Path) {
    $settings = New-Object System.Xml.XmlReaderSettings
    $settings.DtdProcessing = [System.Xml.DtdProcessing]::Prohibit
    $settings.XmlResolver = $null
    $reader = [System.Xml.XmlReader]::Create($Path, $settings)
    try {
        $doc = New-Object System.Xml.XmlDocument
        $doc.XmlResolver = $null
        $doc.Load($reader)
        return ,$doc
    } finally { $reader.Dispose() }
}
function Find-UiTests {
    # Only UI-specific boolean flags are eligible; never enable hardware switches.
    # Recognizes literal JUnit @EnabledIfSystemProperty and common getBoolean guards.
    $files = Get-ChildItem -LiteralPath 'src/test/java' -Recurse -Filter '*UiTest.java' -File |
        Sort-Object FullName
    foreach ($file in $files) {
        $source = [System.IO.File]::ReadAllText($file.FullName)
        $properties = @()
        foreach ($annotation in [regex]::Matches($source, '(?s)@(?:org\.junit\.jupiter\.api\.condition\.)?EnabledIfSystemProperty\s*\((.*?)\)')) {
            $body = $annotation.Groups[1].Value
            $name = [regex]::Match($body, '\bnamed\s*=\s*"(wadahouse\.[A-Za-z0-9_.-]*[Uu][Ii]Test)"')
            if ($name.Success -and $body -match '\bmatches\s*=\s*"true"') { $properties += $name.Groups[1].Value }
        }
        foreach ($guard in [regex]::Matches($source, '\bBoolean\s*\.\s*getBoolean\s*\(\s*"(wadahouse\.[A-Za-z0-9_.-]*[Uu][Ii]Test)"\s*\)')) {
            $properties += $guard.Groups[1].Value
        }
        $properties = @($properties | Sort-Object -Unique)
        $package = [regex]::Match($source, '(?m)^\s*package\s+([\w.]+)\s*;')
        $class = if ($package.Success) { $package.Groups[1].Value + '.' + $file.BaseName } else { $file.BaseName }
        [pscustomobject]@{ Class = $class; Properties = $properties }
    }
}
function Invoke-Battery {
    param([string]$Name, [string[]]$MavenArguments, [string]$ExpectedClass = '')
    $batteryDir = (New-Item -ItemType Directory -Path (Join-Path $runDir $Name)).FullName
    $logPath = Join-Path $batteryDir 'maven.log'
    $writer = [System.IO.StreamWriter]::new($logPath, $false, $utf8)
    $writer.AutoFlush = $true
    $started = Get-Date
    $timer = [System.Diagnostics.Stopwatch]::StartNew()
    $code = 1
    $command = '.\mvnw.cmd ' + ($MavenArguments -join ' ')
    Add-Summary "`n=== $Name ==="
    Add-Summary "Comando: $command"
    try {
        $writer.WriteLine("Inicio: $($started.ToString('o'))")
        $writer.WriteLine($command)
        $oldPreference = $ErrorActionPreference
        try {
            $ErrorActionPreference = 'Continue'
            & .\mvnw.cmd @MavenArguments 2>&1 | ForEach-Object {
                $line = $_.ToString()
                $writer.WriteLine($line)
                Write-Host $line
            }
            $code = $LASTEXITCODE
        } finally { $ErrorActionPreference = $oldPreference }
    } finally {
        $timer.Stop()
        $writer.WriteLine("Codigo Maven: $code; duracao: $($timer.Elapsed)")
        $writer.Dispose()
    }
    $tests = 0; $failed = 0; $errors = 0; $skipped = 0; $xmlCount = 0; $parseErrors = 0
    $expectedExecuted = 0
    foreach ($relative in @('target/surefire-reports','target/failsafe-reports')) {
        if (!(Test-Path -LiteralPath $relative -PathType Container)) { continue }
        $fresh = @(Get-ChildItem -LiteralPath $relative -File | Where-Object { $_.LastWriteTimeUtc -ge $started.ToUniversalTime() })
        if ($fresh.Count -eq 0) { continue }
        $archive = (New-Item -ItemType Directory -Path (Join-Path $batteryDir (Split-Path -Leaf $relative))).FullName
        foreach ($report in $fresh) {
            Copy-Item -LiteralPath $report.FullName -Destination $archive
            if ($report.Name -notlike 'TEST-*.xml') { continue }
            try {
                $doc = Read-TestXml $report.FullName
                # XPath avoids PowerShell XML adapter shadowing Name with the XML name attribute.
                $suite = $doc.SelectSingleNode('/testsuite')
                if ($null -eq $suite -or -not $suite.HasAttribute('tests')) { throw 'XML de teste invalido' }
                $xmlCount++
                $n = [int]$suite.GetAttribute('tests')
                $s = [int]$suite.GetAttribute('skipped')
                $tests += $n; $skipped += $s
                $failed += [int]$suite.GetAttribute('failures'); $errors += [int]$suite.GetAttribute('errors')
                if ($ExpectedClass -and $suite.GetAttribute('name') -eq $ExpectedClass) { $expectedExecuted += ($n - $s) }
                foreach ($case in $suite.SelectNodes('testcase[failure or error or skipped]')) {
                    $status = if ($case.SelectSingleNode('failure or error')) { 'FALHA' } else { 'IGNORADO' }
                    Add-Summary ("  {0}: {1}#{2}" -f $status,$case.GetAttribute('classname'),$case.GetAttribute('name'))
                }
            } catch { $parseErrors++; Add-Summary "XML nao lido: $($report.Name) - $($_.Exception.Message)" }
        }
    }
    $state = 'APROVADA'
    if ($code -ne 0 -or $failed -gt 0 -or $errors -gt 0) { $state = 'FALHOU' }
    elseif ($xmlCount -eq 0 -or ($tests - $skipped) -le 0 -or $parseErrors -gt 0 -or ($ExpectedClass -and $expectedExecuted -eq 0)) { $state = 'INCOMPLETA' }
    elseif ($ExpectedClass -and $skipped -gt 0) { $state = 'REVISAR SKIPS UI' }
    elseif ($skipped -gt 0) { $state = 'APROVADA COM SKIPS (REVISAR)' }
    Add-Summary "Resultado: $state | Maven=$code | testes=$tests | falhas=$failed | erros=$errors | ignorados=$skipped | XML=$xmlCount | duracao=$($timer.Elapsed)"
    [pscustomobject]@{ Name=$Name; State=$state; Maven=$code; Tests=$tests; Failed=$failed; Errors=$errors; Skipped=$skipped }
}
try {
    $root = (Resolve-Path -LiteralPath $ProjectRoot).Path
    Push-Location -LiteralPath $root
    $pushed = $true
    if (!(Test-Path -LiteralPath 'pom.xml' -PathType Leaf) -or !(Test-Path -LiteralPath 'mvnw.cmd' -PathType Leaf) -or !(Test-Path -LiteralPath 'src/test/java' -PathType Container)) { throw 'Raiz invalida: pom.xml, mvnw.cmd e src/test/java sao obrigatorios.' }
    if (!(Get-Command git -ErrorAction SilentlyContinue)) { throw 'Git nao encontrado no PATH.' }
    $commit = (Read-Git @('rev-parse','HEAD') | Out-String).Trim()
    $branch = (Read-Git @('rev-parse','--abbrev-ref','HEAD') | Out-String).Trim()
    $repo = (Read-Git @('rev-parse','--show-toplevel') | Out-String).Trim()
    $repoPath = [System.IO.Path]::GetFullPath($repo).TrimEnd('\','/')
    $logBase = $ExecutionContext.SessionState.Path.GetUnresolvedProviderPathFromPSPath($LogRoot)
    $logBase = [System.IO.Path]::GetFullPath($logBase).TrimEnd('\','/')
    if ($logBase.Equals($repoPath,[StringComparison]::OrdinalIgnoreCase) -or $logBase.StartsWith($repoPath + [System.IO.Path]::DirectorySeparatorChar,[StringComparison]::OrdinalIgnoreCase)) { throw 'LogRoot deve ficar fora do repositorio Git.' }
    $before = @(Read-Git @('status','--porcelain=v1','--untracked-files=normal'))
    $stamp = Get-Date -Format 'yyyyMMdd-HHmmss-fff'
    $runDir = (New-Item -ItemType Directory -Path (Join-Path $logBase ("suite-{0}-{1}" -f $commit.Substring(0,12),$stamp)) -Force).FullName
    $summaryPath = Join-Path $runDir 'resumo.txt'
    Add-Summary 'WadaHouse - homologacao automatizada local'
    Add-Summary "Inicio: $((Get-Date).ToString('o'))"
    Add-Summary "Branch: $branch | Commit: $commit | Mode: $Mode | Clean: $Clean"
    Add-Summary "Working tree alterado antes: $($before.Count -gt 0)"
    foreach ($line in $before) { Add-Summary "  $line" }
    if ($before.Count -gt 0) { Write-Warning 'O resultado inclui alteracoes locais e nao certifica apenas o commit.' }
    Add-Summary "Logs: $runDir"
    $version = @(& .\mvnw.cmd -v 2>&1)
    $versionCode = $LASTEXITCODE
    foreach ($line in $version) { Add-Summary $line.ToString() }
    if ($versionCode -ne 0) { throw 'Maven Wrapper indisponivel.' }
    $results = @()
    $baseArgs = @('-B','-Dstyle.color=never')
    if ($Mode -in @('All','General')) {
        $argsForRun = @($baseArgs)
        if ($Clean) { $argsForRun += 'clean' }
        $argsForRun += 'verify'
        $results += Invoke-Battery -Name '01-geral' -MavenArguments $argsForRun
    }
    if ($Mode -in @('All','Ui')) {
        $uiTests = @(Find-UiTests)
        Add-Summary "`nInventario de testes UI: $($uiTests.Count)"
        foreach ($item in $uiTests) {
            $flags = if ($item.Properties.Count -gt 0) { $item.Properties -join ', ' } else { 'nenhum opt-in reconhecido; conferir skips' }
            Add-Summary "  $($item.Class): $flags"
        }
        $index = 2
        foreach ($item in $uiTests) {
            $argsForRun = @($baseArgs)
            $argsForRun += "-Dtest=$($item.Class)"
            foreach ($property in $item.Properties) { $argsForRun += "-D$property=true" }
            if ($Mode -eq 'Ui' -and $Clean -and $index -eq 2) { $argsForRun += 'clean' }
            $argsForRun += 'test'
            $name = '{0:D2}-{1}' -f $index,($item.Class.Split('.')[-1])
            $results += Invoke-Battery -Name $name -MavenArguments $argsForRun -ExpectedClass $item.Class
            $index++
        }
        if ($uiTests.Count -eq 0) { Add-Summary 'Nenhum teste UI encontrado; verificacao incompleta.' }
    }
    $afterCommit = (Read-Git @('rev-parse','HEAD') | Out-String).Trim()
    $afterBranch = (Read-Git @('rev-parse','--abbrev-ref','HEAD') | Out-String).Trim()
    $after = @(Read-Git @('status','--porcelain=v1','--untracked-files=normal'))
    Add-Summary "`n=== Consolidado ==="
    foreach ($result in $results) { Add-Summary ("{0}: {1} (Maven={2}; testes={3}; falhas={4}; erros={5}; ignorados={6})" -f $result.Name,$result.State,$result.Maven,$result.Tests,$result.Failed,$result.Errors,$result.Skipped) }
    Add-Summary 'Contagens por bateria; nao somar como testes unicos (ha sobreposicao).'
    Add-Summary "Branch final: $afterBranch | Commit final: $afterCommit | Working tree alterado depois: $($after.Count -gt 0)"
    foreach ($line in $after) { Add-Summary "  $line" }
    $sameRevision = ($commit -eq $afterCommit -and $branch -eq $afterBranch)
    Add-Summary "Mesma referencia e arvore limpa nos dois extremos: $($sameRevision -and $before.Count -eq 0 -and $after.Count -eq 0)"
    $bad = @($results | Where-Object { $_.State -eq 'FALHOU' -or $_.State -eq 'INCOMPLETA' -or $_.State -eq 'REVISAR SKIPS UI' })
    if ($bad.Count -eq 0 -and $results.Count -gt 0 -and $sameRevision -and !($Mode -in @('All','Ui') -and $uiTests.Count -eq 0)) { $overall = 0 }
    if ($overall -eq 0) { Add-Summary 'Baterias selecionadas sem falhas detectadas; revisar skips e estado do Git antes de homologar.' }
    else { Add-Summary 'Verificacao falhou ou ficou incompleta; consultar baterias e relatorios.' }
    Add-Summary 'Testes fisicos, homologacao manual e condicoes opt-in fora da convencao nao sao certificados por este script.'
    Add-Summary 'Revise os logs e XML antes de compartilhar; podem conter dados de ambiente. Nao versionar.'
} catch {
    $overall = 1
    Add-Summary "Falha no procedimento: $($_.Exception.Message)"
} finally {
    Add-Summary "Fim: $((Get-Date).ToString('o')) | Codigo do script: $overall"
    if ($summaryPath) {
        try { [System.IO.File]::WriteAllLines($summaryPath, $summary.ToArray(), $utf8); Write-Host "Resumo: $summaryPath" }
        catch { $overall = 1; Write-Warning "Nao foi possivel salvar o resumo: $_" }
    }
    if ($pushed) { Pop-Location }
}
exit $overall
