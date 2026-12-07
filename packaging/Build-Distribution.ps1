$ErrorActionPreference='Stop'
& "$PSScriptRoot/Build-AppImage.ps1"
& "$PSScriptRoot/Test-AppImage.ps1"
& "$PSScriptRoot/Test-RecoveryAssistant.ps1"
& "$PSScriptRoot/Build-Installer.ps1"
& "$PSScriptRoot/Complete-Release.ps1"
