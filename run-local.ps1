param([switch]$Initialize, [switch]$Caddy)

$ErrorActionPreference = 'Stop'
if (-not $env:JAVA_HOME) {
    throw 'JAVA_HOME must point to a Java 17 JDK.'
}

$variables = @('SPRING_PROFILES_ACTIVE',
    'EDU_BOOTSTRAP_LOGIN', 'EDU_BOOTSTRAP_PHONE', 'EDU_BOOTSTRAP_PASSWORD')
$previous = @{}
foreach ($name in $variables) { $previous[$name] = [Environment]::GetEnvironmentVariable($name, 'Process') }

Push-Location -LiteralPath $PSScriptRoot
try {
    if (-not (Test-Path -LiteralPath '.\config\database.properties' -PathType Leaf)) {
        throw 'Create config/database.properties with the MariaDB connection settings.'
    }
    $env:SPRING_PROFILES_ACTIVE = if ($Caddy) { 'caddy' } else { 'database-local' }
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
