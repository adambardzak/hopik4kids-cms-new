-- V29: real kindergarten class (e.g. "Berušky"), managed by the Hopík team in the admin (docs/family-app.md §3).
CREATE TABLE kindergarten_class (
    id          VARCHAR(36)  PRIMARY KEY,
    created_at  TIMESTAMPTZ  NOT NULL,
    updated_at  TIMESTAMPTZ  NOT NULL,
    location_id VARCHAR(36)  NOT NULL REFERENCES location (id),
    name        VARCHAR(100) NOT NULL,
    active      BOOLEAN      NOT NULL DEFAULT true,
    CONSTRAINT uq_kindergarten_class_location_name UNIQUE (location_id, name)
);
