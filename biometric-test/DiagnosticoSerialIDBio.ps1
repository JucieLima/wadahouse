[CmdletBinding()]
param(
    [Parameter(Mandatory=$true)][ValidatePattern('^COM[1-9][0-9]{0,3}$')][string]$Port,
    [ValidateRange(100,30000)][int]$TimeoutMs=5000,
    [string]$LogPath,
    [switch]$Preview
)
$ErrorActionPreference='Stop'
$utf8=New-Object Text.UTF8Encoding($true)
$previousOutput=$OutputEncoding
$previousConsole=[Console]::OutputEncoding
$log=$null
function Write-ProbeLog([string]$Message){Write-Output $Message;if($null -ne $log){$log.WriteLine($Message);$log.Flush()}}
try {
    [Console]::OutputEncoding=New-Object Text.UTF8Encoding($false)
    $OutputEncoding=New-Object Text.UTF8Encoding($false)
    if($LogPath){
        $stream=New-Object IO.FileStream($ExecutionContext.SessionState.Path.GetUnresolvedProviderPathFromPSPath($LogPath),[IO.FileMode]::CreateNew,[IO.FileAccess]::Write,[IO.FileShare]::Read)
        $log=New-Object IO.StreamWriter($stream,$utf8)
    }
    Write-ProbeLog ('M9 — sondagem serial independente. UTC='+[DateTime]::UtcNow.ToString('o'))
    Write-ProbeLog "Porta=$Port configuração fixa=115200 bps, 8N1, Handshake=None, DTR/RTS desativados; terminador LF."
    Write-ProbeLog 'Somente GetDeviceIdentification será enviado uma vez. Compatibilidade TTL pela COM USB é hipótese. Nenhuma DLL Control iD será carregada.'
    if($Preview){Write-ProbeLog 'Prévia: nenhuma porta foi aberta nem comando transmitido.';return}
    Import-Module (Join-Path $PSScriptRoot 'IDBioSerialProtocol.psm1') -Force
    if(-not ("System.IO.Ports.SerialPort" -as [type])){try{Add-Type -AssemblyName System.IO.Ports}catch{throw 'System.IO.Ports indisponível. Use o Windows PowerShell x64 instalado, sem instalar componentes automaticamente.'}}
    $serial=New-Object IO.Ports.SerialPort($Port,115200,[IO.Ports.Parity]::None,8,[IO.Ports.StopBits]::One)
    $serial.Handshake=[IO.Ports.Handshake]::None;$serial.DtrEnable=$false;$serial.RtsEnable=$false
    $serial.Encoding=[Text.Encoding]::ASCII;$serial.NewLine="`n";$serial.WriteTimeout=1000
    # SerialPort opens an exclusive OS handle. Busy ports fail; no service/process is stopped.
    $identity=Invoke-IDBioIdentificationProbe -Transport $serial -TimeoutMs $TimeoutMs
    Write-ProbeLog "GetDeviceIdentification: código=$($identity.Code) compatibilidadeObservada=$($identity.Compatible)"
    if(-not $identity.Compatible){throw 'Resposta não confirmou compatibilidade; sondagem encerrada sem comandos adicionais.'}
    Write-ProbeLog "Firmware=$($identity.Firmware) série=$($identity.Serial) modelo=$($identity.Model)"
    Write-ProbeLog 'Identificação sintaticamente compatível observada nesta sondagem. Preserve o log para revisão; demais operações continuam indisponíveis até a confirmação do experimento.'
} catch {
    Write-ProbeLog ('Sondagem interrompida com segurança: '+$_.Exception.Message)
    throw
} finally {
    if($null -ne $log){$log.Dispose()}
    $OutputEncoding=$previousOutput;[Console]::OutputEncoding=$previousConsole
}
