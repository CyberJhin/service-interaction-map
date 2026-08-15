# Integration Change Review fixture

`v1` и `v2` — две директории одного демонстрационного каталога. Они покрывают:

- изменённые REST base URL и вложенные endpoint templates;
- добавленный REST-вызов к новому сервису;
- внешний unresolved target через placeholder;
- Kafka и RabbitMQ, смену destination и consumer group;
- несколько binder-типов;
- имя сервиса в placeholder (canonical ID остаётся именем директории);
- секретные ключи;
- malformed YAML в v1 без остановки остальных сервисов.

`openapi-matrix` содержит regression-входы для contract diff: сложные OpenAPI
schema compositions, циклические refs, OpenAPI 3.1, Swagger 2.0 после conversion
и детерминированные размеры крупной генерируемой спецификации. Эти файлы не
предназначены для импорта как каталог и читаются backend-тестами напрямую.

Для ручной загрузки упакуйте **содержимое** каждой директории отдельно:

```bash
cd fixtures/integration-change-review/v1 && zip -r ../review-v1.zip .
cd ../v2 && zip -r ../review-v2.zip .
```
