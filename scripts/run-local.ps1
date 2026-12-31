param(
    [switch]$SkipTests
)

$ErrorActionPreference = 'Stop'
$repoRoot = Split-Path -Parent $PSScriptRoot
$envFile = Join-Path $repoRoot '.env'

if (Test-Path $envFile) {
    Get-Content $envFile | ForEach-Object {
        $line = $_.Trim()
        if (-not $line -or $line.StartsWith('#')) { return }
        $parts = $line.Split('=', 2)
        if ($parts.Count -eq 2) {
            [Environment]::SetEnvironmentVariable($parts[0].Trim(), $parts[1].Trim(), 'Process')
        }
    }
    Write-Host "Loaded environment from $envFile"
} else {
    Write-Host "No .env found; using current process environment and application defaults."
}

if (-not $env:RABBITMQ_USERNAME -or -not $env:RABBITMQ_PASSWORD) {
    throw "RABBITMQ_USERNAME and RABBITMQ_PASSWORD must be set (use .env.example as a template)."
}

Push-Location (Join-Path $repoRoot 'hm-dianping')
try {
    if ($SkipTests) {
        & mvn spring-boot:run '-DskipTests'
    } else {
        & mvn spring-boot:run
    }
} finally {
    Pop-Location
}
