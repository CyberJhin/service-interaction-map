# ADR 0003: YAML tree parsing

Status: Accepted

Unknown service configuration is parsed into a Jackson `JsonNode` tree rather
than a rigid DTO. Extractors read only their owned paths. Placeholder text is
never interpolated and parsing failures are isolated per file.
