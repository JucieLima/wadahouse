param([string]$JdkHome,[string]$ClassDirectory,[string]$LibraryDirectory,[string]$OutputFile)
. "$PSScriptRoot/Common.ps1"
$classes=Join-Path (Split-Path -Parent $OutputFile) 'icon-classes';New-Item -ItemType Directory -Path $classes | Out-Null
$classpath=$ClassDirectory+';'+(Join-Path $LibraryDirectory '*')
Invoke-Checked (Join-Path $JdkHome 'bin/javac.exe') @('-encoding','UTF-8','-cp',$classpath,'-d',$classes,(Join-Path $PSScriptRoot 'java/br/com/wadahouse/view/PackagingIcon.java'))
$png=$OutputFile+'.png'
Invoke-Checked (Join-Path $JdkHome 'bin/java.exe') @('-cp',($classes+';'+$classpath),'br.com.wadahouse.view.PackagingIcon',$png)
$bytes=[IO.File]::ReadAllBytes($png);$writer=New-Object IO.BinaryWriter([IO.File]::Create($OutputFile))
try{ $writer.Write([uint16]0);$writer.Write([uint16]1);$writer.Write([uint16]1);$writer.Write([byte]0);$writer.Write([byte]0);$writer.Write([byte]0);$writer.Write([byte]0);$writer.Write([uint16]1);$writer.Write([uint16]32);$writer.Write([uint32]$bytes.Length);$writer.Write([uint32]22);$writer.Write($bytes) }finally{$writer.Dispose()}
