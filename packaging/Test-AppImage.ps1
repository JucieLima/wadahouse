param([string]$ImageDirectory)
. "$PSScriptRoot/Common.ps1"
$jdk=Get-Toolchain
if(-not $ImageDirectory){$ImageDirectory=Join-Path $script:ReleaseRoot 'app-image/WadaHouse'}
$ImageDirectory=[IO.Path]::GetFullPath($ImageDirectory)
$work=New-BuildDirectory
$jar=Join-Path $ImageDirectory "app/wadahouse-$script:ProductVersion.jar"
$runtime=Join-Path $ImageDirectory 'runtime/bin/java.exe'
Add-Type -AssemblyName System.IO.Compression.FileSystem
$unpacked=Join-Path $work 'unpacked';[IO.Compression.ZipFile]::ExtractToDirectory($jar,$unpacked)
$classes=Join-Path $work 'smoke-classes';New-Item -ItemType Directory -Path $classes | Out-Null
$classpath=(Join-Path $unpacked 'BOOT-INF/classes')+';'+(Join-Path $unpacked 'BOOT-INF/lib/*')
Invoke-Checked (Join-Path $jdk 'bin/javac.exe') @('-encoding','UTF-8','-cp',$classpath,'-d',$classes,(Join-Path $PSScriptRoot 'java/distribution/DistributionSmoke.java'))
$fixture=Join-Path $work 'distribution-smoke.jar'
Invoke-Checked (Join-Path $jdk 'bin/jar.exe') @('--create','--file',$fixture,'-C',$classes,'.')
$smoke=Join-Path $script:ProjectRoot ('target/distribution-smoke/'+[guid]::NewGuid().ToString('N'))
New-Item -ItemType Directory -Path $smoke -Force | Out-Null
$oldPath=$env:PATH;$oldHome=$env:JAVA_HOME;$oldData=$env:WADAHOUSE_DATA_DIR;$oldPort=$env:WADAHOUSE_BIOMETRIC_ENABLED
Add-Type @'
using System;
using System.Text;
using System.Runtime.InteropServices;
public static class WadaSmokeWindow {
 delegate bool EnumWindow(IntPtr hwnd, IntPtr data);
 [DllImport("user32.dll")] static extern bool EnumWindows(EnumWindow callback, IntPtr data);
 [DllImport("user32.dll")] static extern uint GetWindowThreadProcessId(IntPtr hwnd,out uint pid);
 [DllImport("user32.dll",CharSet=CharSet.Unicode)] static extern int GetWindowText(IntPtr hwnd,StringBuilder text,int size);
 [DllImport("user32.dll")] public static extern bool PostMessage(IntPtr hwnd,uint message,IntPtr w,IntPtr l);
 public static IntPtr Wizard(int ownedPid){IntPtr found=IntPtr.Zero;EnumWindows((hwnd,data)=>{uint pid;GetWindowThreadProcessId(hwnd,out pid);if(pid==ownedPid){var text=new StringBuilder(512);GetWindowText(hwnd,text,512);if(text.ToString().Contains("Acesso à Academia")){found=hwnd;return false;}}return true;},IntPtr.Zero);return found;}
 public static string Titles(int ownedPid){var result=new StringBuilder();EnumWindows((hwnd,data)=>{uint pid;GetWindowThreadProcessId(hwnd,out pid);if(pid==ownedPid){var text=new StringBuilder(512);GetWindowText(hwnd,text,512);result.Append("[").Append(text).Append("]");}return true;},IntPtr.Zero);return result.ToString();}
}
'@
try{
    $env:JAVA_HOME='';$env:PATH=Join-Path $env:SystemRoot 'System32';$env:WADAHOUSE_BIOMETRIC_ENABLED='false'
    $env:WADAHOUSE_DATA_DIR=Join-Path $smoke 'fixture-data'
    Push-Location $smoke
    try{Invoke-Checked $runtime @('-Dwadahouse.biometric.key-file=','-Dspring.profiles.active=production',('-Dloader.path='+$fixture),'-Dloader.main=distribution.DistributionSmoke','-cp',$jar,'org.springframework.boot.loader.launch.PropertiesLauncher',(Join-Path $smoke 'fixture-data'),(Join-Path $smoke 'evidence'),$script:ProductVersion)}finally{Pop-Location}
    $env:WADAHOUSE_DATA_DIR=Join-Path $smoke 'fixture-data'
    $native=Start-Process -FilePath (Join-Path $ImageDirectory 'WadaHouse.exe') -WorkingDirectory $smoke -WindowStyle Hidden -PassThru
    $application=$native
    try{
        $until=[DateTime]::UtcNow.AddSeconds(120)
        do{
            Start-Sleep -Milliseconds 150;$native.Refresh();if($native.HasExited){throw 'O launcher encerrou antes do login.'}
            # Windows jpackage relaunches its own EXE; only follow a direct child
            # of the process we created, with the identical executable path.
            if($application.Id -eq $native.Id){$child=@(Get-CimInstance Win32_Process -Filter "ParentProcessId=$($native.Id)" | Where-Object { $_.ExecutablePath -eq (Join-Path $ImageDirectory 'WadaHouse.exe') }) | Select-Object -First 1;if($null -ne $child){$application=Get-Process -Id $child.ProcessId}}
            $wizard=[WadaSmokeWindow]::Wizard($application.Id)
        }until($wizard -ne [IntPtr]::Zero -or [DateTime]::UtcNow -gt $until)
        if($wizard -eq [IntPtr]::Zero){throw ('O executável não apresentou o login no tempo esperado. Janelas do processo de teste: '+[WadaSmokeWindow]::Titles($application.Id))}
        $jvm=@($application.Modules | Where-Object ModuleName -eq 'jvm.dll')
        if($jvm.Count -ne 1 -or -not $jvm[0].FileName.StartsWith((Join-Path $ImageDirectory 'runtime'),[StringComparison]::OrdinalIgnoreCase)){throw 'JVM privada não confirmada.'}
        if(-not [WadaSmokeWindow]::PostMessage($wizard,0x0010,[IntPtr]::Zero,[IntPtr]::Zero)){throw 'Não foi possível solicitar o fechamento normal do smoke launcher.'}
        if(-not $native.WaitForExit(30000)){throw 'O launcher de teste não encerrou.'}
        if($native.ExitCode -ne 0){throw 'O launcher retornou erro.'}
        Write-Host 'Native WadaHouse.exe: private JVM, independent PATH/JAVA_HOME, existing-installation login FXML and normal shutdown OK.'
    }finally{if($application.Id -ne $native.Id -and -not $application.HasExited){$application.Kill();$application.WaitForExit()};if(-not $native.HasExited){$native.Kill();$native.WaitForExit()}} # Only the isolated processes created above.
    & "$env:SystemRoot/System32/WindowsPowerShell/v1.0/powershell.exe" -NoProfile -File (Join-Path $ImageDirectory 'app/Verify-BiometricTemplates.ps1') -DataDirectory (Join-Path $smoke 'fixture-data') -Report (Join-Path $smoke 'template-integrity.txt')
    if($LASTEXITCODE -ne 0){throw 'Verificação criptográfica instalada falhou.'}
    $hash=(Get-FileHash -LiteralPath $jar -Algorithm SHA256).Hash.ToLowerInvariant()
    [ordered]@{version=$script:ProductVersion;jarSha256=$hash;imageSha256=(Get-ImageDigest $ImageDirectory);nativeLauncher=$true;privateRuntime=$true;production=$true;pdf=$true;portableBackupRestore=$true;installedCryptoDiagnostic=$true;isolatedData=$smoke.Substring($script:ProjectRoot.Length+1).Replace('\','/');completedUtc=[DateTime]::UtcNow.ToString('o')} | ConvertTo-Json | Set-Content (Join-Path $script:ReleaseRoot 'app-image-validation.json') -Encoding UTF8
    Write-Output "Isolated smoke evidence: $smoke"
}finally{$env:PATH=$oldPath;$env:JAVA_HOME=$oldHome;$env:WADAHOUSE_DATA_DIR=$oldData;$env:WADAHOUSE_BIOMETRIC_ENABLED=$oldPort}
