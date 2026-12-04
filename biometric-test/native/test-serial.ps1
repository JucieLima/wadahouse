param([string]$Root=(Join-Path $PSScriptRoot '../..'))
$ErrorActionPreference='Stop'
Import-Module (Join-Path $Root 'biometric-test/IDBioSerialProtocol.psm1') -Force
Add-Type -TypeDefinition @'
using System;
using System.Text;
using System.Threading;
public class IDBioProbeFake {
    private byte[] data; private int offset;
    public bool Busy, Timeout, IsOpen, Disposed;
    public int OpenCount, CloseCount, WriteCount, ReadTimeout;
    public string Written;
    public int BytesToRead {get{return data.Length-offset;}}
    public IDBioProbeFake(string text){data=Encoding.ASCII.GetBytes(text);}
    public void Open(){OpenCount++;if(Busy)throw new UnauthorizedAccessException("porta ocupada simulada");IsOpen=true;}
    public void Write(string text){WriteCount++;Written=text;}
    public int ReadByte(){if(Timeout){Thread.Sleep(ReadTimeout);throw new TimeoutException();}return offset<data.Length?data[offset++]:-1;}
    public void Close(){CloseCount++;IsOpen=false;}
    public void Dispose(){Disposed=true;}
}
'@
$passed=0
function Assert([bool]$Condition,[string]$Message){if(-not $Condition){throw $Message}}
foreach($text in @("0|1.6.4|0D0100/000010|iDBio Pro`n","0|1.6.4|SERIAL_TEST|iDBio`r`n")) {
    $t=New-Object IDBioProbeFake($text);$identity=Invoke-IDBioIdentificationProbe $t
    Assert ($identity.Compatible -and $identity.Firmware -eq '1.6.4') 'Identificação válida rejeitada'
    Assert ($t.Written -ceq "GetDeviceIdentification`n" -and $t.WriteCount -eq 1 -and $t.OpenCount -eq 1) 'Transmissão não foi a sondagem única documentada'
    Assert ($t.Disposed -and -not $t.IsOpen -and $t.CloseCount -eq 1) 'Porta não foi liberada';$passed++
}
foreach($text in @("`n","0|1.6.4|SERIAL`n","0|1.6.4|SERIAL|outro modelo`n","0|FW?|SERIAL|iDBio`n","0|1.6.4|bad serial|iDBio`n","2147483648`n","0|1.6.4|S|iDBio|extra`n","0|1.6.4|S|iDBio`nextra",("x"*513)+"`n","0|1.6.4|SERIAL|iDBio",("0|1.6.4|S|iDBio"+[char]27+"`n"))) {
    $t=New-Object IDBioProbeFake($text);$rejected=$false
    try{Invoke-IDBioIdentificationProbe $t | Out-Null}catch{$rejected=$true}
    Assert $rejected 'Resposta inválida foi aceita';Assert ($t.WriteCount -eq 1 -and $t.Disposed -and -not $t.IsOpen) 'Repetição/porta não liberada após resposta inválida';$passed++
}
$t=New-Object IDBioProbeFake("-7`n");$r=Invoke-IDBioIdentificationProbe $t;Assert (-not $r.Compatible -and $r.Code -eq -7 -and $t.Disposed) 'Erro nativo confirmou protocolo';$passed++
$t=New-Object IDBioProbeFake('');$t.Timeout=$true;$timer=[Diagnostics.Stopwatch]::StartNew();$rejected=$false
try{Invoke-IDBioIdentificationProbe $t -TimeoutMs 100 | Out-Null}catch{$rejected=$true}
Assert ($rejected -and $timer.ElapsedMilliseconds -lt 1500 -and $t.Disposed -and $t.CloseCount -eq 1 -and $t.WriteCount -eq 1) 'Timeout/deadline/liberação incorretos';$passed++
$t=New-Object IDBioProbeFake('');$t.Busy=$true;$rejected=$false
try{Invoke-IDBioIdentificationProbe $t | Out-Null}catch{$rejected=$true}
Assert ($rejected -and $t.Disposed -and $t.WriteCount -eq 0) 'Porta ocupada recebeu comando';$passed++
Write-Output "PASS serial: $passed casos sintéticos; uma transmissão permitida, sem porta real ou DLL. PowerShell=$($PSVersionTable.PSVersion)"
exit 0
