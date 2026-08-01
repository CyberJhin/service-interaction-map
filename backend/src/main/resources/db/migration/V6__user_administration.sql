ALTER TABLE saved_map DROP CONSTRAINT fk_saved_map_created_by;
ALTER TABLE saved_map DROP CONSTRAINT fk_saved_map_updated_by;

ALTER TABLE saved_map
    ADD CONSTRAINT fk_saved_map_created_by
        FOREIGN KEY (created_by_id) REFERENCES app_user(id) ON DELETE SET NULL,
    ADD CONSTRAINT fk_saved_map_updated_by
        FOREIGN KEY (updated_by_id) REFERENCES app_user(id) ON DELETE SET NULL;
