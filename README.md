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

## Быстрый запуск через Docker

Это основной и самый простой способ запуска.

### Требования

- Git;
- Docker Engine 24+ или Docker Desktop;
- Docker Compose v2 (`docker compose version`);
- не менее 4 ГБ доступной оперативной памяти на время сборки;
- около 3 ГБ свободного места для образов, базы данных и загружаемых архивов.

На Windows Docker Desktop должен работать в режиме **Linux containers**.

### 1. Клонирование

```shell
git clone <URL-вашего-репозитория>
cd service-graph
```

### 2. Настройка окружения

Скопируйте пример настроек:

```powershell
Copy-Item .env.example .env
```

Linux/macOS:

```shell
cp .env.example .env
```

Для локального ознакомления значения можно оставить без изменений. Перед
развёртыванием в общей сети обязательно задайте длинный случайный
`POSTGRES_PASSWORD`.

### 3. Сборка и запуск

```shell
docker compose up --detach --build
```

После запуска доступны:

- интерфейс: <http://localhost:8088>;
- Swagger UI: <http://localhost:8080/swagger-ui.html>;
- OpenAPI backend: <http://localhost:8080/api-docs>;
- проверка готовности: <http://localhost:8080/actuator/health/readiness>.

Проверить состояние контейнеров:

```shell
docker compose ps
```

При первом открытии приложение перенаправит на `/setup`. Создайте первого
локального администратора — стандартного логина и пароля в проекте нет. После
первичной настройки новые аккаунты создаются администратором на странице
**Пользователи**.

### Остановка

```shell
docker compose down
```

Команда сохраняет базу данных и загруженные файлы. Не добавляйте `--volumes`,
если не хотите безвозвратно удалить данные приложения.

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
| `SERVICE_MAP_CORS_ALLOWED_ORIGINS` | Разрешённый origin интерфейса | `http://localhost:8088` |
| `SESSION_COOKIE_SECURE` | Передача session cookie только по HTTPS | `false` |

Для HTTPS-развёртывания установите `SESSION_COOKIE_SECURE=true` и укажите
фактический HTTPS-origin в `SERVICE_MAP_CORS_ALLOWED_ORIGINS`.

## Локальная разработка

### Требования

- JDK 21;
- Node.js 24+ и npm;
- запущенный Docker — только для интеграционных тестов с Testcontainers.

### Backend

Windows:

```powershell
.\gradlew.bat :backend:bootRun
```

Linux/macOS:

```shell
./gradlew :backend:bootRun
```

В локальном профиле backend работает на <http://localhost:8080>, использует
файловое хранилище и отключённую авторизацию. PostgreSQL требуется для
production-профиля и Docker Compose.

### Frontend

В отдельном терминале:

```powershell
cd frontend
npm.cmd install
npm.cmd run dev
```

Linux/macOS:

```shell
cd frontend
npm install
npm run dev
```

Интерфейс разработки откроется на <http://localhost:5173>. Vite проксирует
`/api` и `/actuator` на backend по адресу `http://localhost:8080`.

## Проверка проекта

Backend:

```powershell
.\gradlew.bat :backend:test
```

Frontend:

```powershell
cd frontend
npm.cmd test
npm.cmd run lint
npm.cmd run build
```

End-to-end тесты:

```powershell
cd frontend
npm.cmd run e2e
```

## Структура репозитория

```text
backend/                         Kotlin/Spring Boot backend
frontend/                        React/TypeScript frontend
fixtures/                        тестовые ZIP-каталоги и генераторы
scripts/                         backup/restore и служебные сценарии
docs/ADR/                        архитектурные решения
service-interaction-map-spec/    исходная спецификация продукта
docker-compose.yml               production-подобный локальный стенд
```

## Документация

- [Статус реализации](docs/IMPLEMENTATION_STATUS.md)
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
