param(
    [string]$OutputDirectory = "./backups",
    [string]$ProjectName = "service-interaction-map"
)

$ErrorActionPreference = "Stop"
$stamp = Get-Date -Format "yyyyMMdd-HHmmss"
$backupDirectory = Join-Path (Resolve-Path -Path (New-Item -ItemType Directory -Force $OutputDirectory)) "service-map-$stamp"
New-Item -ItemType Directory -Force $backupDirectory | Out-Null

function Invoke-Docker {
    & docker @args
    if ($LASTEXITCODE -ne 0) {
        throw "Docker command failed with exit code $LASTEXITCODE"
    }
}

Invoke-Docker compose -p $ProjectName exec -T postgres sh -c "pg_dump -U service_map -d service_map -Fc -f /tmp/service-map.dump"
Invoke-Docker compose -p $ProjectName cp postgres:/tmp/service-map.dump (Join-Path $backupDirectory "database.dump")
Invoke-Docker compose -p $ProjectName exec -T postgres rm -f /tmp/service-map.dump

Invoke-Docker compose -p $ProjectName exec -T backend tar -C /app/storage -czf /tmp/service-map-files.tar.gz .
Invoke-Docker compose -p $ProjectName cp backend:/tmp/service-map-files.tar.gz (Join-Path $backupDirectory "files.tar.gz")
Invoke-Docker compose -p $ProjectName exec -T backend rm -f /tmp/service-map-files.tar.gz

@{
    createdAt = (Get-Date).ToUniversalTime().ToString("o")
    database = "database.dump"
    databaseSha256 = (Get-FileHash -Algorithm SHA256 (Join-Path $backupDirectory "database.dump")).Hash.ToLowerInvariant()
    files = "files.tar.gz"
    filesSha256 = (Get-FileHash -Algorithm SHA256 (Join-Path $backupDirectory "files.tar.gz")).Hash.ToLowerInvariant()
    schema = "Flyway"
    dockerProject = $ProjectName
} | ConvertTo-Json | Set-Content -Encoding UTF8 (Join-Path $backupDirectory "manifest.json")

Write-Host "Backup created: $backupDirectory"
