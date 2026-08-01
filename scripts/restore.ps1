param(
    [Parameter(Mandatory = $true)]
    [string]$BackupDirectory,
    [string]$ProjectName = "service-interaction-map"
)

$ErrorActionPreference = "Stop"
$resolvedBackup = Resolve-Path $BackupDirectory
$databaseDump = Join-Path $resolvedBackup "database.dump"
$filesArchive = Join-Path $resolvedBackup "files.tar.gz"
if (-not (Test-Path $databaseDump) -or -not (Test-Path $filesArchive)) {
    throw "Backup must contain database.dump and files.tar.gz"
}
$manifestPath = Join-Path $resolvedBackup "manifest.json"
if (Test-Path $manifestPath) {
    $manifest = Get-Content $manifestPath -Raw | ConvertFrom-Json
    $databaseHash = (Get-FileHash -Algorithm SHA256 $databaseDump).Hash.ToLowerInvariant()
    $filesHash = (Get-FileHash -Algorithm SHA256 $filesArchive).Hash.ToLowerInvariant()
    if ($manifest.databaseSha256 -and $manifest.databaseSha256 -ne $databaseHash) {
        throw "database.dump checksum does not match manifest.json"
    }
    if ($manifest.filesSha256 -and $manifest.filesSha256 -ne $filesHash) {
        throw "files.tar.gz checksum does not match manifest.json"
    }
}

function Invoke-Docker {
    & docker @args
    if ($LASTEXITCODE -ne 0) {
        throw "Docker command failed with exit code $LASTEXITCODE"
    }
}

Invoke-Docker compose -p $ProjectName stop backend
Invoke-Docker compose -p $ProjectName cp $databaseDump postgres:/tmp/service-map.dump
Invoke-Docker compose -p $ProjectName exec -T postgres sh -c "dropdb -U service_map --if-exists service_map && createdb -U service_map service_map && pg_restore -U service_map -d service_map --clean --if-exists /tmp/service-map.dump"
Invoke-Docker compose -p $ProjectName exec -T postgres rm -f /tmp/service-map.dump

Invoke-Docker compose -p $ProjectName start backend
Invoke-Docker compose -p $ProjectName cp $filesArchive backend:/tmp/service-map-files.tar.gz
Invoke-Docker compose -p $ProjectName exec -T -u root backend sh -c "rm -rf /app/storage/catalogs && mkdir -p /app/storage && tar -C /app/storage -xzf /tmp/service-map-files.tar.gz && chown -R 10001:10001 /app/storage && rm -f /tmp/service-map-files.tar.gz"
Invoke-Docker compose -p $ProjectName restart backend

Write-Host "Backup restored from: $resolvedBackup"
