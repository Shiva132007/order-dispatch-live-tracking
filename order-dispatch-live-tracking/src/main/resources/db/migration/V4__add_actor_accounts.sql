ALTER TABLE actors
    ADD COLUMN display_name VARCHAR(120),
    ADD COLUMN email VARCHAR(320),
    ADD COLUMN password_hash VARCHAR(100);

CREATE UNIQUE INDEX ux_actors_email_lower
    ON actors (LOWER(email))
    WHERE email IS NOT NULL;
