#!/usr/bin/env bash

set -Eeuo pipefail
. "$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd -P)/run-common.sh"

ensure_env
assert_docker_ready
require_command java "Установите JDK 21 и добавьте java в PATH."
install_frontend_dependencies

java_version_output="$(java --version)"
java_version="${java_version_output%%$'\n'*}"
if [[ "$java_version" != 21.* && "$java_version" != *" 21."* && "$java_version" != *'version "21.'* ]]; then
  printf 'Предупреждение: ожидается JDK 21. Обнаружено: %s\n' "$java_version" >&2
fi

postgres_port="$(read_env POSTGRES_PORT 5432)"
local_database="$(read_env POSTGRES_LOCAL_DATABASE service_map_local)"
postgres_password="$(read_env POSTGRES_PASSWORD service_map)"
[[ "$local_database" =~ ^[a-zA-Z_][a-zA-Z0-9_]*$ ]] || fail "Некорректное имя POSTGRES_LOCAL_DATABASE: $local_database"

export SPRING_PROFILES_ACTIVE="prod"
export DATABASE_URL="jdbc:postgresql://localhost:${postgres_port}/${local_database}"
export DATABASE_USERNAME="service_map"
export DATABASE_PASSWORD="$postgres_password"
export SERVICE_MAP_CORS_ALLOWED_ORIGINS="http://localhost:5173,http://127.0.0.1:5173"
export SERVICE_MAP_SOURCE_STORAGE_DIR="$(native_path "$REPOSITORY_ROOT/storage/local")"
export SERVICE_MAP_OPENAPI_STORAGE_DIR="$(native_path "$REPOSITORY_ROOT/storage/local/openapi")"
export SERVICE_MAP_LEGACY_DATA_DIR="$(native_path "$REPOSITORY_ROOT/data")"
export SERVICE_MAP_MIGRATE_LEGACY_DATA="true"
export SERVICE_MAP_OPENAPI_AUTO_COLLECT="true"
export SESSION_COOKIE_SECURE="false"

info "Запускаем PostgreSQL в Docker..."
compose stop backend frontend
compose -f docker-compose.yml -f docker-compose.local-db.yml up --detach postgres

postgres_ready=false
for _ in {1..30}; do
  if compose -f docker-compose.yml -f docker-compose.local-db.yml exec -T postgres \
      pg_isready -U service_map -d service_map >/dev/null 2>&1; then
    postgres_ready=true
    break
  fi
  sleep 2
done
[[ "$postgres_ready" == "true" ]] || fail "PostgreSQL не стал готов за 60 секунд"

database_exists="$(compose -f docker-compose.yml -f docker-compose.local-db.yml exec -T postgres \
  psql -U service_map -d postgres -tAc "SELECT 1 FROM pg_database WHERE datname='${local_database}'")"
database_exists="${database_exists//$'\r'/}"
database_exists="${database_exists//$'\n'/}"
if [[ "$database_exists" != "1" ]]; then
  compose -f docker-compose.yml -f docker-compose.local-db.yml exec -T postgres \
    createdb -U service_map -O service_map "$local_database"
fi
info "Локальная база: $local_database"

log_directory="$REPOSITORY_ROOT/build/local-run"
mkdir -p "$log_directory"
stdout_log="$log_directory/backend.out.log"
stderr_log="$log_directory/backend.err.log"
build_stdout_log="$log_directory/backend-build.out.log"
build_stderr_log="$log_directory/backend-build.err.log"

if is_windows_bash; then
  gradle_command="$REPOSITORY_ROOT/gradlew.bat"
else
  gradle_command="$REPOSITORY_ROOT/gradlew"
fi

backend_pid=""
cleanup_backend() {
  local exit_code=$?
  trap - EXIT INT TERM
  if is_windows_bash; then
    local native_pids native_pid
    native_pids="$(powershell.exe -NoProfile -Command '$target = $env:SERVICE_MAP_LOCAL_BACKEND_JAR; Get-CimInstance Win32_Process -Filter "Name = ''java.exe''" | Where-Object { $_.CommandLine -and $_.CommandLine.Contains($target) } | ForEach-Object { $_.ProcessId }' 2>/dev/null | tr -d '\r' || true)"
    while IFS= read -r native_pid; do
      if [[ "$native_pid" =~ ^[0-9]+$ ]]; then
        MSYS_NO_PATHCONV=1 taskkill.exe /PID "$native_pid" /T /F >/dev/null 2>&1 || true
      fi
    done <<< "$native_pids"
    if [[ -n "$backend_pid" ]]; then
      kill "$backend_pid" >/dev/null 2>&1 || true
    fi
  elif [[ -n "$backend_pid" ]] && kill -0 "$backend_pid" >/dev/null 2>&1; then
      kill "$backend_pid" >/dev/null 2>&1 || true
      wait "$backend_pid" 2>/dev/null || true
  fi
  printf '\n%s\n' "Локальный backend остановлен. PostgreSQL оставлен запущенным."
  printf '%s\n' "Остановка PostgreSQL: ./scripts/stop.sh"
  exit "$exit_code"
}
trap cleanup_backend EXIT
trap 'exit 130' INT TERM

info "Запускаем backend локально..."
if ! "$gradle_command" :backend:bootJar --no-daemon >"$build_stdout_log" 2>"$build_stderr_log"; then
  printf '%s\n' "Не удалось собрать backend. Последние сообщения:"
  tail -n 40 "$build_stdout_log" "$build_stderr_log" 2>/dev/null || true
  exit 1
fi

backend_jar="$(native_path "$REPOSITORY_ROOT/backend/build/libs/app.jar")"
export SERVICE_MAP_LOCAL_BACKEND_JAR="$backend_jar"
java -jar "$backend_jar" >"$stdout_log" 2>"$stderr_log" &
backend_pid=$!

if ! wait_http "http://localhost:8080/actuator/health/readiness" 180; then
  printf '%s\n' "Последние сообщения backend:"
  tail -n 40 "$stdout_log" "$stderr_log" 2>/dev/null || true
  exit 1
fi

info "Backend: http://localhost:8080"
printf '%s\n' "Логи backend: $(native_path "$log_directory")"
start_local_frontend
