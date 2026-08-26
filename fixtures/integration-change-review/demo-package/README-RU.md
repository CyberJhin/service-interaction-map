# Демо сравнения v1 → v2 с OpenAPI

Комплект предназначен для ручной проверки страницы «Версии» и Integration Change Review.

## Файлы

- `catalog-v1.zip` — первая версия каталога конфигураций.
- `catalog-v2.zip` — обновление того же каталога.
- `checkout-service-openapi-v1.yaml` — offline OpenAPI-снимок `checkout-service` для v1.
- `checkout-service-openapi-v2.yaml` — offline OpenAPI-снимок `checkout-service` для v2.

OpenAPI хранится отдельно от ZIP каталога и привязывается к конкретной версии и сервису. Поэтому спецификации не вложены в архивы каталога.

## Последовательность

1. Создайте каталог из `catalog-v1.zip`.
2. На странице «Версии» приложите `checkout-service-openapi-v1.yaml` к сервису `checkout-service` версии v1.
3. Загрузите `catalog-v2.zip` как новую версию существующего каталога.
4. Приложите `checkout-service-openapi-v2.yaml` к сервису `checkout-service` версии v2.
5. Выберите сравнение v1 → v2.

Если интерфейс показывает загрузку OpenAPI только для целевой версии, сначала выберите v1 как целевую и загрузите снимок v1, затем верните сравнение v1 → v2 и загрузите снимок v2.

В сравнении конфигураций будут изменения REST, Kafka, RabbitMQ, unresolved-внешний сервис и malformed YAML. В contract diff должны появиться добавленный endpoint и breaking-изменения DTO: новое обязательное поле, изменение типа `customerId`, ограничение `quantity`, изменение типа `total` и сокращение enum `status`.
