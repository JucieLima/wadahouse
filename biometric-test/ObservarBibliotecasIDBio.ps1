param([Parameter(Mandatory=$true)][int]$ProcessId, [string]$ExpectedDll, [string]$ExpectedSha256)
$ErrorActionPreference='Stop'
$process=Get-Process -Id $ProcessId
$command=Get-CimInstance Win32_Process -Filter "ProcessId=$ProcessId"
Write-Output "PID=$ProcessId Executavel=$($process.Path)"
Write-Output "Linha de comando=$($command.CommandLine)"
Write-Output 'A linha de comando pode indicar propriedades configuradas; não comprova valores efetivos de todas as propriedades JVM.'
$modules=@($process.Modules | ForEach-Object {
    $module=$_
    $path=$module.FileName
    try {
        $hash=(Get-FileHash -LiteralPath $path -Algorithm SHA256).Hash
        if ($module.ModuleName -match 'cidbio|jnidispatch|^jna' -or $hash -eq '0525f9e2db0146f7abcc8cd86cf4fb01721fad0d5c9a1806b5805bb789eb8c98') {
            [pscustomobject]@{Module=$module.ModuleName;ObservedPath=$path;SHA256=$hash}
        }
    } catch {
        if ($module.ModuleName -match 'cidbio|jnidispatch|^jna') {
            [pscustomobject]@{Module=$module.ModuleName;ObservedPath=$path;SHA256='INDISPONIVEL: não foi possível ler o arquivo correspondente ao módulo'}
        }
    }
})
$modules | Format-List
if ($ExpectedDll -or $ExpectedSha256) {
    if (-not $ExpectedDll -or -not $ExpectedSha256) { throw 'Informe caminho e SHA-256 esperados juntos.' }
    $expected=(Resolve-Path -LiteralPath $ExpectedDll).Path
    $cid=@($modules | Where-Object { $_.Module -match 'cidbio' })
    if ($cid.Count -ne 1 -or $cid[0].ObservedPath -ne $expected -or $cid[0].SHA256 -ne $ExpectedSha256) {
        throw 'O módulo observado diverge da expectativa ou há múltiplas cópias. Não prossiga com o experimento.'
    }
    Write-Output 'DLL esperada e módulo observado coincidem.'
}
Write-Output 'Observação concluída sem chamada ao SDK. Execute depois do primeiro uso do leitor na JVM observada; lista vazia não confirma biblioteca.'
