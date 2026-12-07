param([string]$ImageDirectory)
. "$PSScriptRoot/Common.ps1"
if(-not $ImageDirectory){$ImageDirectory=Join-Path $script:ReleaseRoot 'app-image/WadaHouse'}
$work=New-BuildDirectory;$data=Join-Path $work 'must-not-be-created'
$java=Join-Path $ImageDirectory 'runtime/bin/java.exe';$bootstrap=Join-Path $ImageDirectory 'app/wadahouse-bootstrap.jar'
Add-Type @"
using System;using System.Text;using System.Runtime.InteropServices;
public static class RecoverySmokeWindow {
 delegate bool Visit(IntPtr h,IntPtr d);
 [DllImport("user32.dll")]static extern bool EnumWindows(Visit v,IntPtr d);
 [DllImport("user32.dll")]static extern uint GetWindowThreadProcessId(IntPtr h,out uint p);
 [DllImport("user32.dll",CharSet=CharSet.Unicode)]static extern int GetWindowText(IntPtr h,StringBuilder b,int n);
 [DllImport("user32.dll")]public static extern bool PostMessage(IntPtr h,uint m,IntPtr w,IntPtr l);
 public static IntPtr Find(int process){IntPtr found=IntPtr.Zero;EnumWindows((h,d)=>{uint p;GetWindowThreadProcessId(h,out p);if(p==process){var b=new StringBuilder(512);GetWindowText(h,b,512);if(b.ToString().Contains("Recuperação assistida")){found=h;return false;}}return true;},IntPtr.Zero);return found;}
}
"@
$arguments=@('-Dloader.main=br.com.wadahouse.RecoveryLauncher','-cp',('"'+$bootstrap+'"'),'br.com.wadahouse.bootstrap.DistributionBootstrap','--data-dir',('"'+$data+'"'))
$process=Start-Process -FilePath $java -ArgumentList $arguments -WindowStyle Hidden -PassThru -RedirectStandardOutput (Join-Path $work 'recovery-out.txt') -RedirectStandardError (Join-Path $work 'recovery-error.txt')
try{
 $ownedHandle=$process.Handle
 $deadline=[DateTime]::UtcNow.AddSeconds(60);$window=[IntPtr]::Zero
 do{Start-Sleep -Milliseconds 150;$process.Refresh();if($process.HasExited){throw 'Assistente encerrou antes de mostrar a janela.'};$window=[RecoverySmokeWindow]::Find($process.Id)}while($window -eq [IntPtr]::Zero -and [DateTime]::UtcNow -lt $deadline)
 if($window -eq [IntPtr]::Zero){throw 'Janela independente de recuperação não encontrada.'}
 $jvm=@($process.Modules | Where-Object ModuleName -eq 'jvm.dll');if($jvm.Count -ne 1 -or -not $jvm[0].FileName.StartsWith((Join-Path $ImageDirectory 'runtime'),[StringComparison]::OrdinalIgnoreCase)){throw 'Runtime privado não confirmado.'}
 if(Test-Path -LiteralPath $data){throw 'O assistente não pode criar o ambiente antes da validação/consentimento.'}
 if(-not[RecoverySmokeWindow]::PostMessage($window,0x0010,[IntPtr]::Zero,[IntPtr]::Zero)){throw 'Fechamento normal não solicitado.'}
 $closed=$process.WaitForExit(15000);$process.Refresh();if(-not $closed -or $process.ExitCode -ne 0){throw ('Encerramento independente não confirmado: closed='+$closed+'; exit='+$process.ExitCode)}
 [ordered]@{version=$script:ProductVersion;privateRuntime=$true;noSpringDatabaseStartup=$true;noDestinationAllocated=$true;normalShutdown=$true;evidence=$work.Substring($script:ProjectRoot.Length+1).Replace('\','/')} | ConvertTo-Json | Set-Content (Join-Path $script:ReleaseRoot 'recovery-assistant-validation.json') -Encoding UTF8
 Write-Output 'RECOVERY_ASSISTANT_PRIVATE_RUNTIME_OK: no database or destination created.'
}finally{if(-not$process.HasExited){$process.Kill();$process.WaitForExit()}} # Only this isolated child process.
