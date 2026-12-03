#requires -Version 7.0
[CmdletBinding()]
param()
$ErrorActionPreference='Stop'
Import-Module (Join-Path $PSScriptRoot 'LocalEnvironment.psm1') -Force
try {
    $root=Get-FitCoreRoot
    $template=[IO.File]::ReadAllText((Join-Path $root '.env.example'))
    if (New-FitCorePrivateEnvironment (Join-Path $root '.env') $template) { Write-Host 'Created private .env. Set your local paths and credentials there; do not share it.' }
    else { Write-Host 'Existing private .env preserved without changes.' }
} catch { [Console]::Error.WriteLine('Environment setup failed: '+$_.Exception.Message); exit 1 }
