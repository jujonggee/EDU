param([switch]$Initialize, [switch]$Database)

$ErrorActionPreference = 'Stop'
if (-not $env:JAVA_HOME) {
    throw 'JAVA_HOME must point to a Java 17 JDK.'
}

$variables = @('SPRING_PROFILES_ACTIVE', 'EDU_SECURITY_DATA_KEY', 'EDU_SECURITY_LOOKUP_KEY',
    'EDU_BOOTSTRAP_LOGIN', 'EDU_BOOTSTRAP_PHONE', 'EDU_BOOTSTRAP_PASSWORD')
$previous = @{}
foreach ($name in $variables) { $previous[$name] = [Environment]::GetEnvironmentVariable($name, 'Process') }

Push-Location -LiteralPath $PSScriptRoot
try {
    if ($Database) {
        if (-not (Test-Path -LiteralPath '.\config\database.properties' -PathType Leaf)) {
            throw 'Database mode requires config\database.properties.'
        }
        $env:SPRING_PROFILES_ACTIVE = 'database-local'
    } else {
        if (-not $Initialize -and -not (Test-Path -LiteralPath '.\data\edu.mv.db')) {
            throw 'Run .\run-local.ps1 -Initialize to set up the first administrator.'
        }
        $dataKey, $lookupKey = & .\config\local-keys.ps1
        $env:SPRING_PROFILES_ACTIVE = 'local'
        $env:EDU_SECURITY_DATA_KEY = $dataKey
        $env:EDU_SECURITY_LOOKUP_KEY = $lookupKey
    }
    if ($Initialize) {
        $env:EDU_BOOTSTRAP_LOGIN = Read-Host 'Administrator ID (4-40 characters)'
        $env:EDU_BOOTSTRAP_PHONE = Read-Host 'Administrator phone'
        $password = Read-Host 'Administrator password (12-128 characters)' -AsSecureString
        $env:EDU_BOOTSTRAP_PASSWORD = [System.Net.NetworkCredential]::new('', $password).Password
        $password.Dispose()
    }
    & .\gradlew.bat --no-daemon bootRun
    if ($LASTEXITCODE -ne 0) { throw "edu exited with code $LASTEXITCODE" }
} finally {
    foreach ($name in $variables) {
        [Environment]::SetEnvironmentVariable($name, $previous[$name], 'Process')
    }
    Pop-Location
}
