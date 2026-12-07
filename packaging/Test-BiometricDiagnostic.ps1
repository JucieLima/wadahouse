param([Parameter(Mandatory)][string]$SdkDirectory,[Parameter(Mandatory)][string]$TestDll)
. "$PSScriptRoot/Common.ps1"
$image=Join-Path $script:ReleaseRoot 'app-image/WadaHouse'
$jdk=Get-Toolchain
$work=New-BuildDirectory
$layout=Join-Path $work 'diagnostic-installation';$app=Join-Path $layout 'app'
New-Item -ItemType Directory -Path $app | Out-Null
New-Item -ItemType Junction -Path (Join-Path $layout 'runtime') -Target (Join-Path $image 'runtime') | Out-Null
foreach($name in @('Diagnose-Biometrics.ps1','Enable-BiometricSdk.ps1','wadahouse-bootstrap.jar',"wadahouse-$script:ProductVersion.jar")){Copy-Item -LiteralPath (Join-Path $image "app/$name") -Destination $app}
$data=Join-Path $work 'isolated-data';New-Item -ItemType Directory -Path (Join-Path $data 'config') | Out-Null
$java=Join-Path $layout 'runtime/bin/java.exe'
$oldHome=$env:JAVA_HOME;$oldPath=$env:PATH;$oldMock=$env:IDBIO_MOCK_CASE
function Run-Report([string]$Name,[bool]$Success){
 $report=Join-Path $work "$Name.txt"
 $previousPreference=$ErrorActionPreference
 try {
 $ErrorActionPreference='Continue'
 & "$env:SystemRoot/System32/WindowsPowerShell/v1.0/powershell.exe" -NoProfile -File (Join-Path $app 'Diagnose-Biometrics.ps1') -DataDirectory $data -Port COM3 -Report $report *> (Join-Path $work "$Name-console.txt")
 $code=$LASTEXITCODE
 } finally { $ErrorActionPreference=$previousPreference }
 if(($code -eq 0) -ne $Success){throw "Resultado inesperado em $Name"}
 return [IO.File]::ReadAllText($report,[Text.Encoding]::UTF8)
}
try {
 $env:JAVA_HOME='';$env:PATH=Join-Path $env:SystemRoot 'System32';$env:IDBIO_MOCK_CASE='success'
 $missing=Run-Report 'sdk-absent' $false
 if(-not $missing.Contains('ClassNotFoundException')){throw 'SDK ausente não diagnosticado.'}
 & (Join-Path $app 'Enable-BiometricSdk.ps1') -SdkDirectory $SdkDirectory -ConfirmLicensedLocalUse -ValidateOnly
 $sdk=Join-Path $app 'biometric';$native=Join-Path $sdk 'native';New-Item -ItemType Directory -Path $native -Force | Out-Null
 Copy-Item -LiteralPath (Join-Path $SdkDirectory 'lib/java/CIDBio.jar') -Destination $sdk
 Add-Type -AssemblyName System.IO.Compression.FileSystem
 $wrapper=[IO.Compression.ZipFile]::OpenRead((Join-Path $sdk 'CIDBio.jar'))
 try{[IO.Compression.ZipFileExtensions]::ExtractToFile($wrapper.GetEntry('win32-x86-64/cidbio.dll'),(Join-Path $native 'cidbio.dll'))}finally{$wrapper.Dispose()}
 $jar=Join-Path $app "wadahouse-$script:ProductVersion.jar"
 # Metadata only: bypass the production trust loader solely for the isolated test fixture.
 $metadata=(& $java "-Dloader.path=$sdk" '-Dloader.main=br.com.wadahouse.service.biometric.controlid.DistributionDiagnostic' '-cp' $jar 'org.springframework.boot.loader.launch.PropertiesLauncher' $data COM3 (Join-Path $native 'cidbio.dll') metadata 2>&1 | Out-String)
 $metadata | Out-File -LiteralPath (Join-Path $work 'sdk-metadata.txt') -Encoding utf8
 if($LASTEXITCODE -ne 0 -or -not $metadata.Contains('SDK externo=')){throw 'Metadados externos incompletos.'}
 $lock=[IO.File]::Open((Join-Path $data 'installation.lock'),[IO.FileMode]::Open,[IO.FileAccess]::Write,[IO.FileShare]::ReadWrite)
 try {$lock.Lock(0,1);$busy=Run-Report 'installation-busy' $false;if(-not $busy.Contains('instalação está em uso')){throw 'Diagnóstico não recusou instalação ocupada.'}}
 finally {$lock.Unlock(0,1);$lock.Dispose()}
 # Strictly a known test double; never execute the vendor DLL in automated checks.
 $fakeBytes=[Text.Encoding]::ASCII.GetString([IO.File]::ReadAllBytes((Resolve-Path -LiteralPath $TestDll)))
 if(-not $fakeBytes.Contains('MOCK_READER') -or -not $fakeBytes.Contains('MOCK_SECRET_REFERENCE')){throw 'Biblioteca não identificada como test double. Nenhuma conexão será tentada.'}
 Copy-Item -LiteralPath $TestDll -Destination (Join-Path $native 'cidbio.dll') -Force
 $jar=Join-Path $app "wadahouse-$script:ProductVersion.jar"
 $output=(& $java "-Dloader.path=$app/biometric" '-Dloader.main=br.com.wadahouse.service.biometric.controlid.DistributionDiagnostic' "-Djna.library.path=$native" '-cp' $jar 'org.springframework.boot.loader.launch.PropertiesLauncher' $data 'COM_TEST' (Join-Path $native 'cidbio.dll') 'connect' 2>&1 | Out-String)
 $output | Out-File -LiteralPath (Join-Path $work 'fake-sdk-session.txt') -Encoding utf8
 if($LASTEXITCODE -ne 0 -or -not $output.Contains('GetDeviceInfo: SUCCESS (0)') -or -not $output.Contains('Terminate: SUCCESS (0)') -or -not $output.Contains('outstanding=0') -or -not $output.Contains('templates=0')){throw 'Sessão simulada de diagnóstico não confirmada.'}
 if($output.Contains('MOCK_SECRET') -or $output.Contains('MOCK_SERIAL')){throw 'Relatório contém conteúdo que deveria ser omitido.'}
 if(Test-Path -LiteralPath (Join-Path $data 'database')){throw 'Diagnóstico não deve alocar banco.'}
 # Also verify Spring startup with an externally loaded SDK and ERROR_NO_DEVICE.
 Add-Type -AssemblyName System.IO.Compression.FileSystem
 $unpacked=Join-Path $work 'unpacked';[IO.Compression.ZipFile]::ExtractToDirectory($jar,$unpacked)
 $classes=Join-Path $work 'enabled-classes';New-Item -ItemType Directory -Path $classes | Out-Null
 $classpath=(Join-Path $unpacked 'BOOT-INF/classes')+';'+(Join-Path $unpacked 'BOOT-INF/lib/*')
 Invoke-Checked (Join-Path $jdk 'bin/javac.exe') @('-encoding','UTF-8','-cp',$classpath,'-d',$classes,(Join-Path $PSScriptRoot 'java/distribution/EnabledBiometricSmoke.java'))
 $fixture=Join-Path $work 'enabled-smoke.jar'
 Invoke-Checked (Join-Path $jdk 'bin/jar.exe') @('--create','--file',$fixture,'-C',$classes,'.')
 $env:IDBIO_MOCK_CASE='init_error'
 & $java '-Dwadahouse.biometric.key-file=' "-Dloader.path=$app/biometric,$fixture" '-Dloader.main=distribution.EnabledBiometricSmoke' "-Djna.library.path=$native" '-cp' $jar 'org.springframework.boot.loader.launch.PropertiesLauncher' (Join-Path $work 'enabled-startup-data') (Join-Path $native 'cidbio.dll') *> (Join-Path $work 'enabled-startup.txt')
 if($LASTEXITCODE -ne 0){throw 'Inicialização habilitada com SDK externo e leitor ausente não confirmada.'}
 [ordered]@{version=$script:ProductVersion;privateRuntime=$true;sdkMetadata=$true;nativeTestDouble=$true;enabledNoDevice=$true;exclusivity=$true;physicalDeviceTested=$false;evidence=$work.Substring($script:ProjectRoot.Length+1).Replace('\','/')} | ConvertTo-Json | Set-Content (Join-Path $script:ReleaseRoot 'biometric-diagnostic-validation.json') -Encoding UTF8
 Write-Output "BIOMETRIC_DISTRIBUTION_DIAGNOSTIC_OK: $work"
} finally {$env:JAVA_HOME=$oldHome;$env:PATH=$oldPath;$env:IDBIO_MOCK_CASE=$oldMock}
