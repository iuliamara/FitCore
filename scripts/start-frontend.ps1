#requires -Version 7.0
[CmdletBinding()]
param([switch]$Check)
$ErrorActionPreference='Stop'
Import-Module (Join-Path $PSScriptRoot 'LocalEnvironment.psm1') -Force
try {
    $root=Get-FitCoreRoot
    $node=Get-Command node.exe -ErrorAction SilentlyContinue
    if (!$node) { throw 'Install the supported Node.js 24 toolchain first.' }
    $vite=Join-Path $root 'node_modules/vite/bin/vite.js'
    if (!(Test-Path -LiteralPath $vite)) { throw 'Frontend dependencies are missing. Run npm.cmd ci from the repository root.' }
    $version=Invoke-FitCoreProcess (New-FitCoreProcessInfo $node.Source @('--version')) -Capture
    if ($version.ExitCode -ne 0 -or $version.Text -notmatch '^v24\.(\d+)\.' -or [int]$Matches[1] -lt 21) { throw 'Use the supported Node.js 24.21 or later in the 24.x line.' }
    if ($Check) { Write-Host 'Frontend startup validated; no private .env is read and no server started.'; exit 0 }
    Write-Host 'Starting the frontend at http://localhost:5173 with strict port handling.'
    exit (Invoke-FitCoreProcess (New-FitCoreProcessInfo $node.Source @($vite,'--host','localhost','--port','5173','--strictPort')))
} catch { [Console]::Error.WriteLine('FitCore frontend startup failed: '+$_.Exception.Message); exit 1 }
