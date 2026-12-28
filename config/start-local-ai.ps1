param([ValidateRange(1, 65535)][int]$Port = 11434)

$ErrorActionPreference = 'Stop'
$root = Join-Path (Split-Path -Parent $PSScriptRoot) 'data\local-ai'
$ollama = Join-Path $root 'runtime\ollama.exe'
if (-not (Test-Path -LiteralPath $ollama -PathType Leaf)) {
    throw 'The project-local Ollama executable is missing.'
}

$baseUrl = "http://127.0.0.1:$Port"
function Test-Ollama {
    try {
        $result = Invoke-RestMethod -Uri "$baseUrl/api/version" -TimeoutSec 2
        return -not [string]::IsNullOrWhiteSpace($result.version)
    } catch {
        return $false
    }
}

if (Test-Ollama) { exit 0 }

$env:OLLAMA_HOST = "127.0.0.1:$Port"
$env:OLLAMA_MODELS = Join-Path $root 'models'
$env:OLLAMA_NO_CLOUD = '1'
$env:OLLAMA_NUM_PARALLEL = '1'
$env:OLLAMA_MAX_LOADED_MODELS = '1'
New-Item -ItemType Directory -Path $env:OLLAMA_MODELS -Force | Out-Null
$logName = 'ollama-' + [Guid]::NewGuid().ToString('N')
$server = Start-Process -FilePath $ollama -ArgumentList 'serve' -WindowStyle Hidden -PassThru `
    -RedirectStandardOutput (Join-Path $root "$logName.log") `
    -RedirectStandardError (Join-Path $root "$logName.err.log")
for ($attempt = 0; $attempt -lt 25 -and -not $server.HasExited; $attempt++) {
    if (Test-Ollama) { exit 0 }
    Start-Sleep -Milliseconds 250
}
if (-not (Test-Ollama)) {
    throw "Project-local Ollama did not start on port $Port. Check $logName.err.log."
}
