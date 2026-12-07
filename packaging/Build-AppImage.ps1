param([switch]$SkipBuild)
. "$PSScriptRoot/Common.ps1"
$jdk = Get-Toolchain
$work = New-BuildDirectory
$oldJavaHome=$env:JAVA_HOME; $oldPath=$env:PATH
try {
    $env:JAVA_HOME=$jdk; $env:PATH=(Join-Path $jdk 'bin')+';'+$oldPath
    Push-Location $script:ProjectRoot
    try { if (-not $SkipBuild) { Invoke-Checked './mvnw.cmd' @('-B','-DskipTests','package') } } finally { Pop-Location }
    $inputDirectory=Join-Path $work 'input'; New-Item -ItemType Directory -Path $inputDirectory | Out-Null
    $sourceJar=Join-Path $script:ProjectRoot "target/wadahouse-$script:ProductVersion.jar"
    if (-not (Test-Path -LiteralPath $sourceJar)) { throw 'Compile primeiro a versão Maven atual.' }
    Add-Type -AssemblyName System.IO.Compression
    Add-Type -AssemblyName System.IO.Compression.FileSystem
    $packagedJar=Join-Path $inputDirectory "wadahouse-$script:ProductVersion.jar"
    [IO.File]::Copy($sourceJar,$packagedJar)
    $zip=[IO.Compression.ZipFile]::Open($packagedJar,[IO.Compression.ZipArchiveMode]::Update)
    try {
        # No redistribution grant was found for the proprietary wrapper/native SDK.
        foreach($entry in @($zip.Entries | Where-Object { $_.FullName -eq 'BOOT-INF/lib/cidbio-1.7.0.jar' -or $_.FullName -like 'BOOT-INF/lib/spring-boot-jarmode-tools-*.jar' -or $_.FullName -eq 'BOOT-INF/classpath.idx' -or $_.FullName -eq 'BOOT-INF/classes/br/com/wadahouse/service/DeveloperProvisioning.class' })) { $entry.Delete() }
    } finally { $zip.Dispose() }
    $unpacked=Join-Path $work 'unpacked'; [IO.Compression.ZipFile]::ExtractToDirectory($packagedJar,$unpacked)
    $classDirectory=Join-Path $unpacked 'BOOT-INF/classes';$libraryDirectory=Join-Path $unpacked 'BOOT-INF/lib'
    & (Join-Path $jdk 'bin/jdeps.exe') --multi-release 21 --ignore-missing-deps --print-module-deps --class-path (Join-Path $libraryDirectory '*') $classDirectory *> (Join-Path $work 'jdeps.txt')
    if($LASTEXITCODE -ne 0){throw 'Falha na análise jdeps.'}
    & "$PSScriptRoot/Write-Notices.ps1" -Jar $packagedJar -OutputDirectory $inputDirectory
    Copy-Item -LiteralPath "$PSScriptRoot/Prepare-DataDirectory.ps1" -Destination $inputDirectory
    Copy-Item -LiteralPath "$PSScriptRoot/Enable-BiometricSdk.ps1" -Destination $inputDirectory
    Copy-Item -LiteralPath "$PSScriptRoot/Diagnose-Biometrics.ps1" -Destination $inputDirectory
    Copy-Item -LiteralPath "$PSScriptRoot/Repair-DataPermissions.ps1" -Destination $inputDirectory
    Copy-Item -LiteralPath "$PSScriptRoot/Start-Maintenance.ps1" -Destination $inputDirectory
    Copy-Item -LiteralPath "$PSScriptRoot/Restore-WadaHouse.ps1" -Destination $inputDirectory
    Copy-Item -LiteralPath "$PSScriptRoot/Verify-BiometricTemplates.ps1" -Destination $inputDirectory
    Copy-Item -LiteralPath "$PSScriptRoot/Restart-WadaHouse.ps1" -Destination $inputDirectory
    Copy-Item -LiteralPath "$PSScriptRoot/INSTALLATION.txt" -Destination $inputDirectory
    New-Item -ItemType Directory -Path (Join-Path $inputDirectory 'biometric') | Out-Null
    Set-Content (Join-Path $inputDirectory 'biometric/README.txt') 'SDK Control iD não redistribuído. Consulte INSTALLATION.txt.' -Encoding UTF8
    $bootstrapClasses=Join-Path $work 'bootstrap-classes';New-Item -ItemType Directory -Path (Join-Path $bootstrapClasses 'br/com/wadahouse/bootstrap') -Force | Out-Null
    Get-ChildItem -LiteralPath (Join-Path $classDirectory 'br/com/wadahouse/bootstrap') -Filter '*.class' | Copy-Item -Destination (Join-Path $bootstrapClasses 'br/com/wadahouse/bootstrap')
    $manifest=Join-Path $work 'bootstrap-manifest.mf'
    [IO.File]::WriteAllText($manifest,"Manifest-Version: 1.0`r`nClass-Path: wadahouse-$script:ProductVersion.jar`r`n`r`n",[Text.Encoding]::ASCII)
    Invoke-Checked (Join-Path $jdk 'bin/jar.exe') @('--create','--file',(Join-Path $inputDirectory 'wadahouse-bootstrap.jar'),'--manifest',$manifest,'-C',$bootstrapClasses,'.')
    $runtime=Join-Path $work 'runtime'
    Invoke-Checked (Join-Path $jdk 'bin/jlink.exe') @('--add-modules',($script:Distribution.runtimeModules -join ','),'--bind-services','--include-locales=en,pt-BR','--strip-debug','--no-header-files','--no-man-pages','--output',$runtime)
    Copy-Item -LiteralPath (Join-Path $jdk 'NOTICE') -Destination (Join-Path $runtime 'NOTICE')
    $icon=Join-Path $work 'WadaHouse.ico'
    & "$PSScriptRoot/New-Icon.ps1" -JdkHome $jdk -ClassDirectory $classDirectory -LibraryDirectory $libraryDirectory -OutputFile $icon
    $imageParent=Join-Path $script:ReleaseRoot 'app-image'
    Reset-GeneratedDirectory $imageParent
    Invoke-Checked (Join-Path $jdk 'bin/jpackage.exe') @('--type','app-image','--name',$script:Distribution.product,'--app-version',$script:ProductVersion,'--vendor',$script:Distribution.vendor,'--description',$script:Distribution.description,'--input',$inputDirectory,'--main-jar','wadahouse-bootstrap.jar','--main-class','br.com.wadahouse.bootstrap.DistributionBootstrap','--runtime-image',$runtime,'--icon',$icon,'--dest',$imageParent,'--java-options','-Dspring.profiles.active=production','--arguments','--spring.profiles.active=production')
    Copy-Item -LiteralPath $icon -Destination (Join-Path $script:ReleaseRoot 'WadaHouse.ico')
    Copy-Item -LiteralPath (Join-Path $inputDirectory 'THIRD-PARTY-NOTICES.txt') -Destination $script:ReleaseRoot
    Copy-Item -LiteralPath (Join-Path $inputDirectory 'DEPENDENCIES.csv') -Destination $script:ReleaseRoot
    Copy-Item -LiteralPath (Join-Path $work 'jdeps.txt') -Destination $script:ReleaseRoot
    Write-Output "App-image: $imageParent/WadaHouse"
} finally { $env:JAVA_HOME=$oldJavaHome; $env:PATH=$oldPath }
