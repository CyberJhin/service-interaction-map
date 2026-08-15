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
path-параметр с той же парой `name + in`. Локальные parameter `$ref` цепочки
разрешаются без I/O, и в projection попадает resolved content. При этом отдельно
сохраняются pointer использования и pointer target: изменение target показывается
как `/components/parameters/...` в OpenAPI 3 или `/parameters/...` в Swagger 2,
а не как несуществующее inline-поле. JSON Pointer схем также остаётся исходным:
для Swagger это `/definitions/...`, а не искусственный `/components/schemas/...`.

Remote `$ref` не разрешаются и не инициируют сетевой запрос. Missing, remote и
циклические parameter references дают безопасный `UNKNOWN`. Root `security`,
security schemes, reusable headers и reusable parameters входят в structural
audit как `GLOBAL`; если библиотека не предоставляет отдельного semantic verdict,
такое изменение остаётся видимым `UNKNOWN`, а не исчезает.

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
- fixture-матрица фиксирует поведение nested/array refs, `allOf`, `oneOf`,
  `anyOf`, `additionalProperties`, discriminator, cyclic schema refs, OpenAPI
  3.1 и сложного Swagger 2.0 после conversion;
- OpenAPI 3.1 принимается как входной формат, но конструкции, которые
  `openapi-diff` 2.1.7 не классифицирует (например, проверенный union `type`),
  показываются как `UNKNOWN`, а не как ложный `COMPATIBLE`;
- report DTO проходит отдельную last-mile sanitization: sensitive keys/pointers,
  OpenAPI `example`/`examples`/`default` и credential-паттерны маскируются во
  всех форматах без изменения raw, используемого для semantic comparison;
- evidence можно экспортировать без включения исходного YAML каталога.
- каждый raw snapshot читается один раз на compare и переиспользуется для
  projection/classification; отдельный cache raw документов не добавлен;
- это решение предназначено для Integration Change Review и не является
  исчерпывающим API-governance proof для любой возможной спецификации.
