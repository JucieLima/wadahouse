param([Parameter(Mandatory)][string]$Jar,[Parameter(Mandatory)][string]$OutputDirectory)
. "$PSScriptRoot/Common.ps1"
Add-Type -AssemblyName System.IO.Compression.FileSystem
$licenses=Join-Path $OutputDirectory 'licenses'; New-Item -ItemType Directory -Path $licenses -Force | Out-Null
$pomIndex=@{}
Get-ChildItem (Join-Path $HOME '.m2/repository') -Filter '*.pom' -Recurse -File | ForEach-Object { $pomIndex[$_.Name]=$_.FullName }
function Read-PomLicenses([string]$Path,[int]$Depth=0){
    if (-not $Path -or $Depth -gt 8) { return @() }
    [xml]$pom=Get-Content -LiteralPath $Path -Raw -Encoding UTF8
    $found=@($pom.SelectNodes("/*[local-name()='project']/*[local-name()='licenses']/*[local-name()='license']/*[local-name()='name']") | ForEach-Object InnerText)
    if ($found.Count -gt 0) { return $found }
    $parent=$pom.SelectSingleNode("/*[local-name()='project']/*[local-name()='parent']")
    if ($null -ne $parent) { return Read-PomLicenses $pomIndex[([string]$parent.artifactId+'-'+[string]$parent.version+'.pom')] ($Depth+1) }
    return @()
}
$rows=New-Object System.Collections.Generic.List[object]
$outer=[IO.Compression.ZipFile]::OpenRead($Jar)
try {
    foreach($entry in @($outer.Entries | Where-Object FullName -Like 'BOOT-INF/lib/*.jar')){
        $memory=New-Object IO.MemoryStream; $stream=$entry.Open(); try{$stream.CopyTo($memory)}finally{$stream.Dispose()};$memory.Position=0
        $nested=New-Object IO.Compression.ZipArchive($memory,[IO.Compression.ZipArchiveMode]::Read)
        try{
            $name=[IO.Path]::GetFileName($entry.FullName);$stem=[IO.Path]::GetFileNameWithoutExtension($name) -replace '-win$',''
            $license=@(Read-PomLicenses $pomIndex[($stem+'.pom')])
            if($name -like 'jna-*'){$license=@('Apache-2.0 OR LGPL-2.1-or-later')}
            if($name -like 'jasperreports*'){$license=@('LGPL-3.0-or-later')}
            if($name -like 'xml-apis-ext*'){$license=@('Apache-2.0; W3C DOM/SAC notices')}
            if($license.Count -eq 0){throw "Licença não identificada no POM de $name. Confira antes de distribuir."}
            $folder=Join-Path $licenses $name;New-Item -ItemType Directory -Path $folder | Out-Null
            foreach($notice in @($nested.Entries | Where-Object { $_.Length -gt 0 -and $_.FullName -match '(?i)(^|/)(LICENSE[^/]*|NOTICE[^/]*|COPYING[^/]*|COPYRIGHT[^/]*|license/[^/]+)$' })){
                $destination=Join-Path $folder ($notice.FullName -replace '[/\\:]','_')
                $source=$notice.Open();$target=[IO.File]::Create($destination);try{$source.CopyTo($target)}finally{$source.Dispose();$target.Dispose()}
            }
            $sha=[Security.Cryptography.SHA256]::Create();$memory.Position=0;try{$hash=([BitConverter]::ToString($sha.ComputeHash($memory))).Replace('-','').ToLowerInvariant()}finally{$sha.Dispose()}
            $rows.Add([pscustomobject]@{Jar=$name;License=($license -join ' / ');SHA256=$hash;Pom=$stem+'.pom'})
        }finally{$nested.Dispose();$memory.Dispose()}
    }
}finally{$outer.Dispose()}
$rows | Sort-Object Jar | Export-Csv -LiteralPath (Join-Path $OutputDirectory 'DEPENDENCIES.csv') -NoTypeInformation -Encoding UTF8
Copy-Item -LiteralPath (Join-Path $script:ProjectRoot 'src/main/resources/legal') -Destination (Join-Path $licenses 'document-services') -Recurse
Copy-Item -LiteralPath (Join-Path $script:ProjectRoot 'src/main/resources/security/SecLists-LICENSE.txt') -Destination $licenses
# The vendor-repacked JNA omits its notices; preserve the upstream notice explicitly.
$jnaLicense=Join-Path $script:ToolRoot 'JNA-4.5.1-LICENSE.txt'
if(-not(Test-Path $jnaLicense)){Invoke-WebRequest 'https://raw.githubusercontent.com/java-native-access/jna/4.5.1/LICENSE' -OutFile $jnaLicense}
Copy-Item -LiteralPath $jnaLicense -Destination $licenses
@"
WadaHouse $script:ProductVersion - THIRD-PARTY NOTICES

Runtime: Eclipse Temurin $($script:Distribution.jdk.release), GPLv2 with Classpath Exception.
The private runtime retains the module licenses in runtime/legal.
Corresponding OpenJDK sources: $($script:Distribution.jdk.sourceUrl)
JavaFX: GPLv2 with Classpath Exception (OpenJFX 21.0.13).
Full resolved JAR inventory and SHA-256: DEPENDENCIES.csv.
Extracted upstream notices: licenses/ (also retained in the nested JARs).
JasperReports 7.1.1: LGPLv3; OpenPDF: LGPLv2.1/MPL2.0; DejaVu: Bitstream/Arev.
JNA 4.5.1: dual Apache-2.0/LGPL-2.1-or-later; use the Apache option with its notices.
SecLists offline data: MIT; original notices preserved.

Control iD CIDBio 1.7.0 and its native libraries/drivers are NOT redistributed:
no explicit redistribution permission was found in the supplied SDK or public documentation.
Obtain them legitimately from Control iD and follow INSTALLATION.txt after authorization.

Accompany redistributed binaries with the sources/ directory supplied beside the
installer: exact OpenJDK, OpenJFX, JasperReports and OpenPDF source archives.

No third-party library was modified. Users may extract/replace nested JARs and rebuild
the executable image with the versioned packaging scripts. Preserve applicable source
availability, relinking and notice obligations when redistributing modified packages.
No code-signing certificate was supplied. The EXE/installer are unsigned; Windows may
display SmartScreen or publisher warnings. Do not disable Windows security protections.
"@ | Set-Content -LiteralPath (Join-Path $OutputDirectory 'THIRD-PARTY-NOTICES.txt') -Encoding UTF8
