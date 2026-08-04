#!/usr/bin/env bash

set -Eeuo pipefail
. "$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd -P)/run-common.sh"

assert_docker_ready
info "Останавливаем Docker-сервисы без удаления данных..."
compose down
info "Контейнеры остановлены. Именованные volumes сохранены."
