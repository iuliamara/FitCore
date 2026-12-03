#requires -Version 7.0
Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'
$script:Repository = Split-Path -Parent $PSScriptRoot
$script:Allowed = [Collections.Generic.HashSet[string]]::new([StringComparer]::Ordinal)
foreach ($name in [IO.File]::ReadAllLines((Join-Path $PSScriptRoot 'environment-variables.txt'))) { [void]$script:Allowed.Add($name) }

function Get-FitCoreRoot { return $script:Repository }

function Read-FitCoreEnvironmentFile([string]$Path) {
    $values = @{}
    if (!(Test-Path -LiteralPath $Path)) { return $values }
    try {
        $item = Get-Item -LiteralPath $Path
        if ($item.PSIsContainer -or ($item.Attributes -band [IO.FileAttributes]::ReparsePoint) -or $item.Length -gt 1048576) { throw 'invalid file' }
        $text = [Text.UTF8Encoding]::new($false,$true).GetString([IO.File]::ReadAllBytes($item.FullName)).TrimStart([char]0xFEFF)
    } catch { throw 'Cannot read environment file. Use a regular UTF-8 file (maximum 1 MiB) with private read permissions.' }
    $lineNumber = 0
    foreach ($line in ($text -split "`r?`n")) {
        $lineNumber++
        if ($line -match '[\x00-\x08\x0B-\x1F\x7F]') { throw "Invalid control character in environment file at line $lineNumber." }
        $entry = $line.Trim()
        if (!$entry -or $entry.StartsWith('#')) { continue }
        if ($entry -notmatch '^([A-Z][A-Z0-9_]*)\s*=(.*)$') { throw "Expected NAME=value in environment file at line $lineNumber." }
        $name = $Matches[1]; $value = $Matches[2].Trim()
        if (!$script:Allowed.Contains($name)) { throw "Unsupported configuration name in environment file at line $lineNumber. See scripts/environment-variables.txt." }
        if ($values.ContainsKey($name)) { throw "Duplicate configuration name in environment file at line $lineNumber." }
        if ($value.StartsWith('"') -or $value.StartsWith("'")) {
            $quote = $value[0]; $end = $value.IndexOf($quote,1)
            if ($end -lt 0) { throw "Unclosed quoted value in environment file at line $lineNumber." }
            $tail = $value.Substring($end+1).Trim()
            if ($tail -and !$tail.StartsWith('#')) { throw "Unexpected text after quoted value in environment file at line $lineNumber." }
            $value = $value.Substring(1,$end-1)
        } else { $value = ($value -replace '\s+#.*$','').TrimEnd() }
        $values[$name] = $value
    }
    return $values
}

function Get-FitCoreEnvironment([string]$Path = (Join-Path $script:Repository '.env'), [switch]$NoEnvFile) {
    $values = if ($NoEnvFile) { @{} } else { Read-FitCoreEnvironmentFile $Path }
    $inherited = [Environment]::GetEnvironmentVariables('Process')
    foreach ($name in $script:Allowed) {
        if ($inherited.Contains($name)) { $values[$name] = [string]$inherited[$name] }
    }
    return $values
}

function New-FitCorePrivateEnvironment([string]$Path, [string]$Template) {
    try {
        $stream = [IO.File]::Open($Path,[IO.FileMode]::CreateNew,[IO.FileAccess]::Write,[IO.FileShare]::None)
    } catch [IO.IOException] {
        if (Test-Path -LiteralPath $Path) { return $false }
        throw 'Cannot create private environment file. Check directory permissions.'
    }
    try {
        $bytes = [Text.UTF8Encoding]::new($false).GetBytes($Template)
        $stream.Write($bytes,0,$bytes.Length)
    } finally { $stream.Dispose() }
    # Apply only on new files; never alter an existing user's file or its ACL.
    if ($IsWindows) {
        $identity = [Security.Principal.WindowsIdentity]::GetCurrent().User
        $acl = Get-Acl -LiteralPath $Path
        $acl.SetAccessRuleProtection($true,$false)
        $acl.SetOwner($identity)
        $acl.AddAccessRule([Security.AccessControl.FileSystemAccessRule]::new($identity,'FullControl','Allow'))
        $acl.AddAccessRule([Security.AccessControl.FileSystemAccessRule]::new([Security.Principal.SecurityIdentifier]::new('S-1-5-18'),'FullControl','Allow'))
        try { Set-Acl -LiteralPath $Path -AclObject $acl } catch { throw 'Private environment file created, but permissions could not be restricted. Restrict its ACL before adding credentials.' }
    }
    return $true
}

function New-FitCoreProcessInfo([string]$Executable, [string[]]$Arguments, [hashtable]$Configuration = @{}) {
    $info = [Diagnostics.ProcessStartInfo]::new()
    $info.FileName = $Executable; $info.WorkingDirectory = $script:Repository
    $info.UseShellExecute = $false; $info.CreateNoWindow = $true
    foreach ($argument in $Arguments) { [void]$info.ArgumentList.Add($argument) }
    $info.Environment.Clear()
    # Explicit OS/tool essentials. No inherited FITCORE_, STRIPE_, SPRING_, VITE_,
    # Java options, npm tokens or arbitrary application credentials enter a child.
    foreach ($name in @('PATH','PATHEXT','SystemRoot','WINDIR','COMSPEC','OS','TEMP','TMP','USERPROFILE','APPDATA','LOCALAPPDATA','HOME','HOMEDRIVE','HOMEPATH','PROCESSOR_ARCHITECTURE','NUMBER_OF_PROCESSORS')) {
        $value = [Environment]::GetEnvironmentVariable($name,'Process')
        if ($null -ne $value) { $info.Environment[$name] = $value }
    }
    foreach ($name in $Configuration.Keys) {
        if (!$script:Allowed.Contains($name)) { throw 'Unsupported child configuration name.' }
        $info.Environment[$name] = [string]$Configuration[$name]
    }
    return $info
}

function Invoke-FitCoreProcess([Diagnostics.ProcessStartInfo]$Info, [switch]$Capture) {
    $process = [Diagnostics.Process]::new(); $process.StartInfo = $Info
    # Explicit pipes also work in hidden/nested PowerShell hosts, where a child
    # otherwise loses the parent's standard handles despite running successfully.
    $Info.RedirectStandardOutput = $true; $Info.RedirectStandardError = $true
    try {
        try { [void]$process.Start() } catch { throw 'Could not start the configured tool. Check its installation and local execution permissions.' }
        if ($Capture) {
            $stdout = $process.StandardOutput.ReadToEndAsync(); $stderr = $process.StandardError.ReadToEndAsync()
            while (!$process.WaitForExit(250)) { }
            return @{ ExitCode=$process.ExitCode; Text=($stdout.GetAwaiter().GetResult()+$stderr.GetAwaiter().GetResult()) }
        }
        $streams=@(
            @{ Reader=$process.StandardOutput; Pending=$process.StandardOutput.ReadLineAsync(); Writer=[Console]::Out; Done=$false },
            @{ Reader=$process.StandardError; Pending=$process.StandardError.ReadLineAsync(); Writer=[Console]::Error; Done=$false }
        )
        while (!$process.HasExited -or !$streams[0].Done -or !$streams[1].Done) {
            $read=$false
            foreach($stream in $streams) {
                if (!$stream.Done -and $stream.Pending.IsCompleted) {
                    $line=$stream.Pending.GetAwaiter().GetResult()
                    if ($null -eq $line) { $stream.Done=$true }
                    else { $stream.Writer.WriteLine($line); $stream.Pending=$stream.Reader.ReadLineAsync() }
                    $read=$true
                }
            }
            if (!$read) { Start-Sleep -Milliseconds 25 }
        }
        $process.WaitForExit()
        return $process.ExitCode
    } finally {
        try { if (!$process.HasExited) { $process.Kill($true); [void]$process.WaitForExit(10000) } } catch { }
        $process.Dispose()
    }
}

function Get-FitCoreBackendConfiguration([hashtable]$Values) {
    $config = @{}; foreach ($name in $Values.Keys) { $config[$name] = $Values[$name] }
    $profile = if ($config.ContainsKey('SPRING_PROFILES_ACTIVE')) { $config.SPRING_PROFILES_ACTIVE } else { 'dev' }
    if ($profile -cnotin @('dev','demo','test')) { throw 'SPRING_PROFILES_ACTIVE must select dev, demo or test.' }
    $config.SPRING_PROFILES_ACTIVE = $profile
    $port = if ($config.ContainsKey('FITCORE_SERVER_PORT')) { $config.FITCORE_SERVER_PORT } else { '8081' }
    if ($port -notmatch '^\d{1,5}$' -or [int]$port -lt 1 -or [int]$port -gt 65535) { throw 'FITCORE_SERVER_PORT must be an integer from 1 to 65535.' }
    $config.FITCORE_SERVER_PORT = $port
    foreach ($name in @('FITCORE_STRIPE_ENABLED','FITCORE_LOCAL_MEMBERSHIPS_ENABLED','FITCORE_DB_INITIALIZE','FITCORE_MIGRATIONS_ENABLED','FITCORE_DB_FOREIGN_KEYS','FITCORE_COOKIE_SECURE','FITCORE_SHOW_SQL')) {
        if ($config.ContainsKey($name) -and $config[$name] -cnotin @('true','false')) { throw "$name must be true or false." }
    }
    if (($config.ContainsKey('FITCORE_LOG_LEVEL') -and $config.FITCORE_LOG_LEVEL -cnotin @('INFO','WARN','ERROR','OFF')) -or
        ($config.ContainsKey('FITCORE_SQL_LOG_LEVEL') -and $config.FITCORE_SQL_LOG_LEVEL -cne 'OFF') -or $config['FITCORE_SHOW_SQL'] -ceq 'true') {
        throw 'Local startup requires FITCORE_LOG_LEVEL INFO/WARN/ERROR/OFF, FITCORE_SHOW_SQL=false and FITCORE_SQL_LOG_LEVEL=OFF. HTTP/SQL debug output is not supported by these scripts.'
    }
    if (!$config.ContainsKey('FITCORE_DB_PATH') -or !$config.FITCORE_DB_PATH) {
        if ($profile -eq 'test') { throw 'Set an explicit absolute FITCORE_DB_PATH for the test profile.' }
        $folder = if ($profile -eq 'dev') { 'development' } else { 'demo' }
        $config.FITCORE_DB_PATH = Join-Path ([Environment]::GetFolderPath('UserProfile')) ".fitcore\$folder\fitcore-$profile.db"
    }
    try { $path = [IO.Path]::GetFullPath($config.FITCORE_DB_PATH) } catch { throw 'FITCORE_DB_PATH must be a valid absolute profile database path.' }
    if (![IO.Path]::IsPathFullyQualified($config.FITCORE_DB_PATH) -or [IO.Path]::GetFileName($path) -cne "fitcore-$profile.db") {
        throw 'FITCORE_DB_PATH must be absolute and named fitcore-<profile>.db. Historical fitcore.db files are forbidden.'
    }
    if (Test-Path -LiteralPath $path) {
        $item = Get-Item -LiteralPath $path
        if ($item.PSIsContainer -or ($item.Attributes -band [IO.FileAttributes]::ReparsePoint)) { throw 'FITCORE_DB_PATH must be a regular file, not a link or directory.' }
    } elseif ($config['FITCORE_DB_INITIALIZE'] -ceq 'false') { throw 'Database initialization is disabled and the configured database does not exist.' }
    $config.FITCORE_DB_PATH = $path
    if ($profile -eq 'demo' -and (!(Test-Path -LiteralPath $path) -or (Get-Item -LiteralPath $path).Length -eq 0)) {
        $password=[string]$config['FITCORE_DEMO_PASSWORD']
        if ([string]::IsNullOrWhiteSpace($password) -or $password.Length -lt 12 -or [Text.Encoding]::UTF8.GetByteCount($password) -gt 72) {
            throw 'A new demo database requires FITCORE_DEMO_PASSWORD with at least 12 characters and at most 72 UTF-8 bytes. Existing seeded demos may leave it empty.'
        }
    }
    if ($config['FITCORE_STRIPE_ENABLED'] -ceq 'true') {
        if ($config['FITCORE_STRIPE_SECRET_KEY'] -cnotmatch '^(sk|rk)_test_[A-Za-z0-9]+$') { throw 'Set a valid FITCORE_STRIPE_SECRET_KEY test credential privately.' }
        if ($config['FITCORE_STRIPE_ACCOUNT_ID'] -cnotmatch '^acct_[A-Za-z0-9]+$') { throw 'Set FITCORE_STRIPE_ACCOUNT_ID for the intended sandbox.' }
        if ($config['FITCORE_STRIPE_WEBHOOK_SECRET'] -cnotmatch '^whsec_[A-Za-z0-9]+$') { throw 'Set FITCORE_STRIPE_WEBHOOK_SECRET from the current listener readiness output.' }
        foreach ($name in @('FITCORE_STRIPE_SUCCESS_URL','FITCORE_STRIPE_CANCEL_URL')) {
            if (!$config.ContainsKey($name)) { $config[$name]='http://localhost:5173/member/checkout' }
            $uri=$null
            if (![Uri]::TryCreate($config[$name],[UriKind]::Absolute,[ref]$uri) -or $uri.UserInfo -or $uri.Query -or $uri.Fragment -or $uri.AbsolutePath -cne '/member/checkout' -or
                !($uri.Scheme -eq 'https' -or ($uri.Scheme -eq 'http' -and $uri.Host -in @('localhost','127.0.0.1')))) { throw "$name must be a trusted absolute /member/checkout URL without query or fragment." }
        }
        $success=[Uri]$config.FITCORE_STRIPE_SUCCESS_URL; $cancel=[Uri]$config.FITCORE_STRIPE_CANCEL_URL
        if ($success.Authority -ne $cancel.Authority -or $success.Scheme -ne $cancel.Scheme) { throw 'Stripe return URLs must use the same trusted application origin.' }
    }
    return $config
}

function Get-FitCoreJdk([hashtable]$Configuration) {
    $jdk = $Configuration['JAVA_HOME']
    if (!$jdk) {
        $javac = Get-Command javac.exe -ErrorAction SilentlyContinue
        if ($javac) { $jdk = Split-Path -Parent (Split-Path -Parent $javac.Source) }
    }
    if (!$jdk -or ![IO.Path]::IsPathFullyQualified($jdk) -or !(Test-Path -LiteralPath (Join-Path $jdk 'bin/java.exe')) -or !(Test-Path -LiteralPath (Join-Path $jdk 'bin/javac.exe'))) { throw 'Set JAVA_HOME to an installed JDK 21 containing java.exe and javac.exe.' }
    foreach ($tool in @('java','javac')) {
        $result=Invoke-FitCoreProcess (New-FitCoreProcessInfo (Join-Path $jdk "bin/$tool.exe") @('-version') @{JAVA_HOME=$jdk}) -Capture
        if ($result.ExitCode -ne 0 -or $result.Text -notmatch '(?:version\s+"|javac\s+)21(?:\.|"|\s)') { throw 'The configured Java and javac must both be version 21.' }
    }
    return $jdk
}

Export-ModuleMember -Function Get-FitCoreRoot,Read-FitCoreEnvironmentFile,Get-FitCoreEnvironment,New-FitCorePrivateEnvironment,New-FitCoreProcessInfo,Invoke-FitCoreProcess,Get-FitCoreBackendConfiguration,Get-FitCoreJdk
