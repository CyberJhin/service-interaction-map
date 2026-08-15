# Service Interaction Map

Веб-приложение для анализа конфигураций микросервисов и построения интерактивной
карты их взаимодействий. Сервис принимает ZIP-архив с YAML-конфигурациями,
определяет REST-, Kafka- и RabbitMQ-связи, показывает диагностику и позволяет
исследовать граф зависимостей без ручного разбора каждого файла.

![Карта зависимостей двух крупных сервисов](fixtures/dual-large-radial-hubs-preview.png)

## Возможности

- загрузка каталога микросервисов одним ZIP-архивом;
- извлечение REST-интеграций и Spring Cloud Stream bindings из YAML;
- определение Kafka, RabbitMQ и messaging-связей, включая внешние системы;
- радиальное и послойное отображение графа;
- фильтрация по протоколам, направлению и глубине BFS;
- поиск, скрытие сервисов и последовательное раскрытие соседей;
- диагностика неоднозначных, незаполненных и неразрешённых зависимостей;
- версии каталога и сравнение изменений между загруженными архивами;
- Integration Change Review с точными изменениями полей, provenance, parser coverage и focused graph;
- offline OpenAPI snapshots и полный diff операций, параметров, тел, ответов, headers и схем;
- ручная оценка покрытия `UNASSESSED` / `MANUAL` / `AUTOMATED` / `NOT_APPLICABLE` с историей;
- сохранённые карты с личным и общим доступом;
- роли `OWNER`, `EDITOR`, `VIEWER`, история изменений и аудит;
- локальные пользователи и администрирование прав;
- централизованный сбор OpenAPI/Swagger и отображение DTO для REST-связей;
- экспорт карты в PNG, SVG и нормализованный JSON;
- резервное копирование PostgreSQL и файлового хранилища.

## Технологии

| Компонент | Технологии |
|---|---|
| Backend | Kotlin, Java 21, Spring Boot 3, Spring Security, JDBC, Flyway |
| Frontend | React 19, TypeScript, Vite, React Flow, ELK.js |
| Хранилище | PostgreSQL 16 и постоянный файловый Docker volume |
| Тестирование | JUnit 5, Testcontainers, Vitest, Testing Library, Playwright |
| Запуск | Docker Compose или локальный режим разработки |

## Варианты запуска

Проект содержит готовые Bash-сценарии для трёх вариантов. Они проверяют
зависимости, автоматически создают `.env` из `.env.example`, устанавливают
необходимые переменные окружения и запускают выбранные компоненты.

| Вариант | PostgreSQL | Backend | Frontend | Что установить |
|---|---|---|---|---|
| Всё в Docker | Docker | Docker | Docker | Docker Compose |
| Frontend локально | Docker | Docker | Локально | Docker Compose, Node.js 24+ |
| Frontend и backend локально | Docker | Локально | Локально | Docker Compose, JDK 21, Node.js 24+ |

Для всех вариантов нужны Git и Bash. На Linux и macOS Bash обычно уже доступен.
На Windows используйте **Git Bash**, который устанавливается вместе с
[Git for Windows](https://gitforwindows.org/), либо WSL. Docker Desktop на
Windows должен работать в режиме **Linux containers**.

Рекомендуется не менее 4 ГБ доступной оперативной памяти на время первой сборки
и около 3 ГБ свободного места.

### 1. Клонирование проекта

```shell
git clone <URL-вашего-репозитория>
cd service-graph
```

### 2. Настройка окружения

Этот шаг необязателен: любой стартовый скрипт сам создаст `.env`, если файла
ещё нет. Чтобы заранее изменить пароль или порты, скопируйте пример вручную:

```shell
cp .env.example .env
```

Значение из примера предназначено только для локального ознакомления. Compose
не содержит резервного пароля: `POSTGRES_PASSWORD` должен присутствовать в
`.env`. Перед развёртыванием в общей сети задайте длинный случайный пароль и
оставьте `SESSION_COOKIE_SECURE=true` при работе через HTTPS.

## Integration Change Review

На вкладке «Версии каталога» можно выбрать любые два снимка. Review показывает
добавленные, удалённые и изменённые интеграции, exact before/after для каждого
поля, файл и YAML path, extractor, confidence и диагностику. Для каждого
`config.*` виден статус `PROCESSED/IGNORED/MALFORMED/UNSUPPORTED` и причина.
Неоднозначные и unresolved элементы не скрываются. Результат формируется
backend-ом и экспортируется в Markdown, безопасный HTML или JSON. Удалённая
связь открывается на карте исходной версии, добавленная/изменённая — целевой.

OpenAPI для закрытого контура можно приложить вручную к сервису конкретной
версии (`.json`, `.yaml`, `.yml`). Документ проверяется как OpenAPI 3.x либо
Swagger 2.0, ограничивается по размеру и хранится gzip-снимком. Для contract diff
Swagger 2.0 безопасно нормализуется в памяти в OpenAPI 3, но исходный снимок не
изменяется. Семантический результат `BREAKING/COMPATIBLE/UNKNOWN` строится только
через openapi-diff и сопровождается evidence из исходного документа, включая
effective path/operation parameters. Повреждённый или неполный снимок даёт
частичный `UNKNOWN`, а не 500 и не скрывает diff остальных сервисов.

Локальные parameter `$ref` поддерживаются для OpenAPI 3 и Swagger 2, включая
override operation над path item; evidence ведёт к реальному target parameter.
Remote и неразрешимые refs не загружаются и отображаются как `UNKNOWN`. Сложные
schema refs/composition покрыты fixture-матрицей, однако OpenAPI 3.1 и иные
конструкции вне возможностей текущего openapi-diff могут требовать ручного
review. Это средство анализа изменений, а не универсальный API-governance proof.

Перед экспортом Markdown, HTML и JSON значения OpenAPI проходят отдельное
маскирование: sensitive keys, examples/defaults, Bearer/Basic/JWT и PEM private
keys не попадают в отчёт. Remote-сбор остаётся отдельной явно запускаемой
возможностью.

Демонстрационные входные данные находятся в
[`fixtures/integration-change-review`](fixtures/integration-change-review).
Ограничения и модель доверия описаны в
[`docs/INTEGRATION_CHANGE_REVIEW.md`](docs/INTEGRATION_CHANGE_REVIEW.md).

### Вариант 1 — всё в Docker

Требуются только Docker Engine/Docker Desktop и Docker Compose v2:

```shell
./scripts/start-all-docker.sh
```

Скрипт собирает и запускает PostgreSQL, backend и frontend. После запуска:

- интерфейс: <http://localhost:8088>;
- Swagger UI: <http://localhost:8080/swagger-ui.html>;
- OpenAPI backend: <http://localhost:8080/api-docs>;
- проверка готовности: <http://localhost:8080/actuator/health/readiness>.

Повторный запуск без пересборки образов:

```shell
./scripts/start-all-docker.sh --no-build
```

### Вариант 2 — frontend локально, backend и БД в Docker

Требуются Docker Compose и Node.js 24+:

```shell
./scripts/start-local-frontend.sh
```

Скрипт запускает PostgreSQL и backend в Docker, при необходимости выполняет
`npm ci`, затем запускает Vite в текущем терминале.

- интерфейс: <http://127.0.0.1:5173>;
- backend: <http://localhost:8080>;
- остановка frontend: `Ctrl+C`;
- Docker-контейнеры после `Ctrl+C` остаются запущенными.

### Вариант 3 — frontend и backend локально, БД в Docker

Требуются Docker Compose, JDK 21 и Node.js 24+:

```shell
./scripts/start-local-app.sh
```

Скрипт:

1. публикует PostgreSQL на `localhost:5432`;
2. создаёт отдельную development-базу `service_map_local`;
3. останавливает Docker-версии backend/frontend, если они были запущены;
4. устанавливает production-переменные backend;
5. запускает Spring Boot через Gradle;
6. ожидает готовность backend и запускает Vite.

Вручную устанавливать `$env:SPRING_PROFILES_ACTIVE`, `DATABASE_URL` и остальные
переменные не требуется.

- интерфейс: <http://127.0.0.1:5173>;
- backend: <http://localhost:8080>;
- логи локального backend: `build/local-run/`;
- локальные ZIP/OpenAPI-файлы: `storage/local/`;
- при `Ctrl+C` локальные frontend и backend останавливаются, PostgreSQL остаётся
  запущенным.

Отдельная БД и директория хранения не смешивают файловые ссылки локального
backend с файлами из Docker volume. Поэтому данные третьего варианта отделены
от каталогов, созданных полностью Docker-версией.

### Остановка Docker-компонентов

Для любого варианта:

```shell
./scripts/stop.sh
```

Скрипт вызывает `docker compose down`, но не удаляет данные. Не используйте
`docker compose down --volumes`, если не хотите безвозвратно удалить базу и
файловое хранилище.

После клонирования Git обычно сохраняет признак исполняемого файла. Если
Linux/macOS сообщает `Permission denied`, выполните один раз:

```shell
chmod +x scripts/*.sh
```

На Windows запускайте команды в терминале Git Bash. Из PowerShell или CMD их
также можно вызвать через Bash, если `bash` доступен в `PATH`:

```powershell
bash ./scripts/start-all-docker.sh
```

При первом открытии интерфейса приложение перенаправит на `/setup`. Создайте
первого локального администратора — стандартного логина и пароля в проекте нет.
После настройки новые аккаунты создаются администратором на странице
**Пользователи**.

## Первый тестовый каталог

После входа создайте каталог и загрузите файл:

```text
fixtures/demo-catalog.zip
```

В нём есть небольшой понятный пример с REST и RabbitMQ. Для проверки большого
графа с разными протоколами, встречными и межкластерными связями используйте:

```text
fixtures/rich-cross-cluster-demo.zip
```

После загрузки выберите ключевой сервис и откройте вкладку **Карта**.

## Обновление запущенной версии

После получения новых изменений из Git:

```shell
git pull
docker compose up --detach --build
```

Flyway автоматически применит новые миграции PostgreSQL. Именованные volumes
сохранят каталоги, пользователей, карты и загруженные исходники.

## Хранение данных

Docker Compose создаёт два постоянных volume:

- `service-map-postgres-data` — пользователи, каталоги, версии, нормализованный
  граф, сохранённые карты, права и история;
- `service-map-file-storage` — исходные ZIP/YAML и сжатые OpenAPI-документы.

Текущие данные не хранятся внутри пересобираемых контейнеров и не пропадают при
обычном перезапуске или `docker compose down`.

## Резервное копирование

Существующие служебные сценарии резервного копирования пока требуют
PowerShell; это не влияет на запуск приложения через Bash.

Создать согласованную резервную копию базы данных и файлов:

```powershell
powershell -File scripts/backup.ps1
```

Восстановить копию во время остановки пользовательской работы:

```powershell
powershell -File scripts/restore.ps1 `
  -BackupDirectory ./backups/service-map-YYYYMMDD-HHMMSS
```

Скрипты сохраняют контрольные суммы и проверяют целостность файлов перед
восстановлением.

## Настройка OpenAPI

Администратор настраивает адреса в разделе
**Администрирование → Источники OpenAPI**. Можно добавить несколько URL-шаблонов
и определить их fallback-порядок. Каждый шаблон должен содержать маркер
`{serviceId}`.

Пример:

```text
https://api.dev.company.local/{serviceId}/v3/api-docs
```

Важные условия:

1. backend-контейнер должен иметь сетевой и DNS-доступ к целевому адресу;
2. host или маска домена должны находиться в allowlist профиля;
3. сертификат внутреннего центра сертификации должен быть доверенным Java
   truststore внутри backend-образа;
4. сбор запускается после создания новой версии каталога и не блокирует работу
   самой карты.

Результаты и ошибки запросов отображаются в разделе **Журнал сборов**.

## Переменные окружения

Основные настройки находятся в `.env`:

| Переменная | Назначение | Значение по умолчанию |
|---|---|---|
| `POSTGRES_PASSWORD` | Пароль пользователя PostgreSQL | `service_map` |
| `POSTGRES_PORT` | Порт PostgreSQL для локального backend | `5432` |
| `POSTGRES_LOCAL_DATABASE` | Отдельная БД локального backend | `service_map_local` |
| `SERVICE_MAP_CORS_ALLOWED_ORIGINS` | Разрешённый origin интерфейса | `http://localhost:8088` |
| `SESSION_COOKIE_SECURE` | Передача session cookie только по HTTPS | `false` |

Для HTTPS-развёртывания установите `SESSION_COOKIE_SECURE=true` и укажите
фактический HTTPS-origin в `SERVICE_MAP_CORS_ALLOWED_ORIGINS`.

## Ручной запуск для разработки

### Требования

- JDK 21;
- Node.js 24+ и npm;
- Docker требуется для PostgreSQL или интеграционных тестов с Testcontainers.

### Backend

Windows:

```powershell
.\gradlew.bat :backend:bootRun
```

Linux/macOS:

```shell
./gradlew :backend:bootRun
```

Эта команда без переменных запускает упрощённый локальный профиль: backend
работает на <http://localhost:8080>, использует файловое хранилище и отключённую
авторизацию. Для полного режима с PostgreSQL и пользователями используйте
`scripts/start-local-app.sh`.

### Frontend

В отдельном терминале:

```powershell
cd frontend
npm.cmd ci
npm.cmd run dev
```

Linux/macOS:

```shell
cd frontend
npm ci
npm run dev
```

Интерфейс разработки откроется на <http://127.0.0.1:5173>. Vite проксирует
`/api` и `/actuator` на backend по адресу `http://localhost:8080`.

## Проверка проекта

Backend (Linux/macOS/Git Bash):

```shell
./gradlew :backend:test
```

Frontend:

```shell
cd frontend
npm test
npm run lint
npm run build
```

End-to-end тесты:

```shell
cd frontend
npm run e2e
```

В обычном PowerShell используйте `gradlew.bat` и `npm.cmd`, если политика
Windows запрещает запуск shim-файлов `*.ps1`.

## Структура репозитория

```text
backend/                         Kotlin/Spring Boot backend
frontend/                        React/TypeScript frontend
fixtures/                        тестовые ZIP-каталоги и генераторы
scripts/                         запуск, backup/restore и служебные сценарии
docker-compose.local-db.yml      проброс PostgreSQL для локального backend
docs/ADR/                        архитектурные решения
service-interaction-map-spec/    исходная спецификация продукта
docker-compose.yml               production-подобный локальный стенд
```

## Документация

- [Статус реализации](docs/IMPLEMENTATION_STATUS.md)
- [Integration Change Review](docs/INTEGRATION_CHANGE_REVIEW.md)
- [Архитектурные решения](docs/ADR)
- [Спецификация сервиса](service-interaction-map-spec/SPEC.md)

## Частые проблемы

### Docker не запущен

Ошибка подключения к `dockerDesktopLinuxEngine` означает, что Docker Desktop
не запущен либо не переключён на Linux containers.

### `host ... is outside the allowlist`

Добавьте фактический host или подходящую доменную маску в allowlist на странице
источников OpenAPI. Это защита backend от запросов к произвольным адресам.

### `PKIX path building failed`

Java внутри backend-контейнера не доверяет сертификату целевого HTTPS-сервиса.
Добавьте корневой или промежуточный сертификат вашей организации в truststore
собираемого backend-образа. Сертификат сайта должен совпадать с DNS-именем в URL.

### Порт уже занят

Остановите приложение, использующее `8088` или `8080`, либо измените проброс
портов в `docker-compose.yml`.
