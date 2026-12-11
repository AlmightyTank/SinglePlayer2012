$ErrorActionPreference = 'Stop'
$repo = (Resolve-Path (Join-Path $PSScriptRoot '../..')).Path
$fixture = Join-Path ([IO.Path]::GetTempPath()) ('sp2012-launcher-' + [Guid]::NewGuid())
$originalJavaHome = $env:JAVA_HOME

function Check-Launch([string]$expectedWorld, [string]$expectedJava) {
    $output = (& cmd.exe /d /c (Join-Path $fixture 'run.bat') 25 2>&1) -join "`n"
    if ($LASTEXITCODE -ne 0 -or
        $output.IndexOf($expectedWorld.Replace('/', '\'), [StringComparison]::OrdinalIgnoreCase) -lt 0 -or
        $output.IndexOf($expectedJava.Replace('/', '\'), [StringComparison]::OrdinalIgnoreCase) -lt 0 -or
        !$output.Contains('-Ddarkan.xpRate=25')) {
        throw "Launcher selected an incorrect layout or runtime. $output"
    }
}

try {
    New-Item -ItemType Directory -Path $fixture | Out-Null
    $launcher = Get-Content (Join-Path $repo 'run.bat') -Raw
    # Capture the Java invocation while executing the real layout and validation logic.
    $launcher = $launcher.Replace('"%JAVA_BIN%" -Xmx3g', 'echo CAPTURE "%JAVA_BIN%" -Xmx3g')
    Set-Content (Join-Path $fixture 'run.bat') $launcher
    foreach ($directory in @('darkan-world-server/build/libs', 'darkan-client/build/libs',
            'darkan-cache', 'jdk/bin', 'world', 'runtime/bin', 'cache')) {
        New-Item -ItemType Directory -Force (Join-Path $fixture $directory) | Out-Null
    }
    foreach ($file in @('darkan-world-server/build/libs/world-server-2.0.12-all.jar',
            'darkan-client/build/libs/darkan-client-shaded-1.0.1-all.jar',
            'darkan-cache/main_file_cache.dat2', 'jdk/bin/java.exe',
            'runtime/bin/java.exe', 'cache/main_file_cache.dat2')) {
        [IO.File]::WriteAllText((Join-Path $fixture $file), 'fixture')
    }
    $env:JAVA_HOME = Join-Path $fixture 'jdk'
    Check-Launch (Join-Path $fixture 'darkan-world-server/build/libs/world-server-2.0.12-all.jar') (Join-Path $fixture 'jdk/bin/java.exe')
    [IO.File]::WriteAllText((Join-Path $fixture 'world/world-server.jar'), 'fixture')
    # An incomplete release layout must still select the source layout.
    Check-Launch (Join-Path $fixture 'darkan-world-server/build/libs/world-server-2.0.12-all.jar') (Join-Path $fixture 'jdk/bin/java.exe')
    [IO.File]::WriteAllText((Join-Path $fixture 'client.jar'), 'fixture')
    Check-Launch (Join-Path $fixture 'world/world-server.jar') (Join-Path $fixture 'runtime/bin/java.exe')
    $output = (& cmd.exe /d /c (Join-Path $fixture 'run.bat') invalid 2>&1) -join "`n"
    if ($LASTEXITCODE -eq 0 -or !$output.Contains('Usage:')) { throw 'Invalid XP rate accepted' }
    # The rejected native command is expected. Do not leak its exit code to pwsh CI.
    $global:LASTEXITCODE = 0
    Write-Output 'PASS: Windows source, incomplete release and release layouts; runtime selection; XP argument validation'
} finally {
    $env:JAVA_HOME = $originalJavaHome
    if (Test-Path -LiteralPath $fixture) {
        Remove-Item -LiteralPath $fixture -Recurse -Force
    }
}
