# ADR 0014: OpenAPI compatibility through openapi-diff

## Status

Accepted — 2026-08-15.

## Context

Структурного сравнения JSON Pointer недостаточно, чтобы надёжно отличать
breaking-изменения OpenAPI от совместимых метаданных. Собственная матрица быстро
становится неполной для parameters, request/response content, headers, refs и
композиции схем.

## Decision

Использовать `org.openapitools.openapidiff:openapi-diff-core:2.1.7` как
единственный источник семантической классификации. OpenAPI 3.x передаётся
библиотеке без изменения. Swagger 2.0 перед сравнением преобразуется только в
памяти в OpenAPI 3 совместимым `swagger-parser`/converter 2.1.31. Преобразование
охватывает `definitions`/`$ref`, paths, параметры path и operation, body,
`consumes`/`produces`, responses и headers. Сохранённый raw blob не меняется.

Структурный обход исходного документа остаётся слоем evidence. Для операций он
строит effective-набор параметров: operation-параметр переопределяет
path-параметр с той же парой `name + in`. JSON Pointer указывает на реальное
место в исходном OpenAPI/Swagger; для Swagger schemas это `/definitions/...`, а
не искусственный `/components/schemas/...`.

Результат нормализуется в `BREAKING`, `COMPATIBLE` или `UNKNOWN`. Ошибка чтения,
невалидный JSON/YAML, неполная конвертация Swagger и ошибка библиотеки дают
безопасный `UNKNOWN`, но не `BREAKING` и не HTTP 500. Сбой одного сервиса не
скрывает результаты остальных. Наружу не передаются сообщения исключений,
абсолютные пути или raw payload. Изменения метаданных также получают итоговую
оценку библиотеки; структурный evidence не назначает compatibility самостоятельно.

## Consequences

- compatibility не зависит от упрощённой внутренней DTO-модели;
- версия библиотеки зафиксирована явно и покрыта матрицей регрессионных тестов;
- raw-документы должны оставаться в защищённом файловом хранилище;
- обновление openapi-diff требует отдельного пересмотра тестовой матрицы;
- несовместимый Swagger-конструкт виден как `UNKNOWN` и требует ручного review;
- report DTO проходит отдельную last-mile sanitization: sensitive keys/pointers,
  OpenAPI `example`/`examples`/`default` и credential-паттерны маскируются во
  всех форматах без изменения raw, используемого для semantic comparison;
- evidence можно экспортировать без включения исходного YAML каталога.
