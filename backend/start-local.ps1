[CmdletBinding()]
param()

$ErrorActionPreference = 'Stop'
$repoRoot = Split-Path -Parent $PSScriptRoot
$jar = Join-Path $PSScriptRoot 'build/libs/careersync-backend.jar'
if (!(Test-Path -LiteralPath $jar -PathType Leaf)) {
    throw 'Build the backend first with .\gradlew.bat bootJar from backend/.'
}

Push-Location -LiteralPath $repoRoot
try {
    # Capture Compose output in memory. It includes credentials.
    $rendered = docker compose config --format json 2>$null
    if ($LASTEXITCODE -ne 0) { throw 'Could not resolve Compose configuration. Check the repository .env and Docker CLI.' }
    $postgres = ($rendered -join "`n" | ConvertFrom-Json).services.postgres
} finally {
    Pop-Location
}

$password = [string]$postgres.environment.CAREERSYNC_DB_PASSWORD
$port = $postgres.ports | Where-Object { $_.target -eq 5432 -and $_.host_ip -eq '127.0.0.1' } | Select-Object -First 1
if ([string]::IsNullOrEmpty($password) -or !$port.published) {
    throw 'Compose must provide the application password and a loopback PostgreSQL port.'
}

$previousPassword = $env:CAREERSYNC_DB_PASSWORD
$previousPort = $env:CAREERSYNC_DB_PORT
try {
    $env:CAREERSYNC_DB_PASSWORD = $password
    $env:CAREERSYNC_DB_PORT = [string]$port.published
    & java '-Duser.timezone=Asia/Kolkata' -jar $jar
    $code = $LASTEXITCODE
} finally {
    $env:CAREERSYNC_DB_PASSWORD = $previousPassword
    $env:CAREERSYNC_DB_PORT = $previousPort
}
exit $code
