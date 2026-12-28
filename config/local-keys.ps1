$ErrorActionPreference = 'Stop'
$dataDirectory = Join-Path (Split-Path -Parent $PSScriptRoot) 'data'

function Read-EduKey([string]$name) {
    $path = Join-Path $dataDirectory $name
    if (-not (Test-Path -LiteralPath $path)) {
        if (Test-Path -LiteralPath (Join-Path $dataDirectory 'edu.mv.db')) {
            throw 'Restore the local key files before opening the existing edu database.'
        }
        $bytes = [byte[]]::new(32)
        $generator = [Security.Cryptography.RandomNumberGenerator]::Create()
        try {
            $generator.GetBytes($bytes)
            ConvertTo-SecureString ([Convert]::ToBase64String($bytes)) -AsPlainText -Force |
                ConvertFrom-SecureString | Set-Content -LiteralPath $path -Encoding Ascii
        } finally {
            $generator.Dispose()
        }
    }
    $protected = Get-Content -LiteralPath $path | ConvertTo-SecureString
    try {
        [System.Net.NetworkCredential]::new('', $protected).Password
    } finally {
        $protected.Dispose()
    }
}

New-Item -ItemType Directory -Path $dataDirectory -Force | Out-Null
$lockPath = Join-Path $dataDirectory '.local-keys.lock'
$lock = [System.IO.File]::Open($lockPath, 'OpenOrCreate', 'ReadWrite', 'None')
try {
    $dataKey = Read-EduKey 'edu-data.key'
    $lookupKey = Read-EduKey 'edu-lookup.key'
    $dataKey
    $lookupKey
} finally {
    $lock.Dispose()
}
