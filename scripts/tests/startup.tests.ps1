#requires -Version 7.0
param([Parameter(Mandatory=$true)][string]$Jdk21)
$ErrorActionPreference='Stop'
Import-Module (Join-Path $PSScriptRoot '../LocalEnvironment.psm1') -Force
$root=Get-FitCoreRoot
$directory=Join-Path ([IO.Path]::GetTempPath()) ('fitcore-startup-tests-'+[Guid]::NewGuid().ToString('N'))
[void][IO.Directory]::CreateDirectory($directory)
$passed=0; $failed=0
function Assert($Condition,[string]$Message='Assertion failed') { if (!$Condition) { throw $Message } }
function Case([string]$Name,[scriptblock]$Body) {
    try { & $Body; $script:passed++; Write-Host "PASS $Name" }
    catch { $script:failed++; Write-Host "FAIL $Name ($($_.Exception.GetType().Name))" }
}
function File([string]$Name,[string]$Text) {
    $path=Join-Path $directory $Name
    [IO.File]::WriteAllText($path,$Text,[Text.UTF8Encoding]::new($false)); return $path
}
function Reject([scriptblock]$Body) {
    $rejected=$false
    try { & $Body | Out-Null } catch { $rejected=$true; Assert (!$_.Exception.Message.Contains('SYNTHETIC_PRIVATE_VALUE')) 'Unsafe error text' }
    Assert $rejected 'Expected safe rejection'
}
function WithEnvironment([hashtable]$Values,[scriptblock]$Body) {
    $old=@{}; $present=[Environment]::GetEnvironmentVariables('Process')
    foreach($name in $Values.Keys) { $old[$name]=if($present.Contains($name)) { [string]$present[$name] } else { $null }; [Environment]::SetEnvironmentVariable($name,$Values[$name],'Process') }
    try { & $Body } finally { foreach($name in $old.Keys) { [Environment]::SetEnvironmentVariable($name,$old[$name],'Process') } }
}
function Base { return @{ JAVA_HOME=$Jdk21; SPRING_PROFILES_ACTIVE='test'; FITCORE_DB_PATH=(Join-Path $directory 'fitcore-test.db') } }

Case 'literal paths, spaces, comments and equals' {
    $values=Read-FitCoreEnvironmentFile (File 'literal.env' @'
JAVA_HOME="C:\Program Files\Java\jdk-21" # comment
FITCORE_DEMO_PASSWORD='SYNTHETIC_PRIVATE_VALUE=a # literal'
FITCORE_STRIPE_SECRET_KEY=abc=def#literal # comment
'@)
    Assert ($values.JAVA_HOME -ceq 'C:\Program Files\Java\jdk-21')
    Assert ($values.FITCORE_DEMO_PASSWORD -ceq 'SYNTHETIC_PRIVATE_VALUE=a # literal')
    Assert ($values.FITCORE_STRIPE_SECRET_KEY -ceq 'abc=def#literal')
}
Case 'UTF-8 BOM and CRLF' {
    $path=Join-Path $directory 'crlf.env'; [IO.File]::WriteAllBytes($path,([byte[]](0xEF,0xBB,0xBF)+[Text.Encoding]::UTF8.GetBytes("JAVA_HOME=C:\Program Files\Java`r`nFITCORE_DEMO_PASSWORD=a=b`r`n")))
    $values=Read-FitCoreEnvironmentFile $path
    Assert ($values.FITCORE_DEMO_PASSWORD -ceq 'a=b')
}
Case 'duplicate names fail' { Reject { Read-FitCoreEnvironmentFile (File 'duplicate.env' "JAVA_HOME=x`nJAVA_HOME=y") } }
Case 'unsupported and VITE names fail without values' { Reject { Read-FitCoreEnvironmentFile (File 'unknown.env' 'VITE_KEY=SYNTHETIC_PRIVATE_VALUE') } }
Case 'shell export syntax is rejected' { Reject { Read-FitCoreEnvironmentFile (File 'export.env' 'export JAVA_HOME=SYNTHETIC_PRIVATE_VALUE') } }
Case 'unclosed quotes fail safely' { Reject { Read-FitCoreEnvironmentFile (File 'quote.env' 'JAVA_HOME="SYNTHETIC_PRIVATE_VALUE') } }
Case 'text after a closing quote fails' { Reject { Read-FitCoreEnvironmentFile (File 'tail.env' 'JAVA_HOME="abc"SYNTHETIC_PRIVATE_VALUE') } }
Case 'control characters fail' { Reject { Read-FitCoreEnvironmentFile (File 'nul.env' ("JAVA_HOME=x"+[char]0)) } }
Case 'configuration is never executed or interpolated' {
    $marker=Join-Path $directory 'must-not-exist'
    $text='FITCORE_DEMO_PASSWORD=$(New-Item -ItemType File -Path '+$marker+')'
    $values=Read-FitCoreEnvironmentFile (File 'execution.env' $text)
    Assert ($values.FITCORE_DEMO_PASSWORD.StartsWith('$(')); Assert (!(Test-Path -LiteralPath $marker))
}
Case 'process configuration overrides file and does not change parent' {
    $path=File 'precedence.env' 'FITCORE_SERVER_PORT=8081'
    WithEnvironment @{FITCORE_SERVER_PORT='18091'} {
        $values=Get-FitCoreEnvironment $path; Assert ($values.FITCORE_SERVER_PORT -ceq '18091'); Assert ($env:FITCORE_SERVER_PORT -ceq '18091')
    }
}
Case 'explicit no-file mode ignores malformed files' {
    $values=Get-FitCoreEnvironment (File 'no-file.env' 'NOT CONFIGURATION') -NoEnvFile
    Assert ($values -is [hashtable])
}
Case 'environment-only startup configuration works' {
    WithEnvironment @{SPRING_PROFILES_ACTIVE='test';FITCORE_DB_PATH=(Join-Path $directory 'fitcore-test.db');FITCORE_SERVER_PORT='18091';FITCORE_STRIPE_ENABLED='false'} {
        $values=Get-FitCoreBackendConfiguration (Get-FitCoreEnvironment (Join-Path $directory 'absent.env'))
        Assert ($values.FITCORE_SERVER_PORT -ceq '18091')
    }
}
Case 'default development database is an explicit safe path' {
    $values=Get-FitCoreBackendConfiguration @{}
    Assert ($values.FITCORE_DB_PATH.EndsWith('development\fitcore-dev.db')); Assert ($values.SPRING_PROFILES_ACTIVE -ceq 'dev')
}
Case 'historical and relative database names are rejected before opening' {
    foreach($path in @('fitcore-test.db',(Join-Path $root 'fitcore.db'),(Join-Path $root 'backend/fitcore.db'))) {
        $values=Base; $values.FITCORE_DB_PATH=$path; Reject { Get-FitCoreBackendConfiguration $values }
    }
}
Case 'database filename must match selected profile' {
    $values=Base; $values.SPRING_PROFILES_ACTIVE='demo'; Reject { Get-FitCoreBackendConfiguration $values }
}
Case 'invalid ports, boolean values and profile fail' {
    foreach($pair in @(@('FITCORE_SERVER_PORT','70000'),@('FITCORE_STRIPE_ENABLED','yes'),@('SPRING_PROFILES_ACTIVE','prod'))) {
        $values=Base; $values[$pair[0]]=$pair[1]; Reject { Get-FitCoreBackendConfiguration $values }
    }
}
Case 'enabled Stripe rejects live key and missing signing secret' {
    $values=Base; $values.FITCORE_STRIPE_ENABLED='true'; $values.FITCORE_STRIPE_SECRET_KEY='sk_live_SYNTHETIC_PRIVATE_VALUE'
    Reject { Get-FitCoreBackendConfiguration $values }
    $values.FITCORE_STRIPE_SECRET_KEY='sk_test_fixture'; $values.FITCORE_STRIPE_ACCOUNT_ID='acct_fixture'; Reject { Get-FitCoreBackendConfiguration $values }
}
Case 'sandbox configuration and database path are stable across resolution' {
    $values=Base; $values.FITCORE_STRIPE_ENABLED='true'; $values.FITCORE_STRIPE_SECRET_KEY='sk_test_fixture'; $values.FITCORE_STRIPE_ACCOUNT_ID='acct_fixture'; $values.FITCORE_STRIPE_WEBHOOK_SECRET='whsec_fixture'
    $first=Get-FitCoreBackendConfiguration $values; $second=Get-FitCoreBackendConfiguration $values
    Assert ($first.FITCORE_DB_PATH -ceq $second.FITCORE_DB_PATH)
    $values.FITCORE_STRIPE_CANCEL_URL='https://other.example/member/checkout'; Reject { Get-FitCoreBackendConfiguration $values }
}
Case 'debug logging is refused by local scripts' {
    foreach($pair in @(@('FITCORE_LOG_LEVEL','DEBUG'),@('FITCORE_SHOW_SQL','true'),@('FITCORE_SQL_LOG_LEVEL','TRACE'))) {
        $values=Base; $values[$pair[0]]=$pair[1]; Reject { Get-FitCoreBackendConfiguration $values }
    }
}
Case 'new demos require seed credentials while existing profile files are preserved' {
    $values=Base; $values.SPRING_PROFILES_ACTIVE='demo'; $values.FITCORE_DB_PATH=Join-Path $directory 'fitcore-demo.db'
    Reject { Get-FitCoreBackendConfiguration $values }
    $values.FITCORE_DEMO_PASSWORD='SYNTHETIC_PRIVATE_VALUE'
    $resolved=Get-FitCoreBackendConfiguration $values
    Assert ($resolved.FITCORE_DB_PATH -ceq $values.FITCORE_DB_PATH)
    Assert (!(Test-Path -LiteralPath $values.FITCORE_DB_PATH))
}
Case 'initialization never overwrites existing private configuration' {
    $path=Join-Path $directory 'private.env'
    Assert (New-FitCorePrivateEnvironment $path 'FITCORE_DEMO_PASSWORD=SYNTHETIC_PRIVATE_VALUE')
    $before=[IO.File]::ReadAllBytes($path)
    Assert (!(New-FitCorePrivateEnvironment $path 'replacement'))
    Assert ([Convert]::ToBase64String($before) -ceq [Convert]::ToBase64String([IO.File]::ReadAllBytes($path)))
}
Case 'frontend child has no inherited private configuration or tokens' {
    WithEnvironment @{FITCORE_STRIPE_SECRET_KEY='sk_test_fixture';STRIPE_API_KEY='sk_test_wrong';SPRING_APPLICATION_JSON='SYNTHETIC_PRIVATE_VALUE';VITE_LEAK='SYNTHETIC_PRIVATE_VALUE';UNRELATED_SECRET='SYNTHETIC_PRIVATE_VALUE'} {
        $info=New-FitCoreProcessInfo (Get-Command node.exe).Source @('-e','if(Object.keys(process.env).some(k=>/^(FITCORE_|STRIPE_|SPRING_|VITE_|UNRELATED_SECRET)/.test(k)))process.exit(37)')
        Assert ((Invoke-FitCoreProcess $info) -eq 0); Assert ($env:STRIPE_API_KEY -ceq 'sk_test_wrong')
    }
}
Case 'backend credentials reach only explicitly configured child' {
    $info=New-FitCoreProcessInfo (Get-Command node.exe).Source @('-e','process.exit(process.env.FITCORE_STRIPE_SECRET_KEY==="sk_test_fixture"?0:38)') @{FITCORE_STRIPE_SECRET_KEY='sk_test_fixture'}
    Assert ((Invoke-FitCoreProcess $info) -eq 0)
    $build=New-FitCoreProcessInfo 'unused' @() @{JAVA_HOME=$Jdk21}
    Assert (!$build.Environment.ContainsKey('FITCORE_STRIPE_SECRET_KEY'))
}
Case 'child failure exit code is preserved' { Assert ((Invoke-FitCoreProcess (New-FitCoreProcessInfo (Get-Command node.exe).Source @('-e','process.exit(7)'))) -eq 7) }
Case 'child stdout and stderr remain visible through nested launchers' {
    $module=(Join-Path $root 'scripts/LocalEnvironment.psm1').Replace("'","''")
    $content="Import-Module '$module'" + [Environment]::NewLine + 'Invoke-FitCoreProcess (New-FitCoreProcessInfo (Get-Command node.exe).Source @(''-e'',''console.log("VISIBLE_STDOUT");console.error("VISIBLE_STDERR")'')) | Out-Null'
    $probe=File 'stream-probe.ps1' $content
    $result=Invoke-FitCoreProcess (New-FitCoreProcessInfo (Get-Command pwsh.exe).Source @('-NoProfile','-File',$probe)) -Capture
    Assert ($result.ExitCode -eq 0); Assert ($result.Text.Contains('VISIBLE_STDOUT')); Assert ($result.Text.Contains('VISIBLE_STDERR'))
}
Case 'actual JDK 21 validation is quiet and successful' { Assert ((Get-FitCoreJdk @{JAVA_HOME=$Jdk21}) -ceq $Jdk21) }
Case 'backend check resolves root from another working directory without rewriting env' {
    $path=File 'backend.env' ("JAVA_HOME=$Jdk21`nSPRING_PROFILES_ACTIVE=test`nFITCORE_DB_PATH="+(Join-Path $directory 'fitcore-test.db')+"`nFITCORE_STRIPE_ENABLED=false`nFITCORE_DEMO_PASSWORD=SYNTHETIC_PRIVATE_VALUE")
    $before=[IO.File]::ReadAllText($path)
    $info=New-FitCoreProcessInfo (Get-Command pwsh.exe).Source @('-NoProfile','-File',(Join-Path $root 'scripts/start-backend.ps1'),'-Check','-EnvFile',$path)
    $info.WorkingDirectory=$directory; $result=Invoke-FitCoreProcess $info -Capture
    Assert ($result.ExitCode -eq 0); Assert (!$result.Text.Contains('SYNTHETIC_PRIVATE_VALUE')); Assert ($before -ceq [IO.File]::ReadAllText($path)); Assert (!(Test-Path (Join-Path $directory 'fitcore-test.db')))
}
Case 'frontend check works independently of current directory and private env' {
    $info=New-FitCoreProcessInfo (Get-Command pwsh.exe).Source @('-NoProfile','-File',(Join-Path $root 'scripts/start-frontend.ps1'),'-Check')
    $info.WorkingDirectory=$directory; $result=Invoke-FitCoreProcess $info -Capture
    Assert ($result.ExitCode -eq 0); Assert ($result.Text.Contains('no private .env is read'))
}
Case 'explicit missing environment file fails rather than using another database' {
    $info=New-FitCoreProcessInfo (Get-Command pwsh.exe).Source @('-NoProfile','-File',(Join-Path $root 'scripts/start-backend.ps1'),'-Check','-EnvFile',(Join-Path $directory 'missing-private.env'))
    $result=Invoke-FitCoreProcess $info -Capture
    Assert ($result.ExitCode -eq 1); Assert ($result.Text.Contains('explicitly selected environment file does not exist'))
}
Write-Host "Startup tests: $passed passed, $failed failed, 0 skipped."
if($failed) { exit 1 }
