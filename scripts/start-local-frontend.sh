#!/usr/bin/env bash

set -Eeuo pipefail
. "$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd -P)/run-common.sh"

ensure_env
assert_docker_ready
install_frontend_dependencies

export SERVICE_MAP_CORS_ALLOWED_ORIGINS="http://localhost:5173,http://127.0.0.1:5173"

info "Запускаем PostgreSQL и backend в Docker..."
compose stop frontend
compose up --detach --build postgres backend
wait_http "http://localhost:8080/actuator/health/readiness"

info "Backend готов. Запускаем frontend локально..."
printf '%s\n' "Docker-сервисы останутся запущенными после Ctrl+C."
printf '%s\n' "Остановка инфраструктуры: ./scripts/stop.sh"
start_local_frontend
