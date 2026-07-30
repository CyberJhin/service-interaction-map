# Техническое задание

## Service Interaction Map

**Генератор высокоуровневой карты взаимодействия микросервисов на основе YAML-конфигураций**

Версия ТЗ: **1.0**  
Целевая версия продукта: **MVP 1.0**  
Целевая аудитория документа: **Codex / разработчики backend и frontend / QA / архитектор решения**

---

## 1. Назначение документа

Настоящее техническое задание фиксирует функциональные, архитектурные, визуальные и нефункциональные требования к приложению **Service Interaction Map**.

Приложение должно:

1. принимать каталог или ZIP-архив с директориями микросервисов;
2. находить в каждой директории файл `config.yaml` или `config.yml`;
3. извлекать из YAML сведения о синхронных и асинхронных интеграциях;
4. сопоставлять логические интеграции с реальными сервисами каталога;
5. строить единый ориентированный граф связей между сервисами;
6. позволять выбрать ключевой сервис и глубину обхода;
7. отображать красивую, читаемую и интерактивную карту зависимостей;
8. показывать тип связи между сервисами, но не перегружать основную карту endpoint, topic, queue, routing key и прочими деталями;
9. раскрывать технические детали связи только по запросу пользователя;
10. показывать предупреждения о неоднозначных и неразрешённых связях;
11. экспортировать карту и нормализованный граф.

Продукт не должен анализировать исходный код сервисов, runtime-трафик, логи, трассировки и Kubernetes. Источником истины в MVP являются предоставленные YAML-файлы и ручные правила сопоставления имён.

---

## 2. Краткое описание продукта

Пользователь загружает структуру:

```text
services-config/
├── application-service/
│   └── config.yaml
├── document-service/
│   └── config.yaml
├── ecm-adapter/
│   └── config.yaml
├── dose-adapter/
│   └── config.yaml
└── notification-service/
    └── config.yaml
```

Backend выполняет следующие действия:

1. находит все сервисные директории;
2. определяет имя каждого сервиса;
3. разбирает YAML без подстановки переменных окружения;
4. находит REST-интеграции по блокам вида `integration.*.base-url`;
5. находит Spring Cloud Stream bindings по `spring.cloud.stream.bindings.*`;
6. определяет producer/consumer и тип брокера;
7. сопоставляет producer и consumer по одинаковому `destination`;
8. формирует связи вида `service A -> service B`;
9. агрегирует несколько технических взаимодействий в одну визуальную связь;
10. возвращает frontend готовый граф.

На основной диаграмме показываются только сервисы и укрупнённые типы связей:

- REST;
- Kafka;
- RabbitMQ;
- gRPC — расширение;
- DB — расширение;
- Unknown — если тип не определён.

Очереди, топики, endpoint и имена bindings являются атрибутами связи и показываются в боковой панели при выборе линии.

---

## 3. Визуальная концепция

### 3.1. Главный референс интерфейса

![Основной визуальный референс](assets/ui-main-reference.png)

Изображение является концептуальным референсом, а не пиксель-в-пиксель макетом. При реализации необходимо сохранить следующие принципы:

- светлый нейтральный фон;
- центральная область карты занимает большую часть экрана;
- выбранный сервис визуально доминирует;
- сервисы отображаются карточками, а не кружками с мелким текстом;
- уровни зависимости визуально различимы;
- типы связей различаются цветом и подписью;
- правая панель показывает детали выбранной связи или сервиса;
- фильтры находятся над картой;
- элементы не должны выглядеть как консольный или Mermaid-вывод;
- при большом числе элементов интерфейс должен сохранять читаемость.

### 3.2. Референс общего продуктового представления

![Общий продуктовый референс](assets/product-overview-reference.png)

### 3.3. Референс структуры экранов и спецификации

![Референс экранов](assets/spec-board-reference.png)

Текст внутри сгенерированных изображений может содержать неточности и не является источником требований. Источником требований является настоящий документ.

---

## 4. Термины

| Термин | Определение |
|---|---|
| Service | Микросервис или внешняя система, представленная отдельной директорией или неразрешённым узлом |
| Catalog | Загруженный набор YAML-конфигураций сервисов |
| Integration | Декларативно описанное взаимодействие с другим сервисом |
| Binding | Конфигурация Spring Cloud Stream |
| Destination | Topic, queue или логическое имя канала сообщений |
| Relation | Нормализованная направленная связь между двумя сервисами |
| Root service | Выбранный пользователем ключевой сервис |
| Depth | Максимальное число переходов от root service |
| Resolved service | Интеграция, однозначно сопоставленная сервису каталога |
| Unresolved service | Логическая зависимость, для которой сервис каталога не найден |
| Ambiguous match | Несколько сервисов подходят под одно логическое имя |
| Alias | Явное правило сопоставления логического имени и реального service ID |
| Protocol | REST, Kafka, RabbitMQ или другой тип связи |
| Technical detail | Endpoint, destination, binding name, group, binder и другие детали, скрытые с основной карты |

---

## 5. Цели продукта

### 5.1. Основные цели

1. Быстро получить понятную карту зависимостей выбранного сервиса.
2. Увидеть первый, второй и последующие уровни связанных сервисов.
3. Отличить синхронные и асинхронные связи.
4. Понять, кто вызывает сервис и кого вызывает он.
5. Узнать, через какие очереди или топики связаны сервисы, не перегружая карту.
6. Обнаружить неполные или неоднозначные конфигурации.
7. Экспортировать диаграмму для документации и обсуждения.

### 5.2. Не цели MVP

В MVP не реализовывать:

- анализ Java/Kotlin-кода;
- анализ Feign-клиентов;
- чтение runtime-трафика;
- OpenTelemetry;
- построение последовательности конкретного бизнес-запроса;
- мониторинг доступности сервисов;
- изменение YAML-файлов из приложения;
- автоматическое исправление конфигураций;
- авторизацию enterprise-уровня;
- совместное редактирование карт;
- хранение секретов подключения к брокерам;
- чтение сообщений из Kafka/RabbitMQ;
- визуализацию endpoint как отдельных узлов.

---

## 6. Пользовательские сценарии

### US-01. Загрузка каталога

Пользователь загружает ZIP с директориями сервисов. Приложение отображает прогресс, затем результат разбора:

- количество найденных сервисов;
- количество YAML-файлов;
- количество REST-интеграций;
- количество message bindings;
- количество построенных связей;
- количество предупреждений и ошибок.

### US-02. Выбор ключевого сервиса

Пользователь выбирает `application-service`. Карта перестраивается вокруг него.

### US-03. Выбор глубины

Пользователь выбирает глубину от 1 до 5. На карте остаются только узлы, достижимые в пределах выбранной глубины.

### US-04. Направление обхода

Пользователь выбирает:

- исходящие зависимости;
- входящие зависимости;
- все связи.

### US-05. Фильтрация по протоколу

Пользователь может включать и выключать REST, Kafka, RabbitMQ и Unknown.

### US-06. Просмотр деталей связи

Пользователь кликает на линию `application-service -> document-service`. Открывается правая панель:

- source;
- target;
- направления;
- протоколы;
- список destinations;
- bindings producer/consumer;
- REST integration keys;
- исходные YAML-файлы и пути;
- уровень уверенности сопоставления;
- предупреждения.

### US-07. Переход к другому центру

Двойной клик по сервису делает его новым root service без повторной загрузки каталога.

### US-08. Работа с неразрешённой связью

Пользователь открывает список unresolved integration и вручную связывает `it-ecm-adapter` с `ecm-adapter`. Карта перестраивается.

### US-09. Экспорт

Пользователь экспортирует текущий вид в:

- PNG;
- SVG;
- JSON нормализованного графа.

### US-10. Поиск сервиса

Пользователь вводит часть имени. Результаты фильтруются, найденный сервис можно сделать центром.

---

# Часть I. Требования к backend

## 7. Рекомендуемый технологический стек backend

Идеальный стек для реализации:

- **Kotlin 2.x**;
- **Spring Boot 3.x**;
- **Java 21**;
- Jackson YAML (`jackson-dataformat-yaml`);
- Jackson Kotlin module;
- Bean Validation;
- Gradle Kotlin DSL;
- JUnit 5;
- AssertK;
- Testcontainers — для будущего persistence, в MVP необязателен;
- springdoc-openapi для документации API.

Допускается иной стек только при явном решении владельца проекта. Codex должен по умолчанию использовать Kotlin + Spring Boot.

## 8. Архитектура backend

Backend должен иметь слоистую архитектуру и не связывать разбор YAML напрямую с REST-контроллерами или UI DTO.

```text
Input adapter
    ZIP / mounted directory
          ↓
Catalog loader
          ↓
Safe YAML parser
          ↓
Raw configuration index
          ↓
Extractors
    REST / Stream / Binder / Metadata
          ↓
Normalization
          ↓
Resolution
    exact / alias / normalized / unresolved
          ↓
Relation builder
          ↓
Service graph
          ↓
Subgraph query API
```

### 8.1. Предлагаемые модули

```text
backend/
├── application/
│   ├── CatalogImportService.kt
│   ├── GraphQueryService.kt
│   ├── AliasService.kt
│   └── ExportService.kt
├── domain/
│   ├── catalog/
│   ├── service/
│   ├── integration/
│   ├── graph/
│   ├── resolution/
│   └── validation/
├── infrastructure/
│   ├── yaml/
│   ├── archive/
│   ├── persistence/
│   └── export/
└── api/
    ├── controller/
    ├── dto/
    ├── mapper/
    └── error/
```

### 8.2. Архитектурные правила

1. Domain не зависит от Spring.
2. YAML-парсер возвращает промежуточную модель, а не API DTO.
3. Extractor каждого типа интеграции является отдельным компонентом.
4. Алгоритм сопоставления имён должен быть расширяемой цепочкой стратегий.
5. Все неоднозначности должны сохраняться как diagnostics.
6. Backend не должен молча отбрасывать неизвестные данные.
7. Никакие `${ENV_VAR}` не должны разрешаться или запрашиваться у ОС.
8. Не выполнять YAML tags и пользовательский код.
9. Один повреждённый YAML не должен обрушать импорт всего каталога.
10. Все relation должны содержать provenance: из какого файла и YAML-path они получены.

---

## 9. Входной формат каталога

### 9.1. Поддерживаемая структура

```text
<root>/
  <service-directory>/
    config.yaml
```

Также поддерживать:

```text
<root>/
  <service-directory>/
    config.yml
```

В MVP поиск рекурсивный, но при наличии нескольких `config.yaml` в одной сервисной директории:

- выбрать файл с минимальной глубиной относительно директории сервиса;
- остальные отметить предупреждением `MULTIPLE_CONFIG_FILES`;
- не объединять их автоматически в MVP.

### 9.2. Загрузка

API должен принимать ZIP. Опционально для локального режима backend может принимать путь к mounted directory через конфигурацию запуска.

Ограничения по умолчанию:

- максимальный размер ZIP: 200 MB;
- максимальное число файлов: 10 000;
- максимальный размер одного YAML: 5 MB;
- максимальная глубина архива: 20;
- запрет path traversal (`../`);
- запрет symbolic links из архива;
- ограничение степени распаковки для защиты от zip bomb.

---

## 10. Определение service ID

Приоритет:

1. `spring.application.name`, если строка непустая;
2. имя директории, содержащей `config.yaml`;
3. имя файла без расширения — только fallback.

Модель:

```kotlin
data class ServiceIdentity(
    val canonicalId: String,
    val directoryName: String,
    val declaredName: String?,
    val aliases: Set<String>,
    val sourceFile: String
)
```

Нормализация canonical ID:

- trim;
- lowercase;
- `_` заменить на `-`;
- повторяющиеся `-` схлопнуть;
- пробелы заменить на `-`;
- не удалять значимые слова `adapter`, `service`, `core` автоматически из canonical ID.

При расхождении `spring.application.name` и имени директории сохранить diagnostic.

---

## 11. Безопасный разбор YAML

### 11.1. Общие требования

Парсер должен читать YAML как дерево `JsonNode`.

Нельзя десериализовать весь неизвестный файл в жёсткую DTO, поскольку реальные конфигурации содержат множество произвольных секций.

Необходимо поддерживать:

- mappings;
- arrays;
- scalar string/number/boolean/null;
- placeholders `${VAR}`;
- placeholders с default `${VAR:default}`;
- ссылки `${integration.x.base-url}` как обычные строки.

Не требуется:

- вычисление Spring placeholders;
- Spring profile merge;
- выполнение SpEL;
- загрузка внешних YAML;
- разрешение anchors за пределами стандартного безопасного поведения parser library.

### 11.2. Provenance

Каждое найденное значение должно сопровождаться:

```kotlin
data class SourceRef(
    val serviceId: String,
    val relativeFilePath: String,
    val yamlPath: String,
    val line: Int? = null,
    val column: Int? = null
)
```

Line/column желательны, но не являются blocking для MVP, если Jackson не предоставляет их удобно.

---

## 12. Извлечение REST-интеграций

### 12.1. Базовая структура

Поддержать блоки вида:

```yaml
integration:
  it-ecm-adapter:
    base-url: ${INTNEW_IT_ECM_ADAPTER_BASE_URL}
    save-file: ${integration.it-ecm-adapter.base-url}/ecm-uploads
```

Каждый непосредственный child в `integration` рассматривается как integration key.

Базовый extractor ищет внутри child следующие ключи:

- `base-url`;
- `baseUrl`;
- `url` — только при включённой конфигурации fallback;
- `host` — не использовать в MVP автоматически.

### 12.2. Нормализованная модель

```kotlin
data class RawRestIntegration(
    val ownerServiceId: String,
    val integrationKey: String,
    val baseUrlRaw: String,
    val endpointTemplates: List<EndpointTemplate>,
    val source: SourceRef
)

data class EndpointTemplate(
    val propertyName: String,
    val rawValue: String,
    val source: SourceRef
)
```

Endpoint templates собираются только как детали. На граф они не влияют.

### 12.3. Направление

REST relation всегда трактуется:

```text
owner service -> target service
```

### 12.4. Разрешение target service

Цепочка стратегий строго в таком порядке:

1. Exact ID match.
2. Exact alias match.
3. Configured normalization match.
4. Unique token similarity match с порогом.
5. Unresolved.

Нельзя автоматически выбирать target, если найдено более одного кандидата с одинаковой или близкой оценкой.

### 12.5. Правила нормализации integration key

Создать конфигурируемые правила удаления префиксов:

```yaml
resolver:
  removable-prefixes:
    - it-
    - int-
    - integration-
```

Суффиксы по умолчанию не удалять. Например `ecm-adapter` не превращать в `ecm`, если это явно не задано.

### 12.6. Результат разрешения

```kotlin
sealed interface ResolutionResult {
    data class Resolved(
        val targetServiceId: String,
        val strategy: ResolutionStrategy,
        val confidence: Int
    ) : ResolutionResult

    data class Ambiguous(
        val candidates: List<ResolutionCandidate>
    ) : ResolutionResult

    data class Unresolved(
        val logicalName: String
    ) : ResolutionResult
}
```

---

## 13. Извлечение Spring Cloud Stream bindings

### 13.1. Поддерживаемый путь

```text
spring.cloud.stream.bindings
```

Каждый child считается binding.

### 13.2. Поля binding

Извлекать:

- `destination`;
- `group`;
- `binder`;
- `content-type` и `contentType`;
- consumer/producer properties как raw metadata;
- binding name.

```kotlin
data class RawMessageBinding(
    val ownerServiceId: String,
    val bindingName: String,
    val destination: String,
    val direction: BindingDirection,
    val directionEvidence: List<String>,
    val binderName: String?,
    val brokerType: BrokerType,
    val group: String?,
    val contentType: String?,
    val source: SourceRef
)
```

### 13.3. Определение направления binding

Порядок:

1. Binding name заканчивается на `-in-0`, `-in-1`, ... → `CONSUMER`.
2. Binding name заканчивается на `-out-0`, `-out-1`, ... → `PRODUCER`.
3. Явное сопоставление из `spring.cloud.stream.function.bindings`.
4. Наличие `group` без иных противоречий → вероятный `CONSUMER`.
5. Binding перечислен в пользовательском override → указанное направление.
6. Иначе `UNKNOWN`.

Не считать отсутствие `group` доказательством producer.

### 13.4. Spring Cloud Function definition

Поддержать разбор:

```yaml
spring:
  cloud:
    function:
      definition: opsnextEventReceiver;commonMessageConsumer;documentDossierV2
```

Definition помогает находить function names, но сама по себе не определяет направление каждого binding без suffix/mapping.

### 13.5. Binding aliases

Поддержать:

```yaml
spring:
  cloud:
    stream:
      function:
        bindings:
          myFunction-in-0: customInput
          myFunction-out-0: customOutput
```

Extractor должен связать function binding и пользовательское имя.

---

## 14. Определение типа брокера

### 14.1. Enum

```kotlin
enum class BrokerType {
    KAFKA,
    RABBITMQ,
    UNKNOWN
}
```

### 14.2. Приоритет определения

1. `bindings.<name>.binder`.
2. Binding-specific extended properties.
3. `spring.cloud.stream.defaultBinder`.
4. Единственный binder в `spring.cloud.stream.binders`.
5. Alias binder из конфигурации приложения.
6. UNKNOWN.

### 14.3. Binder registry

```yaml
spring:
  cloud:
    stream:
      binders:
        rabbit:
          type: rabbit
        kafka-main:
          type: kafka
```

Поддержать отображение binder instance name → type.

### 14.4. Нельзя

Не определять тип брокера только по названию destination.

---

## 15. Построение асинхронных связей

### 15.1. Индекс destination

Backend строит:

```kotlin
data class DestinationIndexEntry(
    val normalizedDestination: String,
    val producers: List<RawMessageBinding>,
    val consumers: List<RawMessageBinding>,
    val unknown: List<RawMessageBinding>
)
```

Сопоставление destination в MVP — точное после trim. Не менять регистр и не удалять суффиксы автоматически.

### 15.2. Relation producer → consumer

Для каждой пары producer/consumer одного destination создаётся техническая relation candidate:

```text
producer.ownerServiceId -> consumer.ownerServiceId
```

Если producer и consumer принадлежат одному сервису, self-loop сохранять, но по умолчанию скрывать на UI с возможностью включения.

### 15.3. Несколько consumers

Если один producer и три consumers, создать три service-to-service relations.

### 15.4. Нет producer или consumer

Создать diagnostic:

- `DESTINATION_WITHOUT_PRODUCER`;
- `DESTINATION_WITHOUT_CONSUMER`;
- `UNKNOWN_BINDING_DIRECTION`.

В MVP не создавать псевдоузел destination на основной карте. В режиме diagnostics можно показать unresolved external source/target.

### 15.5. Разные broker type для одного destination

Если producer определён как Kafka, consumer как RabbitMQ:

- relation не строить автоматически;
- diagnostic `BROKER_TYPE_CONFLICT`;
- показать пользователю конфликт.

Если одна сторона UNKNOWN, использовать известный тип, но confidence снизить и добавить diagnostic.

---

## 16. Агрегация service relations

Несколько технических связей между одной парой сервисов должны объединяться.

```kotlin
data class ServiceRelation(
    val id: String,
    val sourceServiceId: String,
    val targetServiceId: String,
    val protocols: Set<RelationProtocol>,
    val restDetails: List<RestRelationDetail>,
    val messagingDetails: List<MessagingRelationDetail>,
    val confidence: RelationConfidence,
    val diagnostics: List<Diagnostic>
)
```

Например, если A вызывает B по REST и публикует два Kafka destination, на UI одна линия A → B с тремя badges/details:

```text
REST · Kafka
```

`protocols` не должен содержать дубликатов.

---

## 17. Граф и обход по уровням

### 17.1. Полный граф

```kotlin
data class ServiceGraph(
    val nodes: Map<ServiceId, ServiceNode>,
    val relations: Map<RelationId, ServiceRelation>,
    val outgoing: Map<ServiceId, Set<RelationId>>,
    val incoming: Map<ServiceId, Set<RelationId>>
)
```

### 17.2. Query

Параметры:

- `rootServiceId`;
- `maxDepth` 1..10, UI MVP 1..5;
- `direction`: OUTGOING, INCOMING, BOTH;
- protocols filter;
- includeUnresolved;
- includeSelfLoops;
- optional search.

### 17.3. Алгоритм

Использовать BFS.

Уровень узла — минимальное число рёбер от root по выбранному направлению.

При BOTH:

- разрешено движение по outgoing и incoming;
- direction каждой relation сохраняется;
- узел получает минимальный уровень.

Циклы не приводят к повторному добавлению узлов.

### 17.4. Ограничение графа

Если после фильтрации более 300 видимых узлов, backend возвращает warning `GRAPH_TOO_LARGE`; frontend предлагает уменьшить depth или применить фильтр.

---

## 18. Aliases и overrides

### 18.1. Формат

Отдельный конфигурационный файл приложения:

```yaml
aliases:
  it-ecm-adapter: ecm-adapter
  it-dose-adapter: dose-adapter
  it-check-sign-adapter: check-sign-adapter
  it-mdm-adapter: mdm-adapter

binding-overrides:
  application-service:
    createTask:
      direction: PRODUCER
      broker: RABBITMQ
    sendEmails:
      direction: PRODUCER
      broker: RABBITMQ
```

### 18.2. Хранение в MVP

Варианты:

- in-memory для загруженного каталога;
- JSON-файл в рабочей директории backend.

Рекомендуемый MVP: сохранять catalog state в локальную файловую директорию `./data/catalogs/<catalogId>/`.

Не использовать полноценную БД без необходимости.

### 18.3. Поведение

После изменения alias или override граф пересчитывается без повторной загрузки ZIP.

---

## 19. Diagnostics

### 19.1. Severity

```kotlin
enum class DiagnosticSeverity {
    INFO,
    WARNING,
    ERROR
}
```

### 19.2. Обязательные коды

- `YAML_PARSE_ERROR`;
- `MULTIPLE_CONFIG_FILES`;
- `SERVICE_NAME_MISMATCH`;
- `DUPLICATE_SERVICE_ID`;
- `REST_TARGET_UNRESOLVED`;
- `REST_TARGET_AMBIGUOUS`;
- `UNKNOWN_BINDING_DIRECTION`;
- `UNKNOWN_BINDER_TYPE`;
- `DESTINATION_WITHOUT_PRODUCER`;
- `DESTINATION_WITHOUT_CONSUMER`;
- `BROKER_TYPE_CONFLICT`;
- `SELF_RELATION`;
- `GRAPH_TOO_LARGE`;
- `UNSUPPORTED_YAML_SHAPE`.

### 19.3. Diagnostic DTO

```kotlin
data class Diagnostic(
    val code: String,
    val severity: DiagnosticSeverity,
    val message: String,
    val serviceId: String?,
    val source: SourceRef?,
    val context: Map<String, Any?>
)
```

---

## 20. Backend API

Base path: `/api/v1`

### 20.1. Import catalog

```http
POST /api/v1/catalogs
Content-Type: multipart/form-data
```

Fields:

- `file`: ZIP;
- `name`: optional.

Response `202 Accepted`:

```json
{
  "catalogId": "catalog-uuid",
  "status": "PROCESSING"
}
```

Для небольшого MVP допустим синхронный `201`, но предпочтительно заложить job status.

### 20.2. Import status

```http
GET /api/v1/catalogs/{catalogId}/status
```

```json
{
  "status": "READY",
  "progress": 100,
  "summary": {
    "services": 54,
    "yamlFiles": 54,
    "restIntegrations": 116,
    "messageBindings": 203,
    "relations": 148,
    "warnings": 17,
    "errors": 2
  }
}
```

### 20.3. List services

```http
GET /api/v1/catalogs/{catalogId}/services?query=app
```

### 20.4. Graph query

```http
GET /api/v1/catalogs/{catalogId}/graph
    ?root=application-service
    &depth=3
    &direction=BOTH
    &protocols=REST,KAFKA,RABBITMQ
    &includeUnresolved=true
```

Response:

```json
{
  "catalogId": "...",
  "rootServiceId": "application-service",
  "query": {
    "depth": 3,
    "direction": "BOTH",
    "protocols": ["REST", "KAFKA", "RABBITMQ"]
  },
  "nodes": [
    {
      "id": "application-service",
      "displayName": "application-service",
      "level": 0,
      "resolved": true,
      "declaredName": "application-service",
      "directoryName": "application-service",
      "diagnosticCounts": {"warning": 0, "error": 0}
    }
  ],
  "edges": [
    {
      "id": "application-service__document-service",
      "source": "application-service",
      "target": "document-service",
      "protocols": ["RABBITMQ"],
      "confidence": "HIGH",
      "summary": {
        "restIntegrationCount": 0,
        "destinationCount": 2
      }
    }
  ],
  "warnings": []
}
```

### 20.5. Relation details

```http
GET /api/v1/catalogs/{catalogId}/relations/{relationId}
```

### 20.6. Service details

```http
GET /api/v1/catalogs/{catalogId}/services/{serviceId}
```

### 20.7. Diagnostics

```http
GET /api/v1/catalogs/{catalogId}/diagnostics
    ?severity=WARNING
    &code=REST_TARGET_UNRESOLVED
```

### 20.8. Alias update

```http
PUT /api/v1/catalogs/{catalogId}/aliases/{logicalName}
Content-Type: application/json

{
  "targetServiceId": "ecm-adapter"
}
```

### 20.9. Binding override

```http
PUT /api/v1/catalogs/{catalogId}/services/{serviceId}/bindings/{bindingName}/override
```

### 20.10. Export graph JSON

```http
GET /api/v1/catalogs/{catalogId}/graph/export.json?...query
```

PNG/SVG рекомендуется делать на frontend, поскольку экспортируется текущий layout и viewport.

---

## 21. Error response

Использовать RFC 7807 Problem Details:

```json
{
  "type": "https://service-map/errors/catalog-invalid",
  "title": "Catalog cannot be imported",
  "status": 422,
  "detail": "No config.yaml files were found",
  "instance": "/api/v1/catalogs/...",
  "code": "NO_CONFIG_FILES"
}
```

---

## 22. Persistence

### MVP

Локальное файловое хранение:

```text
data/
└── catalogs/
    └── <catalogId>/
        ├── source.zip
        ├── normalized-catalog.json
        ├── aliases.yaml
        ├── overrides.yaml
        └── diagnostics.json
```

Требования:

- атомарная запись через temporary file + move;
- восстановление каталога после restart;
- удаление каталога через API;
- не хранить распакованные файлы дольше обработки, если они не нужны.

### Future

PostgreSQL и object storage допускаются позже, но не являются частью MVP.

---

## 23. Логирование и наблюдаемость backend

- структурированные JSON logs в production profile;
- request ID;
- catalog ID в MDC;
- длительность parse/resolve/build;
- количество diagnostics;
- не логировать содержимое всего YAML;
- Spring Boot Actuator endpoints `/actuator/health`, `/actuator/info`, `/actuator/metrics`;
- readiness/liveness.

---

# Часть II. Требования к frontend

## 24. Рекомендуемый технологический стек frontend

- React 19 или актуальная стабильная версия;
- TypeScript strict;
- Vite;
- React Flow;
- ELK.js для layout;
- TanStack Query;
- Zustand или Redux Toolkit только для UI-state; предпочтительно Zustand;
- React Router;
- Tailwind CSS либо CSS Modules с design tokens;
- Radix UI / shadcn-compatible primitives;
- Vitest;
- React Testing Library;
- Playwright для e2e.

Не использовать canvas-библиотеку, которая делает невозможными доступность, HTML-card nodes и экспорт SVG.

---

## 25. Информационная архитектура frontend

### 25.1. Экраны MVP

1. **Старт / загрузка каталога**.
2. **Карта зависимостей** — главный экран.
3. **Список сервисов**.
4. **Диагностика**.
5. **Настройки aliases/overrides**.

### 25.2. Routing

```text
/                         загрузка или последний каталог
/catalogs/:catalogId/map  карта
/catalogs/:catalogId/services
/catalogs/:catalogId/diagnostics
/catalogs/:catalogId/settings
```

---

## 26. Главный экран карты

### 26.1. Компоновка

```text
┌──────────────────────────────────────────────────────────────┐
│ Header: название каталога, статус, экспорт                  │
├──────────────┬─────────────────────────────────┬─────────────┤
│ Sidebar      │ Toolbar                         │ Details     │
│ navigation   ├─────────────────────────────────┤ panel       │
│              │                                 │             │
│ levels       │      Interactive graph          │ selected    │
│ legend       │                                 │ relation    │
│ stats        │                                 │ or service  │
│              │                                 │             │
└──────────────┴─────────────────────────────────┴─────────────┘
```

Desktop-first минимальная ширина полноценного режима: 1280 px.

При ширине ниже 1024:

- левый sidebar сворачивается;
- правая панель становится drawer;
- карта остаётся доступна.

### 26.2. Toolbar

Обязательные элементы:

- selector root service с search;
- depth 1–5;
- direction OUTGOING / INCOMING / BOTH;
- protocol chips;
- layout RADIAL / LAYERED;
- search;
- fit-to-view;
- reset filters;
- export.

### 26.3. Service card

Размер по умолчанию: 180×72 px.

Содержимое:

- icon;
- service display name;
- optional domain/team, если появится metadata;
- level badge;
- warning indicator;
- selected state.

Карточка root service:

- увеличенный размер 220×90;
- заметная рамка;
- лёгкая тень;
- label `Ключевой сервис`.

Не использовать слишком яркие заливки всей карточки. Цвет применяется как border/icon/accent.

### 26.4. Edge

Edge должен:

- иметь стрелку направления;
- поддерживать curved/smooth path;
- показывать компактные protocol badges в средней части;
- подсвечиваться при hover;
- по клику открывать detail panel;
- при нескольких protocols показывать несколько badges;
- не выводить destination на карте.

Рекомендуемые semantic colors:

- REST — blue;
- Kafka — orange;
- RabbitMQ — green;
- gRPC — violet;
- Unknown — gray;
- Error — red только для ошибок.

Цвета должны быть вынесены в design tokens и иметь достаточный contrast.

### 26.5. Уровни

Radial layout:

- root в центре;
- level 1 на первом кольце;
- level 2 на втором;
- level 3 и далее на внешних;
- кольца тонкие и ненавязчивые;
- не заставлять все карточки строго находиться на окружности, если это вызывает пересечения.

Layered layout:

- root слева или в центре согласно direction;
- уровни в колонках;
- минимизировать пересечения edges;
- один и тот же сервис отображать один раз.

### 26.6. Поведение карты

- zoom колесом;
- pan drag;
- fit view;
- mini-map опционально и отключаема;
- double click service → сделать root;
- single click → details;
- hover edge → подсветить source/target;
- hover node → подсветить соседей и приглушить остальные элементы;
- Esc → закрыть detail panel;
- browser Back должен возвращать предыдущий root/filter state, если state записан в URL.

---

## 27. Правая панель деталей

### 27.1. Service details

Показывать:

- canonical ID;
- declared name;
- directory name;
- путь к YAML;
- количество входящих/исходящих связей;
- protocols;
- diagnostics;
- кнопки `Сделать ключевым`, `Показать только соседей`.

### 27.2. Relation details

Показывать:

- source → target;
- badges protocols;
- direction;
- confidence;
- REST integration keys;
- base URL raw value;
- endpoint templates — collapsible;
- destinations;
- producer binding;
- consumer binding;
- group;
- binder;
- source paths;
- diagnostics.

Технические подробности должны быть сгруппированы, а не выведены одной длинной таблицей.

---

## 28. Левая панель

Содержит:

- navigation;
- уровни с количеством сервисов;
- legend;
- summary counts;
- переключатель unresolved;
- optional collapse.

При клике на уровень можно временно скрыть/показать его.

---

## 29. Экран загрузки

### 29.1. Состояние empty

Центральная upload card:

- drag-and-drop ZIP;
- browse;
- краткое описание ожидаемой структуры;
- ссылка `Показать пример`;
- ограничения размера.

### 29.2. Processing

Показывать этапы:

1. загрузка;
2. распаковка;
3. чтение YAML;
4. извлечение интеграций;
5. сопоставление сервисов;
6. построение графа.

### 29.3. Result summary

После обработки показать summary и CTA `Открыть карту`.

Ошибки отдельных файлов отображать списком, но разрешать открыть частично построенную карту, если есть хотя бы один валидный сервис.

---

## 30. Экран диагностики

Таблица:

- severity;
- code;
- service;
- logical target/destination;
- message;
- source file;
- action.

Фильтры:

- severity;
- code;
- service;
- unresolved only.

Для `REST_TARGET_UNRESOLVED` показывать action `Связать с сервисом`.

Для `UNKNOWN_BINDING_DIRECTION` — `Указать направление`.

---

## 31. Экран aliases и overrides

### Aliases

Таблица:

- logical name;
- target service;
- source of use;
- status;
- edit/delete.

### Binding overrides

- service;
- binding;
- destination;
- inferred direction;
- override direction;
- broker.

Все изменения требуют подтверждения и после сохранения запускают rebuild graph.

---

## 32. Список сервисов

Таблица или cards:

- service ID;
- declared name;
- directory;
- outgoing count;
- incoming count;
- protocols;
- diagnostics count;
- action `Открыть на карте`.

Поддержать сортировку и search.

---

## 33. Дизайн-система

### 33.1. Tokens

Зафиксировать:

- spacing scale 4/8/12/16/24/32;
- radius 8/12/16;
- font sizes 12/14/16/20/28;
- shadows light/selected/modal;
- semantic protocol colors;
- neutral background and borders;
- light theme обязательна;
- dark theme не входит в MVP.

### 33.2. Typography

Использовать системный sans-serif или Inter-compatible stack. Не встраивать сторонние font files в репозиторий без необходимости.

### 33.3. Accessibility

- keyboard navigation основных controls;
- visible focus;
- aria-label для icon buttons;
- контраст WCAG AA;
- цвет не является единственным отличием protocol: нужен text badge;
- tooltip не должен быть единственным способом получить информацию.

---

## 34. Frontend state

### Server state

TanStack Query:

- catalog status;
- services;
- graph;
- relation details;
- diagnostics.

### UI state

- selected node/edge;
- sidebar collapsed;
- layout mode;
- minimap;
- drawer state.

Ключевые фильтры должны сериализоваться в query params:

```text
?root=application-service&depth=3&direction=BOTH&protocols=REST,KAFKA&layout=RADIAL
```

---

## 35. Layout engine

### 35.1. ELK worker

Расчёт layout выполнять в Web Worker, чтобы не блокировать UI.

### 35.2. Radial layout

ELK не всегда оптимален для radial. Допустим отдельный deterministic radial algorithm:

1. сгруппировать по level;
2. распределить узлы по окружности;
3. сортировать внутри уровня по barycenter относительно связей с предыдущим уровнем;
4. выполнить несколько итераций уменьшения пересечений;
5. учитывать размеры карточек;
6. при слишком большом уровне переключаться на grouped arcs или предложить layered.

### 35.3. Layered layout

Использовать ELK layered с настройками:

- direction RIGHT;
- edge routing SPLINES;
- node spacing 50+;
- layer spacing 140+;
- crossing minimization enabled.

### 35.4. Stability

Один и тот же graph query должен давать стабильное расположение, чтобы карта не «прыгала» при повторном открытии.

---

## 36. Экспорт frontend

### PNG

- текущий вид без browser controls;
- опция transparent/white background;
- scale 1x/2x.

### SVG

- текст должен оставаться текстом по возможности;
- включать legend и title опционально.

### JSON

Получать backend normalized graph export.

---

# Часть III. Единый пример YAML

## 37. Объединённый пример `config.yaml`

Ниже приведён единый пример, собранный по двум предоставленным изображениям. Он отражает показанные блоки интеграций и Spring Cloud Stream. Значения сохранены максимально близко к скриншотам; обрамляющие секции, не попавшие полностью в кадр, восстановлены логически.

```yaml
spring:
  application:
    name: core-lc

  cloud:
    function:
      definition: opsnextEventReceiver;commonMessageConsumer;documentDossierV2

    stream:
      rabbit:
        default:
          consumer:
            declareExchange: ${SPRING_CLOUD_STREAM_RABBIT_DEFAULT_CONSUMER_DECLAREEXCHANGE}
            bindQueue: ${SPRING_CLOUD_STREAM_RABBIT_DEFAULT_CONSUMER_BINDQUEUE}
          producer:
            declareExchange: ${SPRING_CLOUD_STREAM_RABBIT_DEFAULT_PRODUCER_DECLAREEXCHANGE}

      bindings:
        opsnextEventReceiver-in-0:
          destination: application.evt.create-upzo-task-result.0
          group: core-lc

        commonMessageConsumer-in-0:
          destination: applications.evt.business-operations.0
          group: core.applications.lc

        createTask:
          destination: application.cmd.create-upzo-task.0
          content-type: application/json

        sendEmails:
          destination: emails.cmd.messages.0
          binder: rabbit
          content-type: application/json

        documentDossierV2-in-0:
          destination: application.evt.dose-document-publish-result.1
          group: core.applications.lc

        documentDossierV2-out-0:
          destination: application.cmd.dose-publish.1
          content-type: application/json

s3-mock: ${APP_S3_MOCK}
it-ecm-adapter-mock: ${APP_ECM_ADAPTER_MOCK}
streaming-mock: ${APP_STREAMING_MOCK}

integration:
  it-mdm-adapter:
    mock-lc-enable: ${INTEGRATION_IT_MDM_ADAPTER_MOCK_LC_ENABLE}
    mock-lc-mdm-code: ${INTEGRATION_IT_MDM_ADAPTER_MOCK_LC_MDM_CODE}
    mock-inn-enable: ${INTEGRATION_IT_MDM_ADAPTER_MOCK_INN_ENABLE}
    client-system-catalog-type: ${CLIENT_SYSTEM_CATALOG_TYPE}
    client-system-login: ${CLIENT_SYSTEM_LOGIN}
    base-url: ${INTNEW_IT_MDM_ADAPTER_BASE_URL}
    get-organization-url: ${integration.it-mdm-adapter.base-url}/organizations/{mdmId}
    get-person-url: ${integration.it-mdm-adapter.base-url}/persons/{id}

  it-check-sign-adapter:
    sign-check-enable: ${INTEGRATION_IT_CHECK_SIGN_ADAPTER_ENABLE}
    ukis-enable: ${INTEGRATION_IT_CHECK_SIGN_ADAPTER_UKIS_ENABLE}
    check-mdm-id: ${INTEGRATION_IT_CHECK_SIGN_ADAPTER_MDM_CHECK_ENABLE}
    base-url: ${INTNEW_IT_CHECK_SIGN_ADAPTER_BASE_URL}
    validate: ${integration.it-check-sign-adapter.base-url}/validate-signed-file
    sign-document-url: ${integration.it-check-sign-adapter.base-url}/signDocument

  it-ecm-adapter:
    base-url: ${INTNEW_IT_ECM_ADAPTER_BASE_URL}
    save-file: ${integration.it-ecm-adapter.base-url}/ecm-uploads
    get-file: ${integration.it-ecm-adapter.base-url}/ecm-downloads/{id}
    move-from-ecm-to-dossier-url: ${integration.it-ecm-adapter.base-url}/ecm-uploads/dose/{id}

  it-dose-adapter:
    base-url: ${INTNEW_IT_DOSE_ADAPTER_BASE_URL}
    dossier-save-file: ${integration.it-dose-adapter.base-url}/upload
    document-type-id: 890
    document-category-id: 35
```

### 37.1. Как этот YAML должен интерпретироваться

Для сервиса `core-lc` REST extractor находит логические зависимости:

- `it-mdm-adapter`;
- `it-check-sign-adapter`;
- `it-ecm-adapter`;
- `it-dose-adapter`.

Stream extractor находит:

Consumers:

- `opsnextEventReceiver-in-0`;
- `commonMessageConsumer-in-0`;
- `documentDossierV2-in-0`.

Producer:

- `documentDossierV2-out-0`.

Неоднозначные без overrides:

- `createTask`;
- `sendEmails`.

Для `sendEmails` broker определяется как RabbitMQ по `binder: rabbit`, но направление всё равно должно быть установлено override либо дополнительной конфигурацией.

---

# Часть IV. Алгоритмы

## 38. Псевдокод импорта

```text
importCatalog(zip):
    validateArchive(zip)
    files = safelyExtract(zip)
    configs = findConfigFiles(files)

    for each config in configs:
        serviceIdentity = resolveServiceIdentity(config)
        yamlTree = parseSafely(config)
        restIntegrations += restExtractor.extract(serviceIdentity, yamlTree)
        bindings += streamExtractor.extract(serviceIdentity, yamlTree)
        diagnostics += extractorDiagnostics

    serviceCatalog = buildServiceCatalog(identities)
    restCandidates = resolveRestTargets(restIntegrations, serviceCatalog, aliases)
    destinationIndex = indexBindings(bindings)
    messageCandidates = buildMessageRelations(destinationIndex)
    relations = aggregate(restCandidates + messageCandidates)
    graph = buildGraph(serviceCatalog, relations)
    persist(normalizedCatalog, graph, diagnostics)
```

## 39. Псевдокод query

```text
queryGraph(root, depth, direction, protocols):
    assert root exists
    queue = [(root, 0)]
    visited[root] = 0

    while queue not empty:
        current, level = queue.pop()
        if level == depth:
            continue

        relations = selectRelations(current, direction, protocols)
        for relation in relations:
            neighbor = oppositeNode(current, relation)
            add relation to visible
            if neighbor not visited or level + 1 < visited[neighbor]:
                visited[neighbor] = level + 1
                queue.push(neighbor, level + 1)

    return nodes with assigned minimum level + visible relations
```

---

# Часть V. Тестирование

## 40. Backend unit tests

Обязательные группы:

1. Service identity resolution.
2. REST integration extraction.
3. Endpoint detail extraction.
4. Placeholder preservation.
5. `-in-N` detection.
6. `-out-N` detection.
7. group-based inference.
8. binder registry resolution.
9. destination index.
10. one producer → multiple consumers.
11. unresolved producer/consumer.
12. broker conflict.
13. aliases.
14. ambiguous target.
15. relation aggregation.
16. BFS OUTGOING.
17. BFS INCOMING.
18. BFS BOTH.
19. cycles.
20. protocol filters.
21. archive security.
22. partial import with broken YAML.

## 41. Backend integration tests

Использовать fixture directory с несколькими сервисами:

```text
fixtures/basic-catalog/
fixtures/cyclic-catalog/
fixtures/ambiguous-aliases/
fixtures/broker-conflict/
fixtures/invalid-yaml/
fixtures/large-catalog/
```

Проверять API от upload до graph response.

## 42. Frontend component tests

- filters;
- root selector;
- service card states;
- edge badge rendering;
- detail panels;
- diagnostics actions;
- upload states;
- empty/error/loading.

## 43. Frontend e2e

1. Upload fixture ZIP.
2. Wait READY.
3. Open map.
4. Choose root.
5. Change depth.
6. Filter Kafka.
7. Open relation details.
8. Set alias.
9. Verify graph rebuild.
10. Export PNG/SVG.

## 44. Visual regression

Playwright screenshots для разрешений:

- 1440×900;
- 1920×1080;
- 1280×800.

Ключевые состояния:

- radial 1 level;
- radial 3 levels;
- layered;
- selected relation;
- diagnostics drawer;
- large graph warning.

---

# Часть VI. Нефункциональные требования

## 45. Производительность

Цели MVP на машине 4 CPU / 8 GB RAM:

- 500 сервисов;
- 2 000 relations;
- импорт до 10 секунд для типичных YAML;
- graph query до 300 ms после построения индексов;
- frontend first meaningful render до 2 секунд для 100 nodes;
- layout до 3 секунд для 200 nodes с progress indicator.

## 46. Надёжность

- ошибка одного YAML не ломает каталог;
- повторный запрос graph детерминирован;
- id relations стабильны для одинакового каталога;
- aliases не теряются после restart;
- API idempotent там, где применимо.

## 47. Безопасность

- zip-slip protection;
- zip bomb limits;
- safe YAML parser;
- no environment placeholder resolution;
- no outbound network calls during parsing;
- filename sanitization;
- CSP на frontend;
- CORS configurable;
- не отображать stack trace пользователю;
- ограничивать загружаемый контент.

## 48. Совместимость

Frontend:

- последние 2 версии Chrome;
- последние 2 версии Edge;
- Firefox актуальная версия.

Backend:

- Linux container;
- запуск локально на Windows допустим через Java.

---

# Часть VII. Docker и запуск

## 49. Репозиторий

Предпочтительный mono-repo:

```text
service-interaction-map/
├── backend/
├── frontend/
├── fixtures/
├── docs/
├── docker-compose.yml
├── README.md
└── Makefile или justfile
```

## 50. Docker Compose

MVP:

- backend;
- frontend/nginx.

Backend volume:

```yaml
volumes:
  - ./data:/app/data
```

## 51. Profiles

- `local`: подробные logs, permissive CORS;
- `prod`: JSON logs, strict limits;
- `test`.

---

# Часть VIII. Этапы разработки

## 52. Этап 1 — Backend parsing core

Результат:

- safe YAML parser;
- service catalog;
- REST extractor;
- stream extractor;
- unit tests;
- CLI/debug JSON output.

## 53. Этап 2 — Resolution и graph

- aliases;
- direction inference;
- binder inference;
- destination matching;
- aggregation;
- BFS query;
- diagnostics.

## 54. Этап 3 — REST API и persistence

- catalog upload;
- processing status;
- graph/services/relations APIs;
- file storage;
- OpenAPI documentation.

## 55. Этап 4 — Frontend foundation

- routing;
- upload;
- API client;
- map shell;
- filters;
- React Flow nodes/edges.

## 56. Этап 5 — Layout и details

- radial;
- layered;
- details panel;
- highlight interactions;
- URL state.

## 57. Этап 6 — Diagnostics и overrides

- diagnostics table;
- alias dialog;
- binding override;
- rebuild graph.

## 58. Этап 7 — Export и hardening

- PNG/SVG/JSON;
- security limits;
- performance;
- visual regression;
- Docker;
- documentation.

Codex должен выполнять этапы последовательно. После каждого этапа:

1. запускать unit/integration tests;
2. обновлять `docs/IMPLEMENTATION_STATUS.md`;
3. отмечать завершённые acceptance criteria;
4. не начинать следующий этап при красных тестах;
5. не менять зафиксированную архитектуру без записи решения в `docs/ADR/`.

---

# Часть IX. Acceptance criteria MVP

## 59. Импорт

- [ ] ZIP с 10+ сервисами успешно загружается.
- [ ] Все `config.yaml` найдены.
- [ ] Ошибочный YAML отображается diagnostic.
- [ ] Частичный каталог остаётся доступным.

## 60. REST

- [ ] Все child blocks `integration.*` с `base-url` извлекаются.
- [ ] Endpoint properties сохраняются как details.
- [ ] Exact target match строит relation.
- [ ] Alias target match строит relation.
- [ ] Unresolved не теряется.

## 61. Messaging

- [ ] `-in-N` распознаётся как consumer.
- [ ] `-out-N` распознаётся как producer.
- [ ] Destination producer/consumer связывает сервисы.
- [ ] Kafka/RabbitMQ определяется по binder.
- [ ] Unknown direction показывается пользователю.
- [ ] Несколько consumers создают несколько service relations.

## 62. Graph

- [ ] Выбирается root service.
- [ ] Depth 1–5 работает.
- [ ] OUTGOING/INCOMING/BOTH работает.
- [ ] Protocol filters работают.
- [ ] Циклы не ломают обход.
- [ ] Relation агрегирует несколько технических взаимодействий.

## 63. UI

- [ ] Карта выглядит как полноценный web-интерфейс, а не текстовая диаграмма.
- [ ] Карточки сервисов читаемы при 100% zoom.
- [ ] Root service визуально выделен.
- [ ] Edge содержит protocol badge.
- [ ] Технические детали скрыты до выбора relation.
- [ ] Radial и layered views доступны.
- [ ] Карта масштабируется и перемещается.
- [ ] Двойной клик меняет root.

## 64. Diagnostics

- [ ] Unresolved target можно связать с сервисом.
- [ ] Unknown binding direction можно задать вручную.
- [ ] После сохранения graph перестраивается.

## 65. Export

- [ ] PNG экспортируется.
- [ ] SVG экспортируется.
- [ ] JSON графа экспортируется.

---

# Часть X. Definition of Done

Функция считается завершённой, когда:

1. реализована согласно этому ТЗ;
2. покрыта unit-тестами для core logic;
3. есть integration/e2e test для критического пользовательского пути;
4. нет ошибок TypeScript и Kotlin compiler;
5. проходят formatter/linter;
6. API отражён в OpenAPI;
7. UI имеет loading/empty/error states;
8. diagnostics не теряются;
9. документация обновлена;
10. приложение запускается через `docker compose up`.

---

# Часть XI. Инструкции Codex

Codex должен:

1. создать mono-repo по структуре ТЗ;
2. начать с backend parsing core, не с UI;
3. использовать immutable domain models, где возможно;
4. не смешивать raw YAML model и normalized graph model;
5. не использовать regex для полноценного разбора YAML;
6. не разрешать environment placeholders;
7. все эвристики сопровождать confidence и diagnostics;
8. не скрывать неоднозначности;
9. использовать fixtures, максимально близкие к объединённому YAML из раздела 37;
10. создать отдельные fixture YAML для producer и consumer одинакового destination;
11. после backend API реализовать frontend по референсам;
12. не делать самописный SVG graph engine — использовать React Flow;
13. вынести layout calculation отдельно;
14. не перегружать карту техническими деталями;
15. хранить технические детали в detail panel;
16. вести `IMPLEMENTATION_STATUS.md` и ADR;
17. не добавлять функции вне scope MVP без отдельного backlog-файла.

---

## 66. Предлагаемые ADR

Создать:

```text
docs/ADR/
├── 0001-kotlin-spring-backend.md
├── 0002-react-flow-and-elk.md
├── 0003-yaml-tree-parsing.md
├── 0004-file-persistence-for-mvp.md
├── 0005-explicit-diagnostics-over-silent-inference.md
└── 0006-service-nodes-only-on-primary-map.md
```

Особенно важно ADR 0006:

> На основной карте вершинами являются сервисы. Topic, queue, exchange, endpoint и binding не являются вершинами. Они являются деталями relation и могут отображаться только в дополнительном диагностическом режиме в будущих версиях.

---

## 67. Future backlog, не входящий в MVP

- Git repository import;
- автоматическое обновление каталога;
- diff двух каталогов;
- history;
- grouping by team/domain;
- OpenAPI/AsyncAPI enrichment;
- generation of YAML manifest suggestions;
- service ownership metadata;
- link to source repository;
- dark theme;
- authentication/RBAC;
- shared saved views;
- PDF export;
- runtime health overlay;
- отдельный expanded messaging view;
- анализ config profiles и Helm values.

---

## 68. Итоговая формулировка продукта

**Service Interaction Map** — self-hosted приложение, которое на основе YAML-конфигураций микросервисов формирует нормализованный граф взаимодействий и отображает интерактивную высокоуровневую карту сервисов. Основная карта показывает только сервисы и типы связей. REST endpoint, Kafka/RabbitMQ destinations, bindings и другие технические детали доступны по клику и не ухудшают читаемость диаграммы.
