[CmdletBinding()]
param(
    [string]$StorageConfig = (Join-Path (Split-Path -Parent (Split-Path -Parent $PSScriptRoot)) 'CareerSyncSecrets/supabase-storage.env'),
    [switch]$StorageSmokeTest
)

$ErrorActionPreference = 'Stop'
$repoRoot = Split-Path -Parent $PSScriptRoot
$jar = Join-Path $PSScriptRoot 'build/libs/careersync-backend.jar'
if (!$StorageSmokeTest -and !(Test-Path -LiteralPath $jar -PathType Leaf)) {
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

$settings = @{
    CAREERSYNC_DB_PASSWORD = $password
    CAREERSYNC_DB_PORT = [string]$port.published
}
$storageNames = @('CAREERSYNC_STORAGE_ENDPOINT','CAREERSYNC_STORAGE_REGION','CAREERSYNC_STORAGE_ACCESS_KEY',
    'CAREERSYNC_STORAGE_SECRET_KEY','CAREERSYNC_STORAGE_BUCKET','CAREERSYNC_STORAGE_MAX_BYTES','CAREERSYNC_PUBLIC_BASE_URL')
if (Test-Path -LiteralPath $StorageConfig -PathType Leaf) {
    foreach ($line in Get-Content -LiteralPath $StorageConfig) {
        if ($line -match '^\s*([A-Z_]+)\s*=\s*(.*?)\s*$' -and $Matches[1] -in $storageNames) {
            $name, $value = $Matches[1], $Matches[2]
            if ($value.Length -ge 2 -and $value[0] -in @('"', "'") -and $value[-1] -eq $value[0]) {
                $value = $value.Substring(1, $value.Length - 2)
            }
            if ($value) { $settings[$name] = $value }
        }
    }
}
if (!$settings.ContainsKey('CAREERSYNC_PUBLIC_BASE_URL') -and !$env:CAREERSYNC_PUBLIC_BASE_URL) {
    $settings.CAREERSYNC_PUBLIC_BASE_URL = 'http://127.0.0.1:8080'
}
if ($StorageSmokeTest) { $settings.CAREERSYNC_STORAGE_SMOKE = 'true' }
$previous = @{}
try {
    foreach ($name in $settings.Keys) {
        $previous[$name] = [Environment]::GetEnvironmentVariable($name)
        [Environment]::SetEnvironmentVariable($name, $settings[$name])
    }
    if ($StorageSmokeTest) {
        Push-Location -LiteralPath $PSScriptRoot
        try { & .\gradlew.bat :test --tests '*SupabaseStorageSmokeTest' }
        finally { Pop-Location }
    } else {
        & java '-Duser.timezone=Asia/Kolkata' -jar $jar
    }
    $code = $LASTEXITCODE
} finally {
    foreach ($name in $previous.Keys) {
        [Environment]::SetEnvironmentVariable($name, $previous[$name])
    }
}
exit $code
