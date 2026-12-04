Set-StrictMode -Version 2.0
# M9 stage gate: there is deliberately no arbitrary command sender in this module.
function ConvertFrom-IDBioIdentification {
    param([Parameter(Mandatory=$true)][byte[]]$Frame,[int]$MaxBytes=512)
    if($Frame.Length -lt 2 -or $Frame.Length -gt $MaxBytes -or $Frame[$Frame.Length-1] -ne 10){throw 'Resposta incompleta ou acima do limite; LF obrigatório.'}
    $length=$Frame.Length-1
    if($length -gt 0 -and $Frame[$length-1] -eq 13){$length--}
    for($n=0;$n -lt $length;$n++){if($Frame[$n] -lt 32 -or $Frame[$n] -gt 126){throw 'Resposta não é texto ASCII de identificação válido.'}}
    $text=[Text.Encoding]::ASCII.GetString($Frame,0,$length)
    $parts=$text.Split('|')
    if($parts[0] -notmatch '^-?[0-9]{1,10}$'){throw 'Código de retorno inválido.'}
    $code=0
    if(-not [int]::TryParse($parts[0],[ref]$code)){throw 'Código de retorno fora da faixa int32.'}
    if($code -ne 0) {
        if($parts.Count -ne 1){throw 'Resposta de erro de identificação contém campos inesperados.'}
        return [pscustomobject]@{Code=$code;Compatible=$false;Firmware=$null;Serial=$null;Model=$null}
    }
    if($parts.Count -ne 4){throw 'Identificação exige exatamente código, firmware, série e modelo.'}
    if($parts[1] -notmatch '^[0-9]{1,3}\.[0-9]{1,3}\.[0-9]{1,3}([A-Za-z0-9._-]{0,16})$'){throw 'Versão de firmware não reconhecida; compatibilidade não confirmada.'}
    if($parts[2] -notmatch '^[A-Za-z0-9/_-]{1,64}$'){throw 'Número de série inválido.'}
    if($parts[3] -notmatch '^iDBio([ A-Za-z0-9._-]{0,64})$'){throw 'Modelo não reconhecido como iDBio; compatibilidade não confirmada.'}
    [pscustomobject]@{Code=0;Compatible=$true;Firmware=$parts[1];Serial=$parts[2];Model=$parts[3]}
}
function Read-IDBioBoundedLine {
    param([Parameter(Mandatory=$true)]$Transport,[ValidateRange(1,30000)][int]$TimeoutMs=5000,[ValidateRange(2,4096)][int]$MaxBytes=512)
    $timer=[Diagnostics.Stopwatch]::StartNew()
    $bytes=New-Object 'System.Collections.Generic.List[byte]'
    while($timer.ElapsedMilliseconds -lt $TimeoutMs) {
        $remaining=$TimeoutMs-[int]$timer.ElapsedMilliseconds
        $Transport.ReadTimeout=[Math]::Max(1,[Math]::Min(250,$remaining))
        try {$value=$Transport.ReadByte()}catch [TimeoutException]{continue}
        if($value -lt 0){throw 'Fluxo terminou antes do LF; resposta incompleta.'}
        if($value -gt 255){throw 'Transporte retornou byte inválido.'}
        $bytes.Add([byte]$value)
        if($bytes.Count -gt $MaxBytes){throw 'Resposta excessivamente grande. Sondagem interrompida.'}
        if($value -eq 10) {
            if($Transport.BytesToRead -gt 0){throw 'Dados adicionais após a identificação; protocolo não confirmado.'}
            return ,$bytes.ToArray()
        }
    }
    throw [TimeoutException]::new('Timeout de identificação. Nenhum outro comando será enviado.')
}
function Invoke-IDBioIdentificationProbe {
    param([Parameter(Mandatory=$true)]$Transport,[ValidateRange(1,30000)][int]$TimeoutMs=5000)
    try {
        $Transport.Open()
        # Fixed literal, not built from operator data. 115200/8N1 are set by the caller.
        $Transport.Write("GetDeviceIdentification`n")
        $frame=Read-IDBioBoundedLine -Transport $Transport -TimeoutMs $TimeoutMs -MaxBytes 512
        ConvertFrom-IDBioIdentification -Frame $frame
    } finally {
        try {if($Transport.IsOpen){$Transport.Close()}} finally {$Transport.Dispose()}
    }
}
Export-ModuleMember -Function ConvertFrom-IDBioIdentification,Read-IDBioBoundedLine,Invoke-IDBioIdentificationProbe
