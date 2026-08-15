# ADR 0014: OpenAPI compatibility through openapi-diff

## Status

Accepted — 2026-08-15.

## Context

Структурного сравнения JSON Pointer недостаточно, чтобы надёжно отличать
breaking-изменения OpenAPI от совместимых метаданных. Собственная матрица быстро
становится неполной для parameters, request/response content, headers, refs и
композиции схем.

## Decision

Использовать `org.openapitools.openapidiff:openapi-diff-core:2.1.7` для
семантической классификации сохранённых raw OpenAPI JSON/YAML. Структурный обход
остаётся слоем evidence и сохраняет точные pointer/before/after.

Результат нормализуется в `BREAKING`, `COMPATIBLE` или `UNKNOWN`. Исключения,
невалидный документ и отсутствие снимка дают `UNKNOWN`, но не `BREAKING`.
Изменения только метаданных принудительно считаются `COMPATIBLE`.

## Consequences

- compatibility не зависит от упрощённой внутренней DTO-модели;
- версия библиотеки зафиксирована явно и покрыта матрицей регрессионных тестов;
- raw-документы должны оставаться в защищённом файловом хранилище;
- обновление openapi-diff требует отдельного пересмотра тестовой матрицы;
- evidence можно экспортировать без включения исходного YAML каталога.
