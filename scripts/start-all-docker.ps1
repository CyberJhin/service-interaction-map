param([switch]$NoBuild)

. (Join-Path $PSScriptRoot "run-common.ps1")
Initialize-ProjectEnvironment
Assert-DockerReady

$arguments = @("up", "--detach")
if (-not $NoBuild) { $arguments += "--build" }

Write-Host "Запускаем PostgreSQL, backend и frontend в Docker..." -ForegroundColor Cyan
Invoke-Compose @arguments
Invoke-Compose "ps"

Write-Host "Приложение: http://localhost:8088" -ForegroundColor Green
Write-Host "Backend health: http://localhost:8080/actuator/health/readiness" -ForegroundColor Green
Write-Host "Остановка: .\scripts\stop.ps1" -ForegroundColor DarkGray
