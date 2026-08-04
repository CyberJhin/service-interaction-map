. (Join-Path $PSScriptRoot "run-common.ps1")
Initialize-ProjectEnvironment
Assert-DockerReady

$env:SERVICE_MAP_CORS_ALLOWED_ORIGINS = "http://localhost:5173"

Write-Host "Запускаем PostgreSQL и backend в Docker..." -ForegroundColor Cyan
Invoke-Compose "stop" "frontend"
Invoke-Compose "up" "--detach" "--build" "postgres" "backend"
Wait-HttpReady -Url "http://localhost:8080/actuator/health/readiness"

Write-Host "Backend готов. Запускаем frontend локально..." -ForegroundColor Cyan
Write-Host "Docker-сервисы останутся запущенными после Ctrl+C." -ForegroundColor DarkGray
Write-Host "Остановка инфраструктуры: .\scripts\stop.ps1" -ForegroundColor DarkGray
Start-LocalFrontend
