. (Join-Path $PSScriptRoot "run-common.ps1")
Assert-DockerReady

Write-Host "Останавливаем Docker-сервисы без удаления данных..." -ForegroundColor Cyan
Invoke-Compose "down"
Write-Host "Контейнеры остановлены. Именованные volumes сохранены." -ForegroundColor Green
