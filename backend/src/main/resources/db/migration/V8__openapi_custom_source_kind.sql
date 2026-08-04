ALTER TABLE openapi_source
    DROP CONSTRAINT IF EXISTS openapi_source_source_kind_check;

ALTER TABLE openapi_source
    ADD CONSTRAINT openapi_source_source_kind_check
        CHECK (source_kind IN ('COMMON_GATEWAY', 'INDIVIDUAL_HOST', 'CUSTOM'));
