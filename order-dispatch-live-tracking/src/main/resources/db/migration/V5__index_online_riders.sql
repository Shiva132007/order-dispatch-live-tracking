CREATE INDEX ix_actors_role_last_location_at
    ON actors (role, last_location_at)
    WHERE last_location_at IS NOT NULL;
