param([string]$SdkDirectory=(Join-Path $PSScriptRoot '../../IDBIO_SDK'))
$ErrorActionPreference='Stop'
$root=(New-Item -ItemType Directory -Path (Join-Path $PSScriptRoot ('../../target/portable-check-'+[guid]::NewGuid()))).FullName
$sdk=(Resolve-Path -LiteralPath $SdkDirectory).Path
$fixture=Join-Path $PSScriptRoot '../../target/idbio-native/idbio-launcher-fixture.exe'
$hosts=@((Join-Path $env:SystemRoot 'System32/WindowsPowerShell/v1.0/powershell.exe'),(Get-Process -Id $PID).Path)
$oldTemp=$env:TEMP;$oldTmp=$env:TMP;$passed=0
try {
    $env:TEMP=$root;$env:TMP=$root
    foreach($hostPath in $hosts) {
        foreach($mode in @('local','override','development')) {
            $case=New-Item -ItemType Directory -Path (Join-Path $root ([guid]::NewGuid()))
            $scripts=New-Item -ItemType Directory -Path (Join-Path $case.FullName 'scripts')
            foreach($name in @('DiagnosticoNativoIDBio.ps1','PrepararVarianteIDBio.ps1')){Copy-Item -LiteralPath (Join-Path $PSScriptRoot ('../'+$name)) -Destination $scripts.FullName}
            $development=New-Item -ItemType Directory -Path (Join-Path $case.FullName 'target/idbio-native')
            Copy-Item -LiteralPath $fixture -Destination (Join-Path $development.FullName 'idbio-diagnostic.exe')
            $expected=Join-Path $development.FullName 'idbio-diagnostic.exe'
            if($mode -ne 'development'){$expected=Join-Path $scripts.FullName 'idbio-diagnostic.exe';Copy-Item -LiteralPath $fixture -Destination $expected}
            $extra=@()
            if($mode -eq 'override'){$expected=Join-Path $case.FullName 'explicit.exe';Copy-Item -LiteralPath $fixture -Destination $expected;$extra=@('-Executable',$expected)}
            $log=Join-Path $case.FullName 'native.log'
            $output=& $hostPath -NoProfile -NonInteractive -ExecutionPolicy Bypass -File (Join-Path $scripts.FullName 'DiagnosticoNativoIDBio.ps1') -Variant EXTERNAL_WIN64 -SdkDirectory $sdk -Port COM_TEST -LogPath $log @extra 2>&1
            if($LASTEXITCODE -ne 0){throw ($output -join "`n")}
            $content=[IO.File]::ReadAllText($log,[Text.Encoding]::UTF8);$bytes=[IO.File]::ReadAllBytes($log)
            if(-not $content.Contains('FIXTURE EXE='+$expected) -or -not $content.Contains('Médio esquerdo, extração, comparação e prévia temporária.') -or $bytes[0] -ne 239 -or $bytes[1] -ne 187 -or $bytes[2] -ne 191){throw 'Resolução/UTF-8 do launcher falhou'}
            $passed++;Write-Output "PASS portable $mode $hostPath"
        }
        $serialLog=Join-Path $root ([guid]::NewGuid().ToString()+'.log')
        $serial=Join-Path $PSScriptRoot '../DiagnosticoSerialIDBio.ps1'
        $output=& $hostPath -NoProfile -NonInteractive -ExecutionPolicy Bypass -File $serial -Port COM5 -Preview -LogPath $serialLog 2>&1
        if($LASTEXITCODE -ne 0){throw ($output -join "`n")}
        $bytes=[IO.File]::ReadAllBytes($serialLog)
        if($bytes[0] -ne 239 -or $bytes[1] -ne 187 -or $bytes[2] -ne 191){throw 'Log serial sem BOM UTF-8'}
        $before=(Get-FileHash -LiteralPath $serialLog).Hash
        $output=& $hostPath -NoProfile -NonInteractive -ExecutionPolicy Bypass -File $serial -Port COM5 -Preview -LogPath $serialLog 2>&1
        if($LASTEXITCODE -eq 0 -or (Get-FileHash -LiteralPath $serialLog).Hash -ne $before){throw 'Log existente foi sobrescrito'}
        $passed++;Write-Output "PASS serial preview e preservação de log $hostPath"
    }
    Write-Output "Total portátil: $passed cenários; fixture sem SDK e serial somente Preview."
} finally {$env:TEMP=$oldTemp;$env:TMP=$oldTmp}
