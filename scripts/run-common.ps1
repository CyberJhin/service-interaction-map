$ErrorActionPreference = "Stop"
$RepositoryRoot = (Resolve-Path (Join-Path $PSScriptRoot "..")).Path
$IsWindowsHost = $env:OS -eq "Windows_NT"
$NpmCommand = if ($IsWindowsHost) { "npm.cmd" } else { "npm" }
$GradleCommand = if ($IsWindowsHost) { Join-Path $RepositoryRoot "gradlew.bat" } else { Join-Path $RepositoryRoot "gradlew" }

function Assert-Command {
    param([Parameter(Mandatory)][string]$Name, [Parameter(Mandatory)][string]$InstallHint)
    if (-not (Get-Command $Name -ErrorAction SilentlyContinue)) {
        throw "Не найдена команда '$Name'. $InstallHint"
    }
}

function Initialize-ProjectEnvironment {
    $examplePath = Join-Path $RepositoryRoot ".env.example"
    $envPath = Join-Path $RepositoryRoot ".env"
    if (-not (Test-Path -LiteralPath $envPath)) {
        Copy-Item -LiteralPath $examplePath -Destination $envPath
        Write-Host "Создан .env из .env.example" -ForegroundColor Cyan
    }

    Get-Content -LiteralPath $envPath | ForEach-Object {
        $line = $_.Trim()
        if (-not $line -or $line.StartsWith("#") -or -not $line.Contains("=")) { return }
        $name, $value = $line.Split("=", 2)
        $name = $name.Trim()
        $value = $value.Trim().Trim('"').Trim("'")
        if ($name -and -not [Environment]::GetEnvironmentVariable($name, "Process")) {
            [Environment]::SetEnvironmentVariable($name, $value, "Process")
        }
    }
}

function Assert-DockerReady {
    Assert-Command -Name "docker" -InstallHint "Установите и запустите Docker Desktop или Docker Engine."
    $previousPreference = $ErrorActionPreference
    $ErrorActionPreference = "Continue"
    try {
        & docker info *> $null
        $dockerExitCode = $LASTEXITCODE
        & docker compose version *> $null
        $composeExitCode = $LASTEXITCODE
    } finally {
        $ErrorActionPreference = $previousPreference
    }
    if ($dockerExitCode -ne 0) {
        throw "Docker Engine недоступен. Запустите Docker Desktop и убедитесь, что включены Linux containers."
    }
    if ($composeExitCode -ne 0) {
        throw "Docker Compose v2 недоступен. Проверьте команду 'docker compose version'."
    }
}

function Invoke-Compose {
    param([Parameter(ValueFromRemainingArguments)][string[]]$ComposeArguments)
    Push-Location $RepositoryRoot
    try {
        & docker compose @ComposeArguments
        if ($LASTEXITCODE -ne 0) { throw "docker compose завершился с кодом $LASTEXITCODE" }
    } finally {
        Pop-Location
    }
}

function Install-FrontendDependencies {
    Assert-Command -Name $NpmCommand -InstallHint "Установите Node.js 24+ и npm."
    $nodeModules = Join-Path $RepositoryRoot "frontend/node_modules"
    if (-not (Test-Path -LiteralPath $nodeModules)) {
        Write-Host "Устанавливаем frontend-зависимости..." -ForegroundColor Cyan
        Push-Location (Join-Path $RepositoryRoot "frontend")
        try {
            & $NpmCommand ci
            if ($LASTEXITCODE -ne 0) { throw "npm ci завершился с кодом $LASTEXITCODE" }
        } finally {
            Pop-Location
        }
    }
}

function Wait-HttpReady {
    param([Parameter(Mandatory)][string]$Url, [int]$TimeoutSeconds = 120)
    $deadline = (Get-Date).AddSeconds($TimeoutSeconds)
    do {
        try {
            $response = Invoke-WebRequest -Uri $Url -UseBasicParsing -TimeoutSec 3
            if ($response.StatusCode -ge 200 -and $response.StatusCode -lt 500) { return }
        } catch {
            Start-Sleep -Seconds 2
        }
    } while ((Get-Date) -lt $deadline)
    throw "Сервис не стал доступен за $TimeoutSeconds секунд: $Url"
}

function Start-LocalFrontend {
    Install-FrontendDependencies
    Push-Location (Join-Path $RepositoryRoot "frontend")
    try {
        Write-Host "Frontend: http://localhost:5173" -ForegroundColor Green
        Write-Host "Для остановки нажмите Ctrl+C." -ForegroundColor DarkGray
        & $NpmCommand run dev
        if ($LASTEXITCODE -ne 0) { throw "Frontend завершился с кодом $LASTEXITCODE" }
    } finally {
        Pop-Location
    }
}
