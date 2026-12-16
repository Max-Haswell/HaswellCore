param(
    [Parameter(Mandatory = $true)]
    [ValidatePattern('^\d+$')]
    [string]$Version
)

$ErrorActionPreference = 'Stop'
$ProgressPreference = 'SilentlyContinue'

try {
    [System.Text.Encoding]::RegisterProvider([System.Text.CodePagesEncodingProvider]::Instance)
} catch {
    # Windows PowerShell/.NET Framework already has the legacy encodings built in.
}

$repoRoot = $env:GITHUB_WORKSPACE
if (-not $repoRoot) {
    $repoRoot = (Resolve-Path (Join-Path $PSScriptRoot '..')).Path
}
$inputDirectory = Join-Path $repoRoot 'windows-smoke-input'
$serverJarName = "HaswellCore-1.7.10-v$Version.jar"
$serverJar = Join-Path $inputDirectory $serverJarName
$libraryArchive = Join-Path $inputDirectory 'HaswellCore-libraries.zip'
$vanillaServerJar = Join-Path $inputDirectory 'ci-vanilla\vanilla-server-1.7.10.jar'
$startScript = Join-Path $PSScriptRoot 'start.bat'
$backupScript = Join-Path $PSScriptRoot 'backup-world.bat'
$smokeRoot = Join-Path $env:RUNNER_TEMP 'HaswellCore smoke тест with spaces'
$logRoot = Join-Path $repoRoot 'windows-smoke-logs'

$requiredPaths = @($serverJar, $libraryArchive, $vanillaServerJar, $startScript, $backupScript)
New-Item -ItemType Directory -Path $logRoot -Force | Out-Null
$preflight = @("version=$Version", "workspace=$repoRoot")
foreach ($requiredPath in $requiredPaths) {
    $preflight += "exists=$([bool](Test-Path -LiteralPath $requiredPath -PathType Leaf)) path=$requiredPath"
}
[System.IO.File]::WriteAllLines(
    (Join-Path $logRoot 'preflight.txt'),
    [string[]]$preflight,
    [System.Text.Encoding]::UTF8
)
foreach ($requiredPath in $requiredPaths) {
    if (-not (Test-Path -LiteralPath $requiredPath -PathType Leaf)) {
        throw "Required Windows smoke input is missing: $requiredPath"
    }
}

if (Test-Path -LiteralPath $smokeRoot) {
    Remove-Item -LiteralPath $smokeRoot -Recurse -Force
}
New-Item -ItemType Directory -Path $smokeRoot -Force | Out-Null

# Exercise RestartCommand's real cmd.exe argument vector. A path with spaces and '&' used
# to be concatenated into one unquoted command string, so Windows could not relaunch it.
$restartTestRoot = Join-Path $env:RUNNER_TEMP 'HaswellCore restart path regression with spaces'
if (Test-Path -LiteralPath $restartTestRoot) {
    Remove-Item -LiteralPath $restartTestRoot -Recurse -Force
}
$restartTestClasses = Join-Path $restartTestRoot 'classes'
$restartTestLibraries = Join-Path $restartTestRoot 'libraries'
New-Item -ItemType Directory -Path $restartTestClasses -Force | Out-Null
Expand-Archive -LiteralPath $libraryArchive -DestinationPath $restartTestLibraries -Force
$restartLibraryJars = @(
    Get-ChildItem -LiteralPath (Join-Path $restartTestLibraries 'libraries') -Recurse -File -Filter '*.jar' |
        ForEach-Object { $_.FullName }
)
$restartTestClasspath = (@($serverJar, $restartTestClasses) + $restartLibraryJars) -join ';'
$restartTestSource = Join-Path $PSScriptRoot 'RestartCommandWindowsSelfTest.java'
$restartCompileOutput = @(& javac.exe -encoding UTF-8 -d $restartTestClasses $restartTestSource 2>&1)
$restartCompileExit = $LASTEXITCODE
if ($restartCompileExit -ne 0) {
    $restartCompileDiagnostics = ($restartCompileOutput | ForEach-Object { $_.ToString() }) -join ' | '
    throw "Could not compile RestartCommandWindowsSelfTest.java (exit=$restartCompileExit): $restartCompileDiagnostics"
}
$restartTestOutput = @(& java.exe -cp $restartTestClasspath RestartCommandWindowsSelfTest 2>&1)
$restartTestExit = $LASTEXITCODE
$restartTestOutput | ForEach-Object { Write-Output $_ }
if ($restartTestExit -ne 0) {
    $restartTestDiagnostics = ($restartTestOutput | ForEach-Object { $_.ToString() }) -join ' | '
    throw "RestartCommand Windows path smoke test failed (exit=$restartTestExit): $restartTestDiagnostics"
}

function Read-EncodedLog {
    param(
        [Parameter(Mandatory = $true)][string]$Path,
        [Parameter(Mandatory = $true)][int]$CodePage
    )

    if (-not (Test-Path -LiteralPath $Path -PathType Leaf)) {
        return ''
    }

    for ($attempt = 0; $attempt -lt 4; $attempt++) {
        try {
            $encoding = [System.Text.Encoding]::GetEncoding($CodePage)
            return $encoding.GetString([System.IO.File]::ReadAllBytes($Path))
        } catch {
            Start-Sleep -Milliseconds 250
        }
    }
    return ''
}

function Copy-IfPresent {
    param([string]$Source, [string]$Destination)
    if (Test-Path -LiteralPath $Source -PathType Leaf) {
        Copy-Item -LiteralPath $Source -Destination $Destination -Force
    }
}

function Invoke-BackupWorldScript {
    param(
        [Parameter(Mandatory = $true)][string]$ScriptPath,
        [Parameter(Mandatory = $true)][string]$RelativeServerPath,
        [Parameter(Mandatory = $true)][string]$WorkingDirectory
    )

    $startInfo = New-Object System.Diagnostics.ProcessStartInfo
    $startInfo.FileName = $env:ComSpec
    $startInfo.Arguments = '/d /c ""{0}" "{1}" 7"' -f $ScriptPath, $RelativeServerPath
    $startInfo.WorkingDirectory = $WorkingDirectory
    $startInfo.UseShellExecute = $false
    $startInfo.CreateNoWindow = $true
    $startInfo.RedirectStandardOutput = $true
    $startInfo.RedirectStandardError = $true
    $process = [System.Diagnostics.Process]::Start($startInfo)
    $stdout = $process.StandardOutput.ReadToEnd()
    $stderr = $process.StandardError.ReadToEnd()
    $process.WaitForExit()
    if ($process.ExitCode -ne 0) {
        throw "backup-world.bat failed (exit=$($process.ExitCode)): $stdout`n$stderr"
    }
}

# Exercise the Windows backup script from a different working directory with a relative
# SERVER_DIR. This catches path doubling after pushd (and covers spaces in the server path).
$backupRoot = Join-Path $env:RUNNER_TEMP 'HaswellCore backup smoke test with spaces'
if (Test-Path -LiteralPath $backupRoot) {
    Remove-Item -LiteralPath $backupRoot -Recurse -Force
}
$relativeServer = 'server path with spaces'
$backupServer = Join-Path $backupRoot $relativeServer
$backupWorld = Join-Path $backupServer 'world'
New-Item -ItemType Directory -Path (Join-Path $backupWorld 'DIM-1/region') -Force | Out-Null
New-Item -ItemType Directory -Path (Join-Path $backupWorld 'DIM1/region') -Force | Out-Null
New-Item -ItemType Directory -Path (Join-Path $backupWorld 'region') -Force | Out-Null
Set-Content -LiteralPath (Join-Path $backupWorld 'level.dat') -Value 'level' -NoNewline
Set-Content -LiteralPath (Join-Path $backupWorld 'DIM-1/region/r.0.0.mca') -Value 'nether' -NoNewline
Set-Content -LiteralPath (Join-Path $backupWorld 'DIM1/region/r.0.0.mca') -Value 'end' -NoNewline
Set-Content -LiteralPath (Join-Path $backupWorld 'region/r.0.0.mca') -Value 'overworld' -NoNewline

Invoke-BackupWorldScript -ScriptPath $backupScript -RelativeServerPath $relativeServer -WorkingDirectory $backupRoot
$backupArchives = @(Get-ChildItem -LiteralPath (Join-Path $backupServer 'backups') -Filter 'backup-*.tar.gz' -File)
if ($backupArchives.Count -ne 1) {
    throw "Expected one backup archive in '${backupServer}\backups', found $($backupArchives.Count)."
}
$firstBackupArchive = $backupArchives[0].FullName
$backupMembers = @(& tar -tzf $firstBackupArchive)
if ($LASTEXITCODE -ne 0) {
    throw "Could not list backup archive '$firstBackupArchive'."
}
foreach ($expectedMember in @(
    'world/level.dat',
    'world/DIM-1/region/r.0.0.mca',
    'world/DIM1/region/r.0.0.mca',
    'world/region/r.0.0.mca'
)) {
    $memberCount = @($backupMembers | Where-Object { $_.Trim() -eq $expectedMember }).Count
    if ($memberCount -ne 1) {
        throw "Expected '$expectedMember' exactly once in the Windows backup archive; found $memberCount."
    }
}

# A second invocation must add a distinct archive rather than overwrite the first run.
Set-Content -LiteralPath (Join-Path $backupWorld 'level.dat') -Value 'level-second' -NoNewline
Invoke-BackupWorldScript -ScriptPath $backupScript -RelativeServerPath $relativeServer -WorkingDirectory $backupRoot
$backupArchives = @(Get-ChildItem -LiteralPath (Join-Path $backupServer 'backups') -Filter 'backup-*.tar.gz' -File)
if ($backupArchives.Count -ne 2) {
    throw "Expected two distinct Windows backup archives after a repeated run, found $($backupArchives.Count)."
}
foreach ($archive in $backupArchives) {
    $null = @(& tar -tzf $archive.FullName)
    if ($LASTEXITCODE -ne 0) {
        throw "Repeated backup produced an invalid archive '$($archive.FullName)'."
    }
}
Write-Output 'PASS Windows backup script relative-path and repeat-run tests'

$runs = @(
    @{ Name = 'cp1251-default-affinity'; CodePage = 1251; Charset = 'windows-1251'; EnableAffinity = $false },
    @{ Name = 'cp866-affinity-opt-in'; CodePage = 866; Charset = 'IBM866'; EnableAffinity = $true }
)

foreach ($run in $runs) {
    $runDirectory = Join-Path $smokeRoot $run.Name
    New-Item -ItemType Directory -Path $runDirectory -Force | Out-Null
    $process = $null
    $writer = $null
    $bootLog = Join-Path $runDirectory 'boot.log'
    $latestLog = Join-Path $runDirectory 'logs\latest.log'

    try {
        Copy-Item -LiteralPath $serverJar -Destination (Join-Path $runDirectory $serverJarName)
        Copy-Item -LiteralPath $startScript -Destination (Join-Path $runDirectory 'start.bat')
        Expand-Archive -LiteralPath $libraryArchive -DestinationPath $runDirectory -Force
        # This is a standalone HaswellCore baseline, not a test of the published Gravit-only
        # server jar. Replace it in the temporary folder with the upstream artifact and refresh
        # its checksum; the release archive's patched bytes and MD5 are verified in the Linux job.
        $serverLibrary = Join-Path $runDirectory 'libraries\net\minecraft\server\1.7.10\server-1.7.10.jar'
        if (-not (Test-Path -LiteralPath $serverLibrary -PathType Leaf)) {
            throw 'The libraries archive is missing the server-1.7.10.jar entry.'
        }
        Copy-Item -LiteralPath $vanillaServerJar -Destination $serverLibrary -Force
        $vanillaMd5 = (Get-FileHash -LiteralPath $serverLibrary -Algorithm MD5).Hash.ToLowerInvariant()
        [System.IO.File]::WriteAllText(
            "$serverLibrary.md5",
            $vanillaMd5,
            [System.Text.Encoding]::ASCII
        )
        Set-Content -LiteralPath (Join-Path $runDirectory 'eula.txt') -Value 'eula=true' -Encoding ASCII

        $jansiJar = Get-ChildItem -LiteralPath (Join-Path $runDirectory 'libraries') -Recurse -File -Filter 'jansi-1.18.jar' | Select-Object -First 1
        if (-not $jansiJar) {
            throw 'The offline libraries archive does not contain JANSI 1.18.'
        }
        Add-Type -AssemblyName System.IO.Compression.FileSystem
        $jansiArchive = [System.IO.Compression.ZipFile]::OpenRead($jansiJar.FullName)
        try {
            $windowsAnsiClass = $jansiArchive.GetEntry('org/fusesource/jansi/WindowsAnsiOutputStream.class')
        } finally {
            $jansiArchive.Dispose()
        }
        if (-not $windowsAnsiClass) {
            throw 'JANSI 1.18 is present, but its WindowsAnsiOutputStream class is missing.'
        }

        if ($run.EnableAffinity) {
            $config = "cauldron:`r`n  optimization:`r`n    affinityLocking: true`r`n"
            [System.IO.File]::WriteAllText(
                (Join-Path $runDirectory 'HaswellCore.yml'),
                $config,
                [System.Text.UTF8Encoding]::new($false)
            )
        }

        $runnerPath = Join-Path $runDirectory 'run-smoke.cmd'
        $runnerLines = @(
            '@echo off',
            "chcp $($run.CodePage) > codepage.txt",
            'call start.bat 2>&1',
            'exit /b %errorlevel%'
        )
        [System.IO.File]::WriteAllLines($runnerPath, [string[]]$runnerLines, [System.Text.Encoding]::ASCII)

        $env:LANG_OPTS = '-Dhaswellcore.language=ru'
        $env:JAVA_TOOL_OPTIONS = "-Dfile.encoding=$($run.Charset)"

        $encoding = [System.Text.Encoding]::GetEncoding($run.CodePage)
        $startInfo = New-Object System.Diagnostics.ProcessStartInfo
        $startInfo.FileName = $env:ComSpec
        $startInfo.Arguments = "/d /c `"$runnerPath`""
        $startInfo.WorkingDirectory = $runDirectory
        $startInfo.UseShellExecute = $false
        $startInfo.CreateNoWindow = $true
        $startInfo.RedirectStandardOutput = $true
        $startInfo.RedirectStandardError = $true
        $startInfo.StandardOutputEncoding = $encoding
        $startInfo.StandardErrorEncoding = $encoding
        $process = [System.Diagnostics.Process]::Start($startInfo)
        $writer = [System.IO.StreamWriter]::new($bootLog, $false, $encoding)
        $consoleBuffer = [System.Text.StringBuilder]::new()
        $stdoutReader = $process.StandardOutput
        $stderrReader = $process.StandardError
        $stdoutTask = $stdoutReader.ReadLineAsync()
        $stderrTask = $stderrReader.ReadLineAsync()
        $stdoutFinished = $false
        $stderrFinished = $false
        if ($run.EnableAffinity) {
            $affinityPattern = '\[HaswellCore\] We''re locked in!|\[HaswellCore\] Couldn''t bind to a CPU core!'
        } else {
            $affinityPattern = '\[HaswellCore\] Refusing to lock affinity, disabled in HaswellCore\.yml'
        }
        $affinityObserved = $false
        $affinityDeadline = $null

        $deadline = [DateTime]::UtcNow.AddMinutes(5)
        $done = $false
        while ([DateTime]::UtcNow -lt $deadline) {
            if (-not $stdoutFinished -and $stdoutTask.IsCompleted) {
                $line = $stdoutTask.Result
                if ($null -eq $line) {
                    $stdoutFinished = $true
                } else {
                    $writer.WriteLine($line)
                    $writer.Flush()
                    [void]$consoleBuffer.AppendLine($line)
                    $stdoutTask = $stdoutReader.ReadLineAsync()
                }
            }
            if (-not $stderrFinished -and $stderrTask.IsCompleted) {
                $line = $stderrTask.Result
                if ($null -eq $line) {
                    $stderrFinished = $true
                } else {
                    $writer.WriteLine($line)
                    $writer.Flush()
                    [void]$consoleBuffer.AppendLine($line)
                    $stderrTask = $stderrReader.ReadLineAsync()
                }
            }

            $consoleText = $consoleBuffer.ToString()
            if ($consoleText -match $affinityPattern) {
                $affinityObserved = $true
            }
            if ($consoleText.Contains('Готово (')) {
                $done = $true
            }
            if ($done -and -not $affinityObserved) {
                $latestDuringStartup = Read-EncodedLog -Path $latestLog -CodePage $run.CodePage
                if ($latestDuringStartup -match $affinityPattern) {
                    $affinityObserved = $true
                } elseif (-not $affinityDeadline) {
                    # The readiness banner can precede the first tick, where MinecraftServer
                    # emits its affinity result. Keep draining both streams before stopping it.
                    $affinityDeadline = [DateTime]::UtcNow.AddSeconds(30)
                }
            }
            if ($done -and $affinityObserved) {
                break
            }
            if ($done -and $affinityDeadline -and [DateTime]::UtcNow -ge $affinityDeadline) {
                break
            }
            if ($process.HasExited -and $stdoutFinished -and $stderrFinished) {
                break
            }
            Start-Sleep -Milliseconds 100
        }

        if (-not $done) {
            $consoleText = $consoleBuffer.ToString()
            $consoleTail = ($consoleText -split "`r?`n" | Select-Object -Last 35) -join [Environment]::NewLine
            Write-Host "--- $($run.Name) console tail ---"
            Write-Host $consoleTail
            if ($consoleTail.Length -gt 2500) {
                $consoleTail = $consoleTail.Substring($consoleTail.Length - 2500)
            }
            throw "Windows smoke did not reach the Russian Done banner for $($run.Name).`nConsole tail:`n$consoleTail"
        }

        if ($process -and -not $process.HasExited) {
            & taskkill.exe /PID $process.Id /T /F | Out-Null
            $process.WaitForExit(10000) | Out-Null
        }
        $writer.Flush()
        $writer.Dispose()
        $writer = $null

        $consoleText = $consoleBuffer.ToString()
        $latestText = Read-EncodedLog -Path $latestLog -CodePage $run.CodePage
        if ($consoleText -notmatch [regex]::Escape("Starting $serverJarName")) {
            throw "start.bat did not select the current release jar ($serverJarName)."
        }
        if ($consoleText -notmatch [regex]::Escape('Готово (')) {
            throw "Russian console output was not decoded correctly under code page $($run.CodePage)."
        }
        if ($consoleText -match 'Unable to instantiate org\.fusesource\.jansi\.WindowsAnsiOutputStream|WindowsAnsiOutputStream.*missing the proper constructor') {
            Write-Warning 'JANSI could not attach to this hosted runner''s redirected console; the native interactive Windows color path must be checked in a real terminal.'
        }
        $ansiPattern = [string][char]27 + '\[[0-9;]*[A-Za-z]'
        $plainConsoleText = [regex]::Replace($consoleText, $ansiPattern, '')
        $headerPattern = '\[[0-9]{2}:[0-9]{2}:[0-9]{2}\]\s+\[(?:TRACE|DEBUG|INFO|WARN|WARNING|ERROR|FATAL|ОШИБКА|ПРЕДУПРЕЖДЕНИЕ)\]'
        $duplicateHeaderLines = @(
            $plainConsoleText -split "`r?`n" | Where-Object {
                [regex]::Matches($_, $headerPattern).Count -gt 1
            }
        )
        if ($duplicateHeaderLines.Count -gt 0) {
            throw "Console output contains nested timestamp/level headers: $($duplicateHeaderLines[0])"
        }
        $expectedBanner = 'This server is running HaswellCore \(Cauldron-compatible\) version 1\.7\.10-haswellcore-v' + [regex]::Escape($Version)
        if ($latestText -notmatch $expectedBanner) {
            throw 'The server log is missing the expected HaswellCore version banner.'
        }

        if ($latestText -notmatch $affinityPattern) {
            if ($run.EnableAffinity) {
                $affinityFailure = 'Affinity opt-in produced neither a lock result nor the expected graceful Windows fallback.'
            } else {
                $affinityFailure = 'Affinity locking was not disabled by default on Windows.'
            }
            $latestTail = ($latestText -split "`r?`n" | Select-Object -Last 25) -join [Environment]::NewLine
            $consoleTail = ($consoleText -split "`r?`n" | Select-Object -Last 25) -join [Environment]::NewLine
            if ($latestTail.Length -gt 1600) {
                $latestTail = $latestTail.Substring($latestTail.Length - 1600)
            }
            if ($consoleTail.Length -gt 1600) {
                $consoleTail = $consoleTail.Substring($consoleTail.Length - 1600)
            }
            throw "$affinityFailure`nlatest.log tail:`n$latestTail`nconsole tail:`n$consoleTail"
        }

        Write-Host "PASS $($run.Name): start.bat booted $serverJarName from a Unicode path with spaces; Russian output round-tripped through code page $($run.CodePage)."
    } finally {
        if ($process -and -not $process.HasExited) {
            & taskkill.exe /PID $process.Id /T /F | Out-Null
            $process.WaitForExit(10000) | Out-Null
        }
        if ($writer) {
            $writer.Flush()
            $writer.Dispose()
            $writer = $null
        }
        Start-Sleep -Milliseconds 500
        Copy-IfPresent -Source $bootLog -Destination (Join-Path $logRoot "$($run.Name)-console.log")
        Copy-IfPresent -Source $latestLog -Destination (Join-Path $logRoot "$($run.Name)-latest.log")
        if ($process) {
            $process.Dispose()
        }
    }
}

Remove-Item Env:\LANG_OPTS -ErrorAction SilentlyContinue
Remove-Item Env:\JAVA_TOOL_OPTIONS -ErrorAction SilentlyContinue
Write-Host 'Windows standalone baseline smoke tests passed: cp1251, cp866, start.bat, JANSI packaging, and affinity behavior. The published Gravit AuthLib archive is verified separately.'
