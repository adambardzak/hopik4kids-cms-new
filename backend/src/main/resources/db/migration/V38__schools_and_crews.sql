-- V38: family app rework (docs/family-app.md §3). Classes are gone; a child picks any Czech kindergarten
-- or primary school from the MŠMT register (or none), and families can form a crew ("parta").
-- Pilot data only: existing children lose their class and start without a school.

ALTER TABLE app_child DROP COLUMN class_id;
DROP TABLE kindergarten_class;

-- One row per teaching place from the MŠMT school register (rejstřík škol, isv.gov.cz/rssz).
-- id = the register's place id ("ID místa", p_izo), so ids are stable across imports and environments.
-- Never deleted: a place missing from a fresh import becomes inactive and children keep it.
-- No personal data (directors, phones, e-mails) is imported.
CREATE TABLE school (
    id          VARCHAR(36)  PRIMARY KEY,
    created_at  TIMESTAMPTZ  NOT NULL,
    updated_at  TIMESTAMPTZ  NOT NULL,
    kind        VARCHAR(16)  NOT NULL, -- KINDERGARTEN | PRIMARY
    izo         VARCHAR(16)  NOT NULL,
    red_izo     VARCHAR(16)  NOT NULL,
    name        VARCHAR(255) NOT NULL,
    street      VARCHAR(255),
    city        VARCHAR(120) NOT NULL,
    district    VARCHAR(120) NOT NULL,
    -- okres code + city slug (e.g. CZ0323-plzen); all of Prague shares CZ0100-praha.
    city_key    VARCHAR(160) NOT NULL,
    -- name, street and city lower-case without diacritics, for the admin search.
    search_text TEXT         NOT NULL,
    active      BOOLEAN      NOT NULL DEFAULT true
);
CREATE INDEX idx_school_city_key ON school (city_key);

-- Every import run (register download or a CSV uploaded in the admin), for "last import" in the admin.
CREATE TABLE school_import (
    id              VARCHAR(36)  PRIMARY KEY,
    created_at      TIMESTAMPTZ  NOT NULL,
    updated_at      TIMESTAMPTZ  NOT NULL,
    source          VARCHAR(16)  NOT NULL, -- REGISTER | UPLOAD
    status          VARCHAR(16)  NOT NULL, -- RUNNING | SUCCEEDED | FAILED
    kinds           VARCHAR(64)  NOT NULL, -- e.g. "KINDERGARTEN,PRIMARY"
    finished_at     TIMESTAMPTZ,
    kindergartens   INTEGER,
    primary_schools INTEGER,
    inserted        INTEGER,
    updated         INTEGER,
    deactivated     INTEGER,
    message         TEXT,
    triggered_by    VARCHAR(36) -- admin user id, null for startup/cron
);
CREATE INDEX idx_school_import_created ON school_import (created_at DESC);

ALTER TABLE app_child ADD COLUMN school_id VARCHAR(36) REFERENCES school (id);
CREATE INDEX idx_app_child_school ON app_child (school_id);

-- Crew ("parta"): up to 30 families joined by an invite code; members see each other's children
-- (nickname + avatar) and a crew leaderboard. A family is in up to app.family.crew-max-per-family crews (5).
CREATE TABLE app_crew (
    id              VARCHAR(36) PRIMARY KEY,
    created_at      TIMESTAMPTZ NOT NULL,
    updated_at      TIMESTAMPTZ NOT NULL,
    name            VARCHAR(60) NOT NULL,
    invite_code     VARCHAR(6)  NOT NULL UNIQUE,
    owner_family_id VARCHAR(36) NOT NULL REFERENCES app_family (id)
);

CREATE TABLE app_crew_member (
    id         VARCHAR(36) PRIMARY KEY,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    crew_id    VARCHAR(36) NOT NULL REFERENCES app_crew (id) ON DELETE CASCADE,
    family_id  VARCHAR(36) NOT NULL REFERENCES app_family (id),
    CONSTRAINT uq_app_crew_member UNIQUE (crew_id, family_id)
);
CREATE INDEX idx_app_crew_member_crew ON app_crew_member (crew_id, created_at);
CREATE INDEX idx_app_crew_member_family ON app_crew_member (family_id, created_at);
