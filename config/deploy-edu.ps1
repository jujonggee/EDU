param(
    [Parameter(Mandatory = $true)][string]$JarPath,
    [Parameter(Mandatory = $true)][string]$JavaPath,
    [switch]$Restart
)

$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
$releaseDirectory = Join-Path $root 'data\deploy'
$publicUrl = 'https://my-edu.duckdns.org/login'
$port = 8093

function Get-EduListener {
    Get-NetTCPConnection -LocalAddress 127.0.0.1 -LocalPort $port -State Listen -ErrorAction SilentlyContinue
}

function Test-PublicEdu {
    $status = & curl.exe --fail --silent --max-time 5 --output NUL --write-out '%{http_code}' $publicUrl
    return $LASTEXITCODE -eq 0 -and $status -eq '200'
}

function Start-EduRelease([string]$path) {
    $log = [IO.Path]::ChangeExtension($path, '.log')
    $command = '"' + $JavaPath + '" -jar "' + $path + '" --spring.profiles.active=caddy --server.port=' + $port
    $command += ' --logging.file.name="' + $log + '"'
    if ($env:EDU_LOCAL_AI_MODEL -match '^[a-zA-Z0-9._:/-]+$') {
        $command += ' --edu.ai.model=' + $env:EDU_LOCAL_AI_MODEL
    }
    if ($env:EDU_LOCAL_AI_PORT -match '^[0-9]+$') {
        $command += ' --edu.ai.port=' + $env:EDU_LOCAL_AI_PORT
    }
    $startup = New-CimInstance -ClientOnly -ClassName Win32_ProcessStartup -Property @{ShowWindow = [uint16]0}
    $started = Invoke-CimMethod -ClassName Win32_Process -MethodName Create -Arguments @{
        CommandLine = $command
        CurrentDirectory = $root
        ProcessStartupInformation = $startup
    }
    if ($started.ReturnValue -ne 0) { throw "Unable to start EDU (Windows status $($started.ReturnValue))." }
    Get-Process -Id $started.ProcessId
}

function Wait-EduRelease([Diagnostics.Process]$process) {
    $deadline = [DateTime]::UtcNow.AddSeconds(75)
    do {
        if ($process.HasExited) { throw "EDU exited with code $($process.ExitCode). See $releaseDirectory for logs." }
        if ((Get-EduListener).OwningProcess -eq $process.Id -and (Test-PublicEdu)) { return }
        Start-Sleep -Milliseconds 750
    } while ([DateTime]::UtcNow -lt $deadline)
    throw "The new EDU process did not serve the HTTPS login page."
}

$lockPath = Join-Path $releaseDirectory 'deploy.lock'
$lock = [IO.File]::Open($lockPath, 'OpenOrCreate', 'ReadWrite', 'None')
try {
    $hash = (Get-FileHash -LiteralPath $JarPath).Hash.ToLowerInvariant()
    $release = Join-Path $releaseDirectory "edu-$hash.jar"
    if (!(Test-Path -LiteralPath $release) -or (Get-FileHash -LiteralPath $release).Hash -ne $hash) {
        Copy-Item -LiteralPath $JarPath -Destination $release -Force
    }

    $previousJar = $null
    $listener = Get-EduListener
    if ($listener) {
        $current = Get-CimInstance Win32_Process -Filter "ProcessId=$($listener.OwningProcess)"
        $jarPattern = '-jar\s+"(' + [regex]::Escape($releaseDirectory) + '\\edu-[a-f0-9]{64}\.jar)"'
        if ($current.CommandLine -match $jarPattern) {
            $previousJar = $Matches[1]
            if (!$Restart -and $previousJar -eq $release -and (Test-PublicEdu)) {
                Write-Output "EDU is already serving release $($hash.Substring(0, 12))."
                return
            }
        } elseif ($current.CommandLine -notmatch 'kr\.edu\.EduApplication' -or
                  !$current.CommandLine.Contains((Join-Path $root 'build\classes\java\main'))) {
            throw "Port $port is held by a process outside this EDU deployment."
        }
    }

    $modelFile = Join-Path $root 'data\local-ai\model-name.txt'
    if (!$env:EDU_LOCAL_AI_MODEL -and (Test-Path -LiteralPath $modelFile)) {
        $env:EDU_LOCAL_AI_MODEL = (Get-Content -LiteralPath $modelFile -Raw).Trim()
        $aiPort = if ($env:EDU_LOCAL_AI_PORT) { $env:EDU_LOCAL_AI_PORT } else { 11434 }
        & powershell.exe -NoProfile -NonInteractive -ExecutionPolicy RemoteSigned -File (Join-Path $PSScriptRoot 'start-local-ai.ps1') -Port $aiPort
        if ($LASTEXITCODE -ne 0) { Write-Warning 'Ollama did not start. Existing lessons remain available.' }
    }

    if ($listener) {
        Stop-Process -Id $listener.OwningProcess
        Wait-Process -Id $listener.OwningProcess -Timeout 10 -ErrorAction SilentlyContinue
    }
    $process = $null
    try {
        $process = Start-EduRelease $release
        Wait-EduRelease $process
    } catch {
        if ($process -and !$process.HasExited) {
            $process.Kill()
            $process.WaitForExit()
        }
        if ($previousJar -and $previousJar -ne $release) {
            $restored = Start-EduRelease $previousJar
            Wait-EduRelease $restored
            Write-Warning 'The previous EDU release was restored.'
        }
        throw
    }
    Write-Output "EDU release $($hash.Substring(0, 12)) is serving $publicUrl."
} finally {
    $lock.Dispose()
}
