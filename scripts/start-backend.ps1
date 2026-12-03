#requires -Version 7.0
[CmdletBinding()]
param([switch]$Rebuild,[switch]$Check,[switch]$NoEnvFile,[string]$EnvFile)
$ErrorActionPreference='Stop'
Import-Module (Join-Path $PSScriptRoot 'LocalEnvironment.psm1') -Force
try {
    $root=Get-FitCoreRoot
    if ($NoEnvFile -and $EnvFile) { throw 'Choose either -NoEnvFile or -EnvFile, not both.' }
    if ($EnvFile -and !(Test-Path -LiteralPath $EnvFile)) { throw 'The explicitly selected environment file does not exist. Correct -EnvFile or use -NoEnvFile.' }
    if (!$EnvFile) { $EnvFile=Join-Path $root '.env' }
    $config=Get-FitCoreBackendConfiguration (Get-FitCoreEnvironment -Path $EnvFile -NoEnvFile:$NoEnvFile)
    $config.JAVA_HOME=Get-FitCoreJdk $config
    if ($Check) { Write-Host 'Backend configuration and JDK 21 validated; no server started. Stripe account/mode verification occurs at application startup.'; exit 0 }
    $jar=Join-Path $root 'backend/build/libs/fitcore-backend-0.0.1-SNAPSHOT.jar'
    if ($Rebuild -or !(Test-Path -LiteralPath $jar)) {
        Write-Host 'Building the backend JAR with the pinned wrapper; billing credentials are excluded from the build environment.'
        $info=New-FitCoreProcessInfo (Join-Path $env:SystemRoot 'System32/cmd.exe') @('/d','/s','/c','.\backend\gradlew.bat -p backend bootJar --no-daemon --console=plain') @{JAVA_HOME=$config.JAVA_HOME}
        $code=Invoke-FitCoreProcess $info
        if ($code -ne 0) { exit $code }
    }
    Write-Host 'Starting FitCore with its persistent configured database. Stop with Ctrl+C.'
    $code=Invoke-FitCoreProcess (New-FitCoreProcessInfo (Join-Path $config.JAVA_HOME 'bin/java.exe') @('-jar',$jar) $config)
    exit $code
} catch { [Console]::Error.WriteLine('FitCore backend startup failed: '+$_.Exception.Message); exit 1 }
