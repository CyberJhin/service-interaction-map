. (Join-Path $PSScriptRoot "run-common.ps1")
Initialize-ProjectEnvironment
Assert-DockerReady
Assert-Command -Name "java" -InstallHint "Установите JDK 21 и добавьте java в PATH."

$javaVersionOutput = & java --version
$javaVersionExitCode = $LASTEXITCODE
$javaVersion = ($javaVersionOutput | Select-Object -First 1) -join ""
if ($javaVersionExitCode -ne 0) { throw "Не удалось определить версию Java" }
if ($javaVersion -notmatch '(?:version ")?21(?:\.|"|\s)') {
    Write-Warning "Ожидается JDK 21. Обнаружено: $javaVersion"
}

$env:SPRING_PROFILES_ACTIVE = "prod"
$postgresPort = if ($env:POSTGRES_PORT) { $env:POSTGRES_PORT } else { "5432" }
$localDatabase = if ($env:POSTGRES_LOCAL_DATABASE) { $env:POSTGRES_LOCAL_DATABASE } else { "service_map_local" }
if ($localDatabase -notmatch '^[a-zA-Z_][a-zA-Z0-9_]*$') { throw "Некорректное имя POSTGRES_LOCAL_DATABASE: $localDatabase" }
$env:DATABASE_URL = "jdbc:postgresql://localhost:$postgresPort/$localDatabase"
$env:DATABASE_USERNAME = "service_map"
$env:DATABASE_PASSWORD = $env:POSTGRES_PASSWORD
$env:SERVICE_MAP_CORS_ALLOWED_ORIGINS = "http://localhost:5173"
$env:SERVICE_MAP_SOURCE_STORAGE_DIR = Join-Path $RepositoryRoot "storage/local"
$env:SERVICE_MAP_OPENAPI_STORAGE_DIR = Join-Path $RepositoryRoot "storage/local/openapi"
$env:SERVICE_MAP_LEGACY_DATA_DIR = Join-Path $RepositoryRoot "data"
$env:SERVICE_MAP_MIGRATE_LEGACY_DATA = "true"
$env:SERVICE_MAP_OPENAPI_AUTO_COLLECT = "true"
$env:SESSION_COOKIE_SECURE = "false"

Write-Host "Запускаем PostgreSQL в Docker..." -ForegroundColor Cyan
Push-Location $RepositoryRoot
try {
    & docker compose stop backend frontend
    if ($LASTEXITCODE -ne 0) { throw "Не удалось остановить Docker-версии backend/frontend" }
    & docker compose -f docker-compose.yml -f docker-compose.local-db.yml up --detach postgres
    if ($LASTEXITCODE -ne 0) { throw "Не удалось запустить PostgreSQL" }
} finally {
    Pop-Location
}

$postgresReady = $false
for ($attempt = 1; $attempt -le 30; $attempt++) {
    $previousPreference = $ErrorActionPreference
    $ErrorActionPreference = "Continue"
    try {
        & docker compose -f (Join-Path $RepositoryRoot "docker-compose.yml") -f (Join-Path $RepositoryRoot "docker-compose.local-db.yml") exec -T postgres pg_isready -U service_map -d service_map *> $null
        $readyExitCode = $LASTEXITCODE
    } finally {
        $ErrorActionPreference = $previousPreference
    }
    if ($readyExitCode -eq 0) { $postgresReady = $true; break }
    Start-Sleep -Seconds 2
}
if (-not $postgresReady) { throw "PostgreSQL не стал готов за 60 секунд" }

$previousPreference = $ErrorActionPreference
$ErrorActionPreference = "Continue"
try {
    $databaseExists = (& docker compose -f (Join-Path $RepositoryRoot "docker-compose.yml") -f (Join-Path $RepositoryRoot "docker-compose.local-db.yml") exec -T postgres psql -U service_map -d postgres -tAc "SELECT 1 FROM pg_database WHERE datname='$localDatabase'") -join ""
    $lookupExitCode = $LASTEXITCODE
    if ($lookupExitCode -eq 0 -and $databaseExists.Trim() -ne "1") {
        & docker compose -f (Join-Path $RepositoryRoot "docker-compose.yml") -f (Join-Path $RepositoryRoot "docker-compose.local-db.yml") exec -T postgres createdb -U service_map -O service_map $localDatabase
        $createExitCode = $LASTEXITCODE
    } else {
        $createExitCode = 0
    }
} finally {
    $ErrorActionPreference = $previousPreference
}
if ($lookupExitCode -ne 0 -or $createExitCode -ne 0) { throw "Не удалось подготовить локальную базу $localDatabase" }
Write-Host "Локальная база: $localDatabase" -ForegroundColor Green

$logDirectory = Join-Path $RepositoryRoot "build/local-run"
New-Item -ItemType Directory -Force -Path $logDirectory | Out-Null
$stdoutLog = Join-Path $logDirectory "backend.out.log"
$stderrLog = Join-Path $logDirectory "backend.err.log"

Write-Host "Запускаем backend локально..." -ForegroundColor Cyan
if ($IsWindowsHost) {
    $backendProcess = Start-Process -FilePath "cmd.exe" -ArgumentList @("/d", "/c", "`"$GradleCommand`" :backend:bootRun --no-daemon") -WorkingDirectory $RepositoryRoot -PassThru -WindowStyle Hidden -RedirectStandardOutput $stdoutLog -RedirectStandardError $stderrLog
} else {
    $backendProcess = Start-Process -FilePath $GradleCommand -ArgumentList @(":backend:bootRun", "--no-daemon") -WorkingDirectory $RepositoryRoot -PassThru -RedirectStandardOutput $stdoutLog -RedirectStandardError $stderrLog
}

try {
    try {
        Wait-HttpReady -Url "http://localhost:8080/actuator/health/readiness" -TimeoutSeconds 180
    } catch {
        Write-Host "Последние сообщения backend:" -ForegroundColor Yellow
        Get-Content -Tail 40 -ErrorAction SilentlyContinue $stdoutLog, $stderrLog
        throw
    }
    Write-Host "Backend: http://localhost:8080" -ForegroundColor Green
    Write-Host "Логи backend: $logDirectory" -ForegroundColor DarkGray
    Start-LocalFrontend
} finally {
    if ($backendProcess -and -not $backendProcess.HasExited) {
        if ($IsWindowsHost) {
            & taskkill /PID $backendProcess.Id /T /F *> $null
        } else {
            Stop-Process -Id $backendProcess.Id -Force -ErrorAction SilentlyContinue
        }
    }
    Write-Host "Локальный backend остановлен. PostgreSQL оставлен запущенным." -ForegroundColor DarkGray
    Write-Host "Остановка PostgreSQL: .\scripts\stop.ps1" -ForegroundColor DarkGray
}
