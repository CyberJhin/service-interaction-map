#!/usr/bin/env bash

set -Eeuo pipefail

SCRIPT_DIR="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd -P)"
REPOSITORY_ROOT="$(cd -- "$SCRIPT_DIR/.." && pwd -P)"
ENV_FILE="$REPOSITORY_ROOT/.env"
ENV_EXAMPLE_FILE="$REPOSITORY_ROOT/.env.example"

info() {
  printf '\n%s\n' "$*"
}

fail() {
  printf 'Ошибка: %s\n' "$*" >&2
  exit 1
}

require_command() {
  local command_name="$1"
  local install_hint="$2"
  command -v "$command_name" >/dev/null 2>&1 || fail "Не найдена команда '$command_name'. $install_hint"
}

ensure_env() {
  if [[ ! -f "$ENV_FILE" ]]; then
    cp "$ENV_EXAMPLE_FILE" "$ENV_FILE"
    info "Создан .env из .env.example"
  fi
}

read_env() {
  local name="$1"
  local default_value="${2-}"
  local line value

  line="$(grep -m 1 -E "^[[:space:]]*${name}=" "$ENV_FILE" || true)"
  if [[ -z "$line" ]]; then
    printf '%s' "$default_value"
    return
  fi

  value="${line#*=}"
  value="${value%$'\r'}"
  value="${value#\"}"
  value="${value%\"}"
  value="${value#\'}"
  value="${value%\'}"
  printf '%s' "$value"
}

assert_docker_ready() {
  require_command docker "Установите и запустите Docker Desktop или Docker Engine."
  docker info >/dev/null 2>&1 || fail "Docker Engine недоступен. Запустите Docker Desktop."
  docker compose version >/dev/null 2>&1 || fail "Docker Compose v2 недоступен."
}

compose() {
  (cd "$REPOSITORY_ROOT" && docker compose "$@")
}

wait_http() {
  local url="$1"
  local timeout_seconds="${2:-120}"
  local deadline=$((SECONDS + timeout_seconds))

  require_command curl "Установите curl для проверки готовности сервисов."
  while (( SECONDS < deadline )); do
    if curl --noproxy '*' --fail --silent --show-error --max-time 3 "$url" >/dev/null 2>&1; then
      return 0
    fi
    sleep 2
  done
  printf 'Ошибка: сервис не стал доступен за %s секунд: %s\n' "$timeout_seconds" "$url" >&2
  return 1
}

install_frontend_dependencies() {
  require_command npm "Установите Node.js 24+ и npm."
  if [[ ! -d "$REPOSITORY_ROOT/frontend/node_modules" ]]; then
    info "Устанавливаем frontend-зависимости..."
    (cd "$REPOSITORY_ROOT/frontend" && npm ci)
  fi
}

start_local_frontend() {
  install_frontend_dependencies
  info "Frontend: http://127.0.0.1:5173"
  printf '%s\n' "Для остановки нажмите Ctrl+C."
  (cd "$REPOSITORY_ROOT/frontend" && npm run dev -- --host 127.0.0.1)
}

is_windows_bash() {
  case "$(uname -s)" in
    MINGW*|MSYS*|CYGWIN*) return 0 ;;
    *) return 1 ;;
  esac
}

native_path() {
  local path="$1"
  if is_windows_bash && command -v cygpath >/dev/null 2>&1; then
    cygpath -w "$path"
  else
    printf '%s' "$path"
  fi
}
