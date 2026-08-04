#!/usr/bin/env bash

set -Eeuo pipefail
. "$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd -P)/run-common.sh"

ensure_env
assert_docker_ready

compose_arguments=(up --detach)
if [[ "${1-}" != "--no-build" ]]; then
  compose_arguments+=(--build)
fi

info "Запускаем PostgreSQL, backend и frontend в Docker..."
compose "${compose_arguments[@]}"
compose ps

info "Приложение: http://localhost:8088"
printf '%s\n' "Backend health: http://localhost:8080/actuator/health/readiness"
printf '%s\n' "Остановка: ./scripts/stop.sh"
